package com.pandawamotor.backend.operations;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Component;

@Component
final class Database {
    static final ZoneId JAKARTA = ZoneId.of("Asia/Jakarta");
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    Database(JdbcTemplate jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    List<Map<String, Object>> rows(String sql, Object... args) {
        return jdbc.queryForList(sql, args);
    }

    Map<String, Object> one(String sql, Object... args) {
        return rows(sql, args).stream().findFirst().orElseThrow(Problem::missing);
    }

    int execute(String sql, Object... args) {
        return jdbc.update(sql, args);
    }

    long insert(String sql, Object... args) {
        var keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < args.length; i++) {
                statement.setObject(i + 1, args[i]);
            }
            return statement;
        }, keys);
        return keys.getKey().longValue();
    }

    long count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }

    BigDecimal amount(String sql, Object... args) {
        BigDecimal value = jdbc.queryForObject(sql, BigDecimal.class, args);
        return value == null ? BigDecimal.ZERO.setScale(2) : value;
    }

    void audit(Operator actor, String action, String entity, Long id) {
        execute("INSERT INTO audit_logs(actor_id, action, entity_type, entity_id) VALUES (?,?,?,?)",
            actor.id(), action, entity, id);
    }

    void notifyUser(long userId, String key, String title, String message) {
        execute("""
            INSERT INTO notifications(user_id,event_key,title,message) VALUES (?,?,?,?)
            ON DUPLICATE KEY UPDATE event_key=event_key
            """, userId, key, title, message);
    }

    String encode(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException error) {
            throw new IllegalStateException("Gagal membentuk data transaksi", error);
        }
    }

    Map<String, Object> decode(String value) {
        try {
            return json.readValue(value, new TypeReference<>() {});
        } catch (JsonProcessingException error) {
            throw new IllegalStateException("Data transaksi tidak terbaca", error);
        }
    }

    static long number(Map<String, Object> row, String key) {
        return ((Number) row.get(key)).longValue();
    }

    static BigDecimal money(Map<String, Object> row, String key) {
        return (BigDecimal) row.get(key);
    }

    static String document(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().replace("-", "").substring(0, 24).toUpperCase();
    }

    static LocalDateTime utc(LocalDateTime jakarta) {
        return jakarta.atZone(JAKARTA).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
    }
}
