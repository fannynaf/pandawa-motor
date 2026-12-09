package com.pandawamotor.desktop.ui;

import static com.pandawamotor.desktop.ui.Forms.*;
import static com.pandawamotor.desktop.ui.Views.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.pandawamotor.desktop.client.ApiClient;
import com.pandawamotor.desktop.runtime.PortableServer;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.print.PrinterJob;
import javafx.scene.Scene;
import javafx.scene.Node;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

public final class Workbench {
    private final Stage window;
    private final ApiClient api;
    private final Forms forms;
    private final PortableServer portable;
    private final BorderPane root = new BorderPane();
    private final BorderPane main = new BorderPane();
    private final VBox navigation = new VBox(5);
    private final Map<String, Button> menu = new LinkedHashMap<>();
    private final Label message = new Label();
    private final List<View> views = Views.all();
    private final NumberFormat idr = NumberFormat.getNumberInstance(Locale.forLanguageTag("id-ID"));
    private String role;
    private boolean demo;
    private String active;
    private int viewGeneration;

    public Workbench(Stage window, ApiClient api, PortableServer portable) {
        this.window = window;
        this.api = api;
        this.forms = new Forms(window, api);
        this.portable = portable;
    }

    public void start() {
        var scene = new Scene(root, 1220, 780);
        scene.getStylesheets().add(getClass().getResource("/css/workbench.css").toExternalForm());
        window.setTitle("PANDAWA MOTOR");
        window.setMinWidth(805);
        window.setMinHeight(600);
        window.setScene(scene);
        window.show();
        showLogin();
    }

    private void showLogin() {
        viewGeneration++;
        role = null;
        active = null;
        api.token(null);
        root.setLeft(null);
        root.setTop(null);
        root.setBottom(null);
        var hero = new VBox(14, label("PANDAWA MOTOR", "brand-title"), label("Operasional bengkel dan penjualan sparepart", "hero-copy"));
        hero.getStyleClass().add("login-hero");
        hero.setAlignment(Pos.CENTER_LEFT);
        hero.setPrefWidth(420);
        var formSide = new VBox(18);
        formSide.getStyleClass().add("login-main");
        formSide.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(formSide, Priority.ALWAYS);
        root.setCenter(new HBox(hero, formSide));
        renderLogin(formSide, false, false, "Memeriksa koneksi ke server…");
        api.get("/api/auth/state").whenComplete((state, failure) -> Platform.runLater(() -> {
            if (role != null || root.getCenter() != formSide.getParent()) {
                return;
            }
            if (failure == null) {
                demo = state.path("demo").asBoolean();
                renderLogin(formSide, state.path("setupRequired").asBoolean(), state.path("setupEnabled").asBoolean(), "");
            } else {
                renderLogin(formSide, false, false, "Backend belum dapat dihubungi.");
            }
        }));
    }

    private void renderLogin(VBox form, boolean setup, boolean configured, String hint) {
        var username = new TextField(setup ? "admin" : "");
        username.setPromptText("Nama pengguna");
        username.setMaxWidth(340);
        var password = new PasswordField();
        password.setPromptText(setup ? "Buat kata sandi minimal 10 karakter" : "Kata sandi");
        password.setMaxWidth(340);
        String setupKey = System.getProperty("pandawa.bootstrap", System.getenv().getOrDefault("PANDAWA_BOOTSTRAP_KEY", ""));
        var bootstrap = new PasswordField();
        bootstrap.setPromptText("Kunci instalasi awal");
        bootstrap.setMaxWidth(340);
        var status = label(hint, "message");
        status.setWrapText(true);
        var submit = primary(setup ? "Buat akun administrator" : "Masuk");
        submit.setDefaultButton(true);
        submit.setOnAction(event -> {
            submit.setDisable(true);
            status.setText("Menghubungkan…");
            Map<String, Object> input = new LinkedHashMap<>();
            input.put("username", username.getText());
            input.put("password", password.getText());
            if (setup) {
                input.put("setupKey", setupKey.isBlank() ? bootstrap.getText() : setupKey);
            }
            api.post(setup ? "/api/auth/setup" : "/api/auth/login", input).whenComplete((session, error) ->
                Platform.runLater(() -> {
                    submit.setDisable(false);
                    password.clear();
                    if (error != null) {
                        status.setText(errorText(error));
                        return;
                    }
                    api.token(session.path("token").asText());
                    demo = session.path("demo").asBoolean();
                    signedIn(session.path("user"));
                }));
        });
        var retry = new Button("Periksa koneksi");
        retry.setOnAction(event -> showLogin());
        form.getChildren().setAll(label(setup ? "Siapkan akun pertama" : "Masuk ke sistem", "page-title"),
            label(demo ? "Mode DEMO · data latihan terpisah" : setup ? "Akun administrator mengelola akses staf dan pelanggan." : "Masuk dengan akun bengkel.", "muted"),
            new Label("Nama pengguna"), username, new Label("Kata sandi"), password);
        if (setup && setupKey.isBlank()) {
            form.getChildren().addAll(new Label("Kunci instalasi awal"), bootstrap);
            if (!configured) {
                status.setText("Atur kunci instalasi pada backend sebelum membuat akun.");
            }
        }
        form.getChildren().addAll(new HBox(10, submit, retry), status);
    }

    private void signedIn(JsonNode user) {
        role = user.path("role").asText();
        menu.clear();
        navigation.getChildren().clear();
        var brand = new VBox(3, label("PANDAWA", "sidebar-title"), label("MOTOR", "sidebar-subtitle"));
        brand.getStyleClass().add("sidebar-brand");
        var sidebar = new BorderPane();
        sidebar.getStyleClass().add("sidebar");
        sidebar.setPrefWidth(218);
        sidebar.setTop(brand);
        var links = new ScrollPane(navigation);
        links.setFitToWidth(true);
        links.getStyleClass().add("nav-scroll");
        sidebar.setCenter(links);
        if (allowed(ADMIN, role)) {
            menu("report", "Ringkasan", this::report);
        }
        for (View view : views) {
            if (allowed(view.roles(), role)) {
                menu(view.key(), view.label(), () -> list(view));
            }
        }
        menu("company", "Profil perusahaan", this::company);
        var top = new HBox(12);
        top.getStyleClass().add("topbar");
        top.setAlignment(Pos.CENTER_LEFT);
        var spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        var password = new Button("Ubah kata sandi");
        password.setOnAction(event -> execute(new Action("Ubah kata sandi","password",ALL,false,
            List.of(Forms.password("oldPassword","Kata sandi saat ini"),Forms.password("password","Kata sandi baru")),List.of()),null));
        var logout = new Button("Keluar");
        logout.setOnAction(event -> {
            logout.setDisable(true);
            api.post("/api/auth/logout", Map.of()).whenComplete((ignored, error) -> Platform.runLater(this::showLogin));
        });
        top.getChildren().addAll(label(demo ? "PANDAWA MOTOR  ·  DEMO" : "PANDAWA MOTOR", "brand-dark"), spacer,
            label(user.path("username").asText() + "  ·  " + human(role), "user-label"), password, logout);
        message.getStyleClass().add("statusbar");
        message.setWrapText(true);
        if (portable != null && allowed(ADMIN,role)) {
            var backup = new Button("Cadangkan database");
            backup.setOnAction(event -> backup());
            top.getChildren().add(top.getChildren().size()-1,backup);
        }
        root.setTop(top);
        root.setLeft(sidebar);
        root.setCenter(main);
        root.setBottom(message);
        clearMessage();
        String start = allowed(ADMIN, role) ? "report" : "MECHANIC".equals(role) ? "work-orders"
            : "CUSTOMER".equals(role) ? "products" : "bookings";
        menu.get(start).fire();
    }

    private void menu(String key, String title, Runnable action) {
        var button = new Button(title);
        button.getStyleClass().add("nav-item");
        button.setMaxWidth(Double.MAX_VALUE);
        button.setAlignment(Pos.CENTER_LEFT);
        button.setOnAction(event -> {
            menu.values().forEach(item -> item.getStyleClass().remove("active"));
            button.getStyleClass().add("active");
            active = key;
            viewGeneration++;
            clearMessage();
            action.run();
        });
        navigation.getChildren().add(button);
        menu.put(key, button);
    }

    private void list(View view) {
        VBox content = page(view.label(), view.description());
        var search = new TextField();
        search.setPromptText("Cari " + view.label().toLowerCase(Locale.ROOT));
        search.setPrefWidth(250);
        var refresh = new Button("Muat ulang");
        var previous = new Button("‹ Sebelumnya");
        var next = new Button("Berikutnya ›");
        var summary = label("", "muted");
        var toolbar = new HBox(10, search, refresh, previous, next, summary);
        toolbar.setAlignment(Pos.CENTER_LEFT);
        var table = table(view.columns());
        VBox.setVgrow(table, Priority.ALWAYS);
        var actions = new FlowPane(8, 8);
        var pageIndex = new int[1];
        var requestIndex = new int[1];
        int screen = viewGeneration;
        Runnable load = () -> {
            int request = ++requestIndex[0];
            summary.setText("Memuat…");
            api.data(view.key(), search.getText().strip(), pageIndex[0], null).whenComplete((rows, error) ->
                Platform.runLater(() -> {
                    if (viewGeneration != screen || request != requestIndex[0]) {
                        return;
                    }
                    if (error != null) {
                        showError(error);
                        summary.setText("Gagal memuat data");
                    } else {
                        replaceRows(table, rows);
                        previous.setDisable(pageIndex[0] == 0);
                        next.setDisable(rows.size() < 200);
                        summary.setText(rows.size() + " baris");
                    }
                }));
        };
        refresh.setOnAction(event -> load.run());
        search.setOnAction(event -> { pageIndex[0] = 0; load.run(); });
        previous.setOnAction(event -> { pageIndex[0]--; load.run(); });
        next.setOnAction(event -> { pageIndex[0]++; load.run(); });
        previous.setDisable(true);
        next.setDisable(true);
        var searchButton = new Button("Cari");
        searchButton.setOnAction(event -> search.fireEvent(new javafx.event.ActionEvent()));
        toolbar.getChildren().add(1, searchButton);
        for (Action action : view.actions()) {
            if (allowed(action.roles(), role)) {
                Button button = actions.getChildren().isEmpty() ? primary(action.title()) : new Button(action.title());
                if (action.row()) {
                    button.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
                }
                button.setOnAction(event -> execute(action, action.row() ? table.getSelectionModel().getSelectedItem() : null));
                actions.getChildren().add(button);
            }
        }
        if (!actions.getChildren().isEmpty()) {
            content.getChildren().add(actions);
        }
        content.getChildren().addAll(toolbar, table);
        main.setCenter(content);
        load.run();
    }

    private void execute(Action action, JsonNode row) {
        switch (action.code()) {
            case "@invoice" -> invoice(row.path("invoice_id").asLong("invoices".equals(active) ? row.path("id").asLong() : 0));
            case "@purchase" -> run(api.data("purchase-items", "", 0, row.path("id").asLong()), items ->
                details("Rincian purchase order", asText(items, "name", "quantity", "remaining", "cost")));
            case "@receive" -> receive(row);
            case "@work" -> run(api.get("/api/work-orders/" + row.path("id").asLong()), this::workDetail);
            case "@product" -> productDetail(row);
            case "@image" -> image(row.path("image_key").asText());
            case "@refund" -> refund(row);
            case "@review" -> review(row);
            case "@cart-add" -> cartAdd(row, action);
            case "@addresses" -> addresses(row);
            case "@confirm" -> promptPost(action, row, "booking-state", Map.of("status","CONFIRMED"), null);
            case "@checkin" -> promptPost(action, null, "work-open", Map.of("bookingId",row.path("id").asLong()), null);
            case "@booking-cancel" -> confirmAction("Batalkan booking?", "booking-state", Map.of("id",row.path("id").asLong(),"status","CANCELLED"));
            case "@booking-no-show" -> confirmAction("Tandai pelanggan tidak hadir?", "booking-state", Map.of("id",row.path("id").asLong(),"status","NO_SHOW"));
            case "@order-cancel" -> confirmAction("Batalkan pesanan?", "order-state", Map.of("id",row.path("id").asLong(),"status","CANCELLED"));
            case "expense-void" -> confirmAction("Batalkan catatan pengeluaran?", "expense-void", Map.of("id",row.path("id").asLong()));
            case "checkout", "cart-save" -> {
                var input = action.lines();
                if ("CUSTOMER".equals(role)) {
                    run(api.data("cart","",0,null), saved -> promptPost(action,row,action.code(),Map.of(),
                        new LineInput("Barang dalam keranjang",input,cartLines(saved))));
                } else {
                    promptPost(action,row,action.code(),Map.of(),new LineInput("Barang yang dijual",input,List.of()));
                }
            }
            default -> {
                var lines = action.lines().isEmpty() ? null : new LineInput("Rincian barang atau jasa",action.lines(),List.of());
                if (action.fields().isEmpty() && lines == null) {
                    post(action.code(), row == null ? Map.of() : Map.of("id",row.path("id").asLong()));
                } else {
                    promptPost(action,row,action.code(),Map.of(),lines);
                }
            }
        }
    }

    private void promptPost(Action action, JsonNode selection, String code, Map<String,Object> extra, LineInput lines) {
        var values = new LinkedHashMap<String,Object>();
        if (selection != null) {
            values.put("id", selection.path("id").asLong());
        }
        for (Field field : action.fields()) {
            if (selection != null) {
                String snake = field.key().replaceAll("([A-Z])","_$1").toLowerCase(Locale.ROOT);
                JsonNode value = selection.hasNonNull(field.key()) ? selection.get(field.key()) : selection.get(snake);
                if (value != null && !value.isNull()) {
                    values.put(field.key(), value.isBoolean() ? value.asBoolean() : value.asText());
                }
            }
        }
        if (code.equals("stock-minimum") && selection != null) {
            values.put("productId",selection.path("id").asLong());
            values.put("locationId",selection.path("location_id").asLong());
        }
        if (code.equals("compatibility") && selection != null) {
            values.put("productId",selection.path("id").asLong());
        }
        if (code.equals("booking-state") && "CONFIRMED".equals(extra.get("status")) && selection != null) {
            values.put("start",selection.path("starts").asText());
            values.put("end",selection.path("ends").asText());
        }
        if (code.equals("work-approval") && selection != null) {
            values.put("version",selection.path("version").asInt());
        }
        if (selection == null) {
            values.putIfAbsent("position","0");
            values.putIfAbsent("active",true);
            values.putIfAbsent("mechanics","1");
            if (allowed(OFFICE, role)) {
                values.putIfAbsent("method","CASH");
            }
        }
        values.putAll(extra);
        run(forms.prompt(action.title(),action.fields(),values,lines), data -> {
            if (data == null) {
                return;
            }
            if (code.equals("work-estimate") && data.get("items") instanceof List<?> details) {
                for (Object entry : details) {
                    @SuppressWarnings("unchecked")
                    var item = (Map<String,Object>) entry;
                    item.put("itemId","PRODUCT".equals(item.get("type")) ? item.get("productId") : item.get("serviceId"));
                }
            }
            post(code,data);
        });
    }

    private void post(String code, Map<String,Object> fields) {
        run(api.action(code,fields), result -> {
            if ("password".equals(code)) {
                showLogin();
                return;
            }
            if (menu.containsKey(active)) {
                menu.get(active).fire();
            }
            message.setText("Perubahan tersimpan.");
            if (result.has("invoiceId") && allowed(BUY,role)) {
                invoice(result.path("invoiceId").asLong());
            }
        });
    }

    private void confirmAction(String title,String action,Map<String,Object> input) {
        var dialog = new Alert(Alert.AlertType.CONFIRMATION,title,ButtonType.OK,ButtonType.CANCEL);
        dialog.initOwner(window);
        dialog.setHeaderText(null);
        if (dialog.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK) {
            post(action,input);
        }
    }

    private void receive(JsonNode row) {
        long id = row.path("id").asLong();
        var action = new Action("Terima barang","purchase-receive",ADMIN,true,List.of(choose("locationId","Lokasi gudang","locations")),List.of());
        promptPost(action,row,action.code(),Map.of("id",id),new LineInput("Barang yang diterima",
            List.of(choose("purchaseItemId","Baris PO","purchase-items:" + id),text("quantity","Jumlah diterima")),List.of()));
    }

    private void cartAdd(JsonNode row, Action action) {
        run(forms.prompt(action.title(),action.fields(),Map.of("quantity","1"),null), payload -> {
            if (payload == null) {
                return;
            }
            int quantity;
            try {
                quantity = Integer.parseInt(payload.get("quantity").toString());
                if (quantity <= 0) {
                    throw new NumberFormatException();
                }
            } catch (NumberFormatException error) {
                message.setText("Isi jumlah dengan bilangan positif.");
                return;
            }
            run(api.data("cart","",0,null), saved -> {
                long id = row.path("id").asLong();
                var lines = new ArrayList<>(cartLines(saved));
                int combined = quantity;
                var prior = lines.stream().filter(item -> item.get("productId").equals(id)).findFirst();
                if (prior.isPresent()) {
                    combined += ((Number) prior.get().get("quantity")).intValue();
                    lines.remove(prior.get());
                }
                lines.add(Map.of("productId",id,"quantity",combined));
                post("cart-save",Map.of("items",lines));
            });
        });
    }

    private List<Map<String,Object>> cartLines(JsonNode saved) {
        var lines = new ArrayList<Map<String,Object>>();
        saved.forEach(row -> lines.add(Map.of("productId",row.path("id").asLong(),"quantity",row.path("quantity").asInt())));
        return lines;
    }

    private void addresses(JsonNode row) {
        long id = row.path("id").asLong();
        run(api.data("addresses","",0,id), saved -> {
            var alert = new Alert(Alert.AlertType.INFORMATION);
            alert.initOwner(window);
            alert.setTitle("Alamat pelanggan");
            alert.setHeaderText(row.path("name").asText());
            alert.getDialogPane().setContent(new TextArea(asText(saved,"label","address")));
            ButtonType add = new ButtonType("Tambah alamat");
            alert.getButtonTypes().setAll(add,ButtonType.CLOSE);
            if (alert.showAndWait().orElse(ButtonType.CLOSE) == add) {
                var action = new Action("Tambah alamat","address-save",BUY,false,
                    List.of(text("label","Label"),area("address","Alamat lengkap")),List.of());
                promptPost(action,null,action.code(),Map.of("customerId",id),null);
            }
        });
    }

    private void review(JsonNode row) {
        long invoice = row.path("invoice_id").asLong();
        run(api.get("/api/invoices/" + invoice), details -> {
            var choices = optionsFrom(details.path("items"),"name",false);
            var action = new Action("Ulas sparepart","review-add",CUSTOMER,false,
                List.of(options("itemId","Sparepart",choices),text("rating","Rating (1–5)"),area("comment","Ulasan")),List.of());
            promptPost(action,null,action.code(),Map.of(),null);
        });
    }

    private void refund(JsonNode row) {
        run(api.get("/api/invoices/" + row.path("id").asLong()), details -> {
            var choices = optionsFrom(details.path("payments"),"method",true);
            if (choices.isBlank()) {
                message.setText("Invoice ini belum memiliki pembayaran.");
                return;
            }
            var action = new Action("Catat pengembalian dana","refund",ADMIN,false,
                List.of(options("paymentId","Pembayaran asal",choices),text("amount","Nominal refund"),
                    text("reference","Referensi pengembalian jika transfer")),List.of());
            promptPost(action,null,action.code(),Map.of(),null);
        });
    }

    private String optionsFrom(JsonNode rows,String name,boolean payment) {
        var choices = new ArrayList<String>();
        rows.forEach(item -> {
            if (!payment || !item.hasNonNull("refund_of_id")) {
                choices.add(item.path("id").asText() + "=" + item.path(name).asText().replace("|","/")
                    + (payment ? " · " + rupiah(item.path("amount")) : ""));
            }
        });
        return String.join("|",choices);
    }

    private void workDetail(JsonNode work) {
        var dialog = new Alert(Alert.AlertType.INFORMATION);
        dialog.initOwner(window);
        dialog.setTitle("Rincian work order");
        dialog.setHeaderText(work.path("work_order_number").asText());
        var text = new TextArea("Status " + human(work.path("status").asText())
            + "\n\nKeluhan\n" + work.path("complaint").asText("") + "\n\nDiagnosa\n" + work.path("diagnosis").asText("")
            + "\n\nRincian estimasi\n" + asText(work.path("items"),"name","quantity","price")
            + "\nRiwayat\n" + asText(work.path("history"),"date","status","notes"));
        text.setEditable(false);
        text.setWrapText(true);
        var photos = new FlowPane(8,8);
        work.path("photos").forEach(photo -> {
            var button = new Button(photo.path("caption").asText("Lihat foto"));
            button.setOnAction(event -> image(photo.path("image_key").asText()));
            photos.getChildren().add(button);
        });
        dialog.getDialogPane().setContent(new VBox(10,text,photos));
        dialog.showAndWait();
    }

    private void productDetail(JsonNode selected) {
        run(api.data("product-photos","",0,selected.path("id").asLong()), images -> {
            var dialog = new Alert(Alert.AlertType.INFORMATION);
            dialog.initOwner(window);
            dialog.setTitle("Detail sparepart");
            dialog.setHeaderText(selected.path("name").asText());
            var text = new Label(selected.path("sku").asText() + "  ·  " + rupiah(selected.path("price"))
                + "\nStok tersedia " + selected.path("available").asText()
                + "\n\n" + selected.path("description").asText("")
                + "\n\nKompatibilitas " + selected.path("compatibility").asText("Belum dicatat"));
            text.setWrapText(true);
            var buttons = new FlowPane(8,8);
            images.forEach(item -> {
                var photo = new Button("Foto " + (buttons.getChildren().size() + 1));
                photo.setOnAction(event -> image(item.path("image_key").asText()));
                buttons.getChildren().add(photo);
            });
            dialog.getDialogPane().setContent(new VBox(10,text,buttons));
            dialog.showAndWait();
        });
    }

    private void image(String image) {
        run(api.image(image), data -> {
            var picture = new ImageView(new Image(new ByteArrayInputStream(data)));
            picture.setFitWidth(685);
            picture.setFitHeight(500);
            picture.setPreserveRatio(true);
            var dialog = new Alert(Alert.AlertType.INFORMATION);
            dialog.initOwner(window);
            dialog.setTitle("Foto");
            dialog.setHeaderText(null);
            dialog.getDialogPane().setContent(picture);
            dialog.showAndWait();
        });
    }

    private void invoice(long id) {
        if (id < 1) {
            message.setText("Invoice belum diterbitkan.");
            return;
        }
        run(api.get("/api/invoices/" + id), bill -> {
            String text = invoiceText(bill);
            var dialog = new Dialog<Void>();
            dialog.initOwner(window);
            dialog.setTitle("Invoice");
            dialog.setHeaderText(bill.path("number").asText());
            var printer = new ButtonType("Cetak",ButtonBar.ButtonData.OTHER);
            var save = new ButtonType("Simpan salinan",ButtonBar.ButtonData.OTHER);
            dialog.getDialogPane().getButtonTypes().setAll(printer,save,ButtonType.CLOSE);
            var receipt = new TextArea(text);
            receipt.setEditable(false);
            receipt.setPrefSize(500,420);
            receipt.setWrapText(true);
            dialog.getDialogPane().setContent(receipt);
            dialog.getDialogPane().lookupButton(printer).addEventFilter(javafx.event.ActionEvent.ACTION,event -> {
                event.consume();
                print(text);
            });
            dialog.getDialogPane().lookupButton(save).addEventFilter(javafx.event.ActionEvent.ACTION,event -> {
                event.consume();
                saveText(text,bill.path("number").asText() + ".txt","Teks","*.txt");
            });
            dialog.showAndWait();
        });
    }

    private String invoiceText(JsonNode bill) {
        var profile = bill.path("billing").path("company");
        var output = new StringBuilder(profile.path("brand_name").asText()).append('\n')
            .append(profile.path("legal_name").asText()).append('\n')
            .append(profile.path("office_address").asText("")).append('\n');
        bill.path("billing").path("contacts").forEach(contact -> output.append(contact.path("contact_value").asText()).append("   "));
        output.append("\n\n").append(bill.path("number").asText()).append("  ·  ").append(bill.path("issued").asText())
            .append(" WIB\n").append(bill.path("billing").path("customer").asText()).append("\n\n");
        bill.path("items").forEach(item -> output.append(item.path("name").asText()).append("  × ")
            .append(item.path("quantity").asText()).append("  ·  ").append(rupiah(item.path("total"))).append('\n'));
        output.append("\nDiskon ").append(rupiah(bill.path("discount"))).append("\nTotal ").append(rupiah(bill.path("total")))
            .append("\nDibayar ").append(rupiah(bill.path("paid"))).append("\nSisa ")
            .append(rupiah(bill.path("total").decimalValue().subtract(bill.path("paid").decimalValue())))
            .append("\nStatus ").append(human(bill.path("status").asText())).append("\n\n");
        bill.path("payments").forEach(payment -> output.append(payment.hasNonNull("refund_of_id") ? "Refund " : "Bayar ")
            .append(human(payment.path("method").asText())).append("  ").append(rupiah(payment.path("amount")))
            .append(payment.hasNonNull("change_due") ? "  ·  Kembalian " + rupiah(payment.path("change_due")) : "").append('\n'));
        return output.toString();
    }

    private void print(String text) {
        var printer = PrinterJob.createPrinterJob();
        if (printer == null) {
            alert(window,"Printer tidak ditemukan. Gunakan Simpan salinan untuk menyimpan invoice.");
            return;
        }
        if (printer.showPrintDialog(window)) {
            var layout = printer.getJobSettings().getPageLayout();
            var lines = text.lines().toList();
            int linesPerPage = Math.max(8,(int)(layout.getPrintableHeight()/23));
            boolean printed = true;
            for (int start = 0; start < lines.size() && printed; start += linesPerPage) {
                var content = new Label(String.join("\n",lines.subList(start,Math.min(lines.size(),start + linesPerPage))));
                content.setWrapText(true);
                content.setPrefWidth(layout.getPrintableWidth());
                printed = printer.printPage(layout,content);
            }
            if (printed) {
                printer.endJob();
            } else {
                printer.cancelJob();
                alert(window,"Invoice tidak dapat dikirim ke printer.");
            }
        }
    }

    private void report() {
        var page = page("Ringkasan bengkel","Pantau penjualan, penerimaan kas, servis, dan ketersediaan sparepart.");
        var today = LocalDate.now(ZoneId.of("Asia/Jakarta"));
        var start = new DatePicker(today.withDayOfMonth(1));
        var end = new DatePicker(today);
        var apply = primary("Tampilkan");
        var export = new Button("Ekspor CSV");
        export.setDisable(true);
        var widgets = new VBox(16);
        var scroll = new ScrollPane(widgets);
        scroll.getStyleClass().add("report-scroll");
        scroll.setFitToWidth(true);
        VBox.setVgrow(scroll,Priority.ALWAYS);
        page.getChildren().addAll(new HBox(10,new Label("Dari"),start,new Label("Sampai"),end,apply,export),scroll);
        main.setCenter(page);
        Runnable reload = () -> {
            if (start.getValue()==null || end.getValue()==null) {
                message.setText("Pilih tanggal awal dan akhir.");
                return;
            }
            int screen = viewGeneration;
            run(api.get("/api/reports/summary?from="+start.getValue()+"&to="+end.getValue()),data -> {
                if (screen != viewGeneration) {
                    return;
                }
                widgets.getChildren().setAll(summaryCards(data),chart(data.path("trend")),
                    label("Sparepart terlaris","section-title"),label(asText(data.path("top"),"product","quantity"),"muted"));
                export.setDisable(false);
                export.setOnAction(event -> saveText(reportCsv(data),"pandawa-laporan-" + end.getValue() + ".csv","CSV","*.csv"));
            });
        };
        apply.setOnAction(event -> reload.run());
        reload.run();
    }

    private Node summaryCards(JsonNode data) {
        var cards = new TilePane(12,12);
        cards.setPrefColumns(4);
        List.of("revenue=Omzet","sales=Penjualan sparepart","services=Pendapatan jasa","paid=Kas diterima",
            "outstanding=Piutang","cost=HPP","gross=Laba kotor","operating=Laba operasional","expenses=Biaya operasi",
            "bookings=Booking aktif","workOrders=Pekerjaan aktif","lowStock=Stok minimum").forEach(pair -> {
                String[] field = pair.split("=",2);
                JsonNode value = data.path(field[0]);
                boolean count = List.of("bookings","workOrders","lowStock").contains(field[0]);
                var card = new VBox(7,label(field[1],"muted"),label(count ? value.asText() : rupiah(value),"card-value"));
                card.setPrefWidth(196);
                card.getStyleClass().add("metric");
                cards.getChildren().add(card);
            });
        return cards;
    }

    private Node chart(JsonNode trend) {
        var chart = new LineChart<String,Number>(new CategoryAxis(),new NumberAxis());
        chart.setTitle("Omzet harian");
        chart.setLegendVisible(false);
        chart.setAnimated(false);
        chart.setPrefHeight(255);
        var series = new XYChart.Series<String,Number>();
        trend.forEach(row -> series.getData().add(new XYChart.Data<>(row.path("date").asText(),row.path("total").decimalValue())));
        chart.getData().add(series);
        return chart;
    }

    private String reportCsv(JsonNode report) {
        var csv = new StringBuilder("\ufeffIndikator,Nilai\n");
        var fields = report.fields();
        while (fields.hasNext()) {
            var field = fields.next();
            if (field.getValue().isNumber()) {
                csv.append(field.getKey()).append(',').append(field.getValue().asText()).append('\n');
            }
        }
        csv.append("\nTanggal,Omzet\n");
        report.path("trend").forEach(row -> csv.append(row.path("date").asText()).append(',').append(row.path("total").asText()).append('\n'));
        return csv.toString();
    }

    private void company() {
        var page = page("Profil perusahaan","Identitas, kontak, dan informasi bengkel PANDAWA MOTOR.");
        main.setCenter(page);
        int screen = viewGeneration;
        run(api.get("/api/company-profile"),profile -> {
            if (screen != viewGeneration) {
                return;
            }
            var name = label(profile.path("brand").asText(),"page-title");
            var body = label(profile.path("description").asText("")+"\n\n"+profile.path("address").asText(""),"company-copy");
            body.setWrapText(true);
            var banner = new VBox(10,name,label(profile.path("legal_name").asText(),"section-title"),
                label(profile.path("tagline").asText(""),"muted"),body);
            banner.getStyleClass().add("metric");
            page.getChildren().add(banner);
            if (profile.hasNonNull("logo_key")) {
                var logo = new Button("Lihat logo");
                logo.setOnAction(event -> image(profile.path("logo_key").asText()));
                banner.getChildren().add(0,logo);
            }
            var links = new FlowPane(9,9);
            for (String key : List.of("contacts","services","clients","gallery")) {
                var button = new Button(menu.get(key).getText());
                button.setOnAction(event -> menu.get(key).fire());
                links.getChildren().add(button);
            }
            if (allowed(ADMIN,role)) {
                var edit = primary("Edit profil");
                edit.setOnAction(event -> {
                    var action = new Action("Edit profil usaha","profile-save",ADMIN,false,List.of(text("brand","Nama merek"),
                        text("tagline","Tagline"),area("description","Tentang perusahaan"),area("address","Alamat"),
                        text("city","Kota"),text("postalCode","Kode pos"),file("image","Logo resmi")),List.of());
                    promptPost(action,profile,action.code(),Map.of(),null);
                });
                links.getChildren().add(edit);
            }
            page.getChildren().add(links);
        });
    }

    private VBox page(String title,String description) {
        var copy = label(description,"muted");
        copy.setWrapText(true);
        var page = new VBox(14,label(title,"page-title"),copy);
        page.getStyleClass().add("page");
        return page;
    }

    private TableView<JsonNode> table(List<Column> columns) {
        var table = new TableView<JsonNode>();
        table.setPlaceholder(new Label("Data belum tersedia."));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        for (Column column : columns) {
            var header = new TableColumn<JsonNode,String>(column.label());
            header.setMinWidth(90);
            header.setCellValueFactory(cell -> {
                var value = cell.getValue().path(column.key());
                String text = value.isMissingNode() || value.isNull() ? "—"
                    : column.label().contains("(Rp)") ? rupiah(value)
                    : value.isBoolean() ? value.asBoolean() ? "Ya" : "Tidak" : human(value.asText());
                return new ReadOnlyStringWrapper(text);
            });
            table.getColumns().add(header);
        }
        return table;
    }

    private void replaceRows(TableView<JsonNode> table,JsonNode rows) {
        var data = new ArrayList<JsonNode>();
        rows.forEach(data::add);
        table.getItems().setAll(data);
    }

    private void details(String title,String text) {
        var body = new TextArea(text);
        body.setEditable(false);
        body.setWrapText(true);
        var dialog = new Alert(Alert.AlertType.INFORMATION);
        dialog.initOwner(window);
        dialog.setTitle(title);
        dialog.setHeaderText(null);
        dialog.getDialogPane().setContent(body);
        dialog.showAndWait();
    }

    private String asText(JsonNode rows,String... fields) {
        var output = new StringBuilder();
        for (JsonNode row : rows) {
            var values = new ArrayList<String>();
            for (String field : fields) {
                if (row.hasNonNull(field)) {
                    String value = row.path(field).asText();
                    values.add(List.of("price","cost").contains(field) ? rupiah(row.path(field)) : human(value));
                }
            }
            output.append(String.join("  ·  ",values)).append('\n');
        }
        return output.length() == 0 ? "Belum ada data.\n" : output.toString();
    }

    private void backup() {
        var chooser = new FileChooser();
        chooser.setTitle("Simpan cadangan database");
        chooser.setInitialFileName("pandawa-backup-" + LocalDate.now() + ".sql");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Cadangan MySQL","*.sql"));
        var selected = chooser.showSaveDialog(window);
        if (selected == null) {
            return;
        }
        message.setText("Membuat cadangan database…");
        run(CompletableFuture.runAsync(() -> {
            try {
                portable.backup(selected.toPath());
            } catch (IOException | InterruptedException error) {
                throw new IllegalStateException("Cadangan gagal. Periksa log mysql-backup.log.",error);
            }
        }),ignored -> message.setText("Cadangan database berhasil disimpan."));
    }

    private void saveText(String text,String name,String format,String pattern) {
        var chooser = new FileChooser();
        chooser.setInitialFileName(name);
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(format,pattern));
        var file = chooser.showSaveDialog(window);
        if (file != null) {
            try {
                Files.writeString(file.toPath(),text,StandardCharsets.UTF_8);
                message.setText("Berkas berhasil disimpan.");
            } catch (IOException error) {
                alert(window,"Berkas tidak dapat disimpan.");
            }
        }
    }

    private <T> void run(CompletableFuture<T> action,Consumer<T> completed) {
        action.whenComplete((value,error) -> Platform.runLater(() -> {
            if (error == null) {
                completed.accept(value);
            } else {
                showError(error);
            }
        }));
    }

    private void showError(Throwable error) {
        Throwable failure = ApiClient.cause(error);
        if (failure instanceof ApiClient.Problem problem && problem.status() == 401 && role != null) {
            showLogin();
        } else {
            message.setText(errorText(failure));
        }
    }

    private String errorText(Throwable error) {
        Throwable failure = ApiClient.cause(error);
        return failure instanceof IOException ? "Koneksi ke backend gagal. Periksa apakah server berjalan."
            : failure.getMessage() == null ? "Terjadi kesalahan." : failure.getMessage();
    }

    private void clearMessage() { message.setText(""); }
    private String rupiah(JsonNode amount) { return rupiah(amount.decimalValue()); }
    private String rupiah(BigDecimal amount) { return "Rp " + idr.format(amount); }

    private static Label label(String text,String style) {
        var label = new Label(text);
        label.getStyleClass().add(style);
        return label;
    }

    private static Button primary(String text) {
        var button = new Button(text);
        button.getStyleClass().add("primary");
        return button;
    }

    private static String human(String code) {
        return switch (code) {
            case "SUPER_ADMIN" -> "Super Admin";
            case "OWNER" -> "Owner";
            case "CASHIER" -> "Kasir";
            case "MECHANIC" -> "Mekanik";
            case "CUSTOMER" -> "Pelanggan";
            case "PENDING" -> "Menunggu";
            case "CONFIRMED" -> "Dikonfirmasi";
            case "FULFILLED" -> "Diserahkan";
            case "CANCELLED" -> "Dibatalkan";
            case "CHECKED_IN" -> "Check-in";
            case "NO_SHOW" -> "Tidak hadir";
            case "COMPLETED" -> "Selesai";
            case "OPEN" -> "Dibuka";
            case "INSPECTION" -> "Inspeksi";
            case "WAITING_APPROVAL" -> "Menunggu persetujuan";
            case "APPROVED" -> "Disetujui";
            case "IN_PROGRESS" -> "Dikerjakan";
            case "WAITING_PARTS" -> "Menunggu sparepart";
            case "QUALITY_CHECK" -> "Pemeriksaan akhir";
            case "ISSUED" -> "Terbit";
            case "VOID" -> "Batal";
            case "DRAFT" -> "Draf";
            case "ORDERED" -> "Dipesan";
            case "PARTIALLY_RECEIVED" -> "Diterima sebagian";
            case "RECEIVED" -> "Diterima";
            case "SELF_SERVICE" -> "Pelanggan";
            case "CASH" -> "Tunai";
            case "TRANSFER" -> "Transfer";
            case "QRIS_DEMO" -> "QRIS simulasi";
            default -> code;
        };
    }
}
