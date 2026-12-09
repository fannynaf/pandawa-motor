package com.pandawamotor.desktop.runtime;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.zip.ZipInputStream;

public final class PortableServer implements AutoCloseable {
    private static final String MYSQL_VERSION = "8.4.13";
    private static final String MYSQL_SHA256 = "e9cd98b1d23f122987b1afca26ad942efec5891481103d48ae3cde237fa3ea54";
    private static final URI MYSQL_DOWNLOAD = URI.create(
        "https://cdn.mysql.com/Downloads/MySQL-8.4/mysql-" + MYSQL_VERSION + "-winx64.zip");
    private static final String DATABASE = "pandawa_motor_db";
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
        .followRedirects(HttpClient.Redirect.NORMAL).build();
    private final SecureRandom random = new SecureRandom();
    private final Path home;
    private final Path app;
    private final Path binaries;
    private FileChannel lockChannel;
    private FileLock lock;
    private Process mysql;
    private Process backend;
    private Process initializing;
    private Path mysqlBase;
    private String rootPassword;
    private String dbPassword;
    private int mysqlPort;
    private boolean closed;

    public record Connection(String url, String key) {}

    public PortableServer(Path app) {
        this.app = app;
        String override = System.getenv("PANDAWA_DATA");
        String local = System.getenv("LOCALAPPDATA");
        if (override == null && local == null) {
            throw new IllegalStateException("Paket portabel ini memerlukan Windows.");
        }
        home = override == null ? Path.of(local,"PandawaMotor") : Path.of(override);
        String cache = System.getenv("PANDAWA_MYSQL_CACHE");
        binaries = cache != null ? Path.of(cache) : local == null ? home : Path.of(local,"PandawaMotorRuntime");
    }

    public Path logs() { return home.resolve("logs"); }

    public Connection start(Consumer<String> status) throws Exception {
        Files.createDirectories(logs());
        synchronized (this) {
            ensureOpen();
            lockChannel = FileChannel.open(home.resolve("app.lock"),StandardOpenOption.CREATE,StandardOpenOption.WRITE);
            lock = lockChannel.tryLock();
            if (lock == null) {
                throw new IOException("PANDAWA MOTOR sudah berjalan di komputer ini.");
            }
        }
        mysqlBase = installMySql(status);
        readDatabasePasswords();
        Path data = home.resolve("mysql-data");
        if (!Files.isDirectory(data)) {
            status.accept("Menyiapkan database MySQL…");
            Path temporary = Files.createTempDirectory(home,"mysql-new-");
            var command = new ProcessBuilder(executable("mysqld"),"--no-defaults","--initialize-insecure",
                "--basedir=" + mysqlBase,"--datadir=" + temporary,"--log-error=" + logs().resolve("mysql-init.log"));
            synchronized (this) {
                ensureOpen();
                initializing = command.redirectErrorStream(true).redirectOutput(logs().resolve("mysql-init-output.log").toFile()).start();
            }
            if (!initializing.waitFor(120,TimeUnit.SECONDS) || initializing.exitValue() != 0) {
                throw new IOException("Inisialisasi MySQL gagal. Periksa log mysql-init.log.");
            }
            Files.move(temporary,data);
        }

        status.accept("Menjalankan database lokal…");
        mysqlPort = freePort();
        var startup = new ArrayList<>(List.of(executable("mysqld"),"--no-defaults","--basedir=" + mysqlBase,
            "--datadir=" + data,"--port=" + mysqlPort,"--bind-address=127.0.0.1","--mysqlx=OFF",
            "--character-set-server=utf8mb4","--collation-server=utf8mb4_0900_ai_ci","--default-time-zone=+00:00",
            "--log-error=" + logs().resolve("mysql.log")));
        Path marker = home.resolve("mysql.configured");
        Path initSql = home.resolve("mysql-bootstrap.sql");
        if (!Files.exists(marker)) {
            String statements = """
                CREATE DATABASE IF NOT EXISTS pandawa_motor_db CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
                CREATE USER IF NOT EXISTS 'pandawa'@'127.0.0.1' IDENTIFIED BY '%s';
                ALTER USER 'pandawa'@'127.0.0.1' IDENTIFIED BY '%s';
                GRANT ALL PRIVILEGES ON pandawa_motor_db.* TO 'pandawa'@'127.0.0.1';
                ALTER USER 'root'@'localhost' IDENTIFIED BY '%s';
                """.formatted(dbPassword,dbPassword,rootPassword);
            Files.writeString(initSql,statements);
            startup.add("--init-file=" + initSql);
        }
        synchronized (this) {
            ensureOpen();
            mysql = new ProcessBuilder(startup).redirectErrorStream(true)
                .redirectOutput(logs().resolve("mysql-process.log").toFile()).start();
        }
        try {
            waitForMysql(mysql);
            if (!Files.exists(marker)) {
                Files.createFile(marker);
            }
        } finally {
            Files.deleteIfExists(initSql);
        }

        status.accept("Memulai aplikasi dan memeriksa database…");
        int port = freePort();
        String base = "http://127.0.0.1:" + port;
        String key = randomKey();
        String java = Path.of(System.getProperty("java.home"),"bin","java.exe").toString();
        var server = new ProcessBuilder(java,"-jar",app.resolve("pandawa-backend.jar").toString());
        server.environment().putAll(Map.of("DB_URL","jdbc:mysql://127.0.0.1:" + mysqlPort + "/" + DATABASE
            + "?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&sslMode=REQUIRED",
            "DB_USER","pandawa","DB_PASSWORD",dbPassword,"SERVER_ADDRESS","127.0.0.1",
            "SERVER_PORT",Integer.toString(port),"PANDAWA_BOOTSTRAP_KEY",key));
        synchronized (this) {
            ensureOpen();
            backend = server.redirectErrorStream(true).redirectOutput(logs().resolve("backend.log").toFile()).start();
        }
        waitForBackend(backend,base);
        return new Connection(base,key);
    }

    private Path installMySql(Consumer<String> status) throws Exception {
        Files.createDirectories(binaries);
        Path destination = binaries.resolve("mysql-" + MYSQL_VERSION);
        if (Files.isRegularFile(destination.resolve("bin/mysqld.exe"))
                && Files.isRegularFile(destination.resolve(".verified"))) {
            return destination;
        }
        status.accept("Mengunduh MySQL resmi. Setup pertama memerlukan internet…");
        Path zip = Files.createTempFile(binaries,"mysql-download-",".zip");
        Path extracted = Files.createTempDirectory(binaries,"mysql-unpacked-");
        try {
            var request = HttpRequest.newBuilder(MYSQL_DOWNLOAD).timeout(Duration.ofMinutes(8)).GET().build();
            var response = http.send(request,HttpResponse.BodyHandlers.ofFile(zip));
            if (response.statusCode() != 200 || !digest(zip).equals(MYSQL_SHA256)) {
                throw new IOException("Unduhan MySQL tidak lengkap atau checksum berbeda. Coba kembali.");
            }
            status.accept("Mengekstrak MySQL…");
            extract(zip, extracted);
            if (!Files.isRegularFile(extracted.resolve("bin/mysqld.exe"))) {
                throw new IOException("Executable MySQL tidak ditemukan dalam paket resmi.");
            }
            Files.createFile(extracted.resolve(".verified"));
            try {
                Files.move(extracted,destination);
            } catch (java.nio.file.FileAlreadyExistsException alreadyAvailable) {
                if (!Files.exists(destination.resolve(".verified"))) {
                    throw alreadyAvailable;
                }
            }
            return destination;
        } finally {
            Files.deleteIfExists(zip);
            if (Files.isDirectory(extracted)) {
                try (var paths = Files.walk(extracted)) {
                    for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) {
                        Files.deleteIfExists(path);
                    }
                }
            }
        }
    }

    private static void extract(Path zip, Path extracted) throws IOException {
        try (var archive = new ZipInputStream(Files.newInputStream(zip))) {
            for (var entry = archive.getNextEntry(); entry != null; entry = archive.getNextEntry()) {
                String name = entry.getName();
                int separator = name.indexOf('/');
                if (separator < 0 || separator == name.length() - 1) {
                    continue;
                }
                String relative = name.substring(separator + 1);
                if (!relative.startsWith("bin/") && !relative.startsWith("lib/") && !relative.startsWith("share/")
                        && !relative.startsWith("LICENSE") && !relative.startsWith("README")) {
                    continue;
                }
                Path target = extracted.resolve(relative).normalize();
                if (!target.startsWith(extracted)) {
                    throw new IOException("Struktur arsip MySQL tidak valid.");
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(target);
                } else {
                    Files.createDirectories(target.getParent());
                    Files.copy(archive,target,StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }

    }

    private void readDatabasePasswords() throws IOException {
        Path settings = home.resolve("mysql-local.properties");
        var values = new Properties();
        if (Files.exists(settings)) {
            try (var input = Files.newInputStream(settings)) {
                values.load(input);
            }
        } else {
            if (Files.exists(home.resolve("mysql.configured"))) {
                throw new IOException("Konfigurasi database lokal hilang. Pulihkan berkas konfigurasi dari cadangan.");
            }
            values.setProperty("root",randomKey());
            values.setProperty("app",randomKey());
            Path temp = Files.createTempFile(home,"mysql-local-",".properties");
            try (var output = Files.newOutputStream(temp)) {
                values.store(output,"Kredensial database lokal PANDAWA MOTOR");
            }
            Files.move(temp,settings);
        }
        rootPassword = values.getProperty("root","");
        dbPassword = values.getProperty("app","");
        if (!rootPassword.matches("[0-9a-f]{64}") || !dbPassword.matches("[0-9a-f]{64}")) {
            throw new IOException("Konfigurasi database lokal tidak lengkap.");
        }
    }

    private void waitForMysql(Process process) throws Exception {
        for (int attempt=0; attempt<90 && process.isAlive(); attempt++) {
            var query = mysqlCommand("mysql","pandawa",dbPassword,"--database=" + DATABASE,"--execute=SELECT 1");
            Process ping = query.redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            if (ping.waitFor(3,TimeUnit.SECONDS) && ping.exitValue() == 0) {
                return;
            }
            ping.destroyForcibly();
            Thread.sleep(700);
        }
        throw new IOException("MySQL belum siap. Periksa log mysql.log.");
    }

    private void waitForBackend(Process process,String address) throws Exception {
        var request = HttpRequest.newBuilder(URI.create(address + "/actuator/health"))
            .timeout(Duration.ofSeconds(2)).GET().build();
        for (int attempt=0; attempt<100 && process.isAlive(); attempt++) {
            try {
                var response = http.send(request,HttpResponse.BodyHandlers.ofString());
                if (response.statusCode()==200 && response.body().contains("\"UP\"")) {
                    return;
                }
            } catch (IOException ignored) {
                // Spring Boot may still be opening its local port.
            }
            Thread.sleep(650);
        }
        throw new IOException("Backend tidak dapat dijalankan. Periksa log backend.log.");
    }

    public void backup(Path destination) throws IOException, InterruptedException {
        Path temporary = Files.createTempFile(destination.toAbsolutePath().getParent(),"pandawa-dump-",".sql");
        try {
            var dump = mysqlCommand("mysqldump","pandawa",dbPassword,"--single-transaction","--no-tablespaces",
                "--set-gtid-purged=OFF","--hex-blob","--databases",DATABASE)
                .redirectOutput(temporary.toFile()).redirectError(logs().resolve("mysql-backup.log").toFile()).start();
            if (!dump.waitFor(120,TimeUnit.SECONDS) || dump.exitValue() != 0) {
                dump.destroyForcibly();
                throw new IOException("Cadangan MySQL gagal.");
            }
            Files.move(temporary,destination,StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private ProcessBuilder mysqlCommand(String binary,String user,String password,String... extra) {
        var command = new ArrayList<>(List.of(executable(binary),"--no-defaults","--protocol=TCP",
            "--host=127.0.0.1","--port="+mysqlPort,"--user="+user,"--connect-timeout=2"));
        command.addAll(List.of(extra));
        var builder = new ProcessBuilder(command);
        builder.environment().put("MYSQL_PWD",password);
        return builder;
    }

    private static String digest(Path path) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (var input = new DigestInputStream(Files.newInputStream(path),digest)) {
            input.transferTo(java.io.OutputStream.nullOutputStream());
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private String executable(String name) { return mysqlBase.resolve("bin").resolve(name + ".exe").toString(); }

    private String randomKey() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private static int freePort() throws IOException {
        try (var socket = new ServerSocket(0,5,InetAddress.getByName("127.0.0.1"))) {
            return socket.getLocalPort();
        }
    }

    private void ensureOpen() throws IOException {
        if (closed) {
            throw new IOException("Aplikasi ditutup.");
        }
    }

    @Override
    public synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        terminate(backend);
        terminate(initializing);
        if (mysql != null && mysql.isAlive() && rootPassword != null) {
            try {
                Process shutdown = mysqlCommand("mysqladmin","root",rootPassword,"shutdown")
                    .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
                if (!shutdown.waitFor(8,TimeUnit.SECONDS)) {
                    shutdown.destroyForcibly();
                }
                mysql.waitFor(8,TimeUnit.SECONDS);
            } catch (IOException ignored) {
                // Fall back to ending only the process launched by this application.
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
            }
        }
        terminate(mysql);
        try {
            if (lock != null) { lock.release(); }
            if (lockChannel != null) { lockChannel.close(); }
        } catch (IOException ignored) {
            // The process exit releases the database directory lock.
        }
    }

    private void terminate(Process process) {
        if (process != null && process.isAlive()) {
            process.destroy();
            try {
                if (!process.waitFor(5,TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                }
            } catch (InterruptedException error) {
                process.destroyForcibly();
                Thread.currentThread().interrupt();
            }
        }
    }
}
