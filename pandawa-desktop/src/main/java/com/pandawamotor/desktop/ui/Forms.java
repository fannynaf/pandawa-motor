package com.pandawamotor.desktop.ui;

import com.fasterxml.jackson.databind.JsonNode;
import com.pandawamotor.desktop.client.ApiClient;
import java.io.IOException;
import java.nio.file.Files;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Window;

final class Forms {
    record Field(String key, String label, String kind, String source) {}
    record Choice(String value, String display, String lookup, String barcode) {
        @Override public String toString() { return display; }
    }
    record LineInput(String label, List<Field> fields, List<Map<String, Object>> initial) {}
    record Bound(Node node, Supplier<Object> value) {}

    static Field text(String key, String label) { return new Field(key, label, "text", ""); }
    static Field password(String key, String label) { return new Field(key, label, "secret", ""); }
    static Field area(String key, String label) { return new Field(key, label, "area", ""); }
    static Field check(String key, String label) { return new Field(key, label, "check", ""); }
    static Field file(String key, String label) { return new Field(key, label, "file", ""); }
    static Field date(String key, String label) { return new Field(key, label, "date", ""); }
    static Field choose(String key, String label, String view) { return new Field(key, label, "reference", view); }
    static Field options(String key, String label, String choices) { return new Field(key, label, "options", choices); }

    private final Window window;
    private final ApiClient api;

    Forms(Window window, ApiClient api) {
        this.window = window;
        this.api = api;
    }

    CompletableFuture<Map<String, Object>> prompt(String title, List<Field> fields,
            Map<String, Object> initial, LineInput lines) {
        var views = new LinkedHashMap<String, CompletableFuture<JsonNode>>();
        var inputs = new ArrayList<>(fields);
        if (lines != null) {
            inputs.addAll(lines.fields());
        }
        for (Field field : inputs) {
            if ("reference".equals(field.kind())) {
                views.computeIfAbsent(field.source(), this::fetch);
            }
        }
        var pending = new CompletableFuture<Map<String, Object>>();
        CompletableFuture.allOf(views.values().toArray(CompletableFuture[]::new)).whenComplete((value, failure) ->
            Platform.runLater(() -> {
                if (failure != null) {
                    pending.completeExceptionally(failure);
                    return;
                }
                Map<String, JsonNode> references = new HashMap<>();
                views.forEach((key, future) -> references.put(key, future.join()));
                try {
                    pending.complete(show(title, fields, initial, lines, references));
                } catch (RuntimeException error) {
                    pending.completeExceptionally(error);
                }
            }));
        return pending;
    }

    private CompletableFuture<JsonNode> fetch(String source) {
        String[] parts = source.split(":", 2);
        return api.data(parts[0], "", 0, parts.length == 2 ? Long.parseLong(parts[1]) : null);
    }

    private Map<String, Object> show(String title, List<Field> fields, Map<String, Object> initial,
            LineInput lines, Map<String, JsonNode> refs) {
        var dialog = new Dialog<Map<String, Object>>();
        dialog.initOwner(window);
        dialog.setTitle(title);
        dialog.setHeaderText(title);
        var confirm = new ButtonType("Simpan", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().setAll(confirm, ButtonType.CANCEL);
        dialog.getDialogPane().getStylesheets().add(Forms.class.getResource("/css/workbench.css").toExternalForm());
        var entries = new LinkedHashMap<String, Bound>();
        var box = new VBox(10);
        box.setPadding(new Insets(10, 15, 10, 4));
        for (Field field : fields) {
            Bound bound = bind(field, initial.get(field.key()), refs);
            entries.put(field.key(), bound);
            box.getChildren().addAll(new Label(field.label()), bound.node());
        }
        var items = new ArrayList<Map<String, Object>>();
        if (lines != null) {
            items.addAll(lines.initial());
            box.getChildren().add(lineEditor(lines, items, refs));
        }
        var scroll = new ScrollPane(box);
        scroll.setFitToWidth(true);
        scroll.setPrefViewportWidth(490);
        scroll.setPrefViewportHeight(Math.min(555, 105 + fields.size() * 62 + (lines == null ? 0 : 205)));
        dialog.getDialogPane().setContent(scroll);
        var data = new java.util.concurrent.atomic.AtomicReference<Map<String, Object>>();
        dialog.getDialogPane().lookupButton(confirm).addEventFilter(ActionEvent.ACTION, event -> {
            try {
                Map<String, Object> result = new LinkedHashMap<>(initial);
                entries.forEach((key, bound) -> result.put(key, bound.value().get()));
                if (lines != null) {
                    result.put("items", List.copyOf(items));
                }
                data.set(result);
            } catch (RuntimeException error) {
                event.consume();
                alert(window, error.getMessage());
            }
        });
        dialog.setResultConverter(button -> button == confirm ? data.get() : null);
        return dialog.showAndWait().orElse(null);
    }

    private Node lineEditor(LineInput config, List<Map<String, Object>> items, Map<String, JsonNode> refs) {
        var list = new ListView<String>();
        list.setPrefHeight(125);
        Runnable refresh = () -> list.getItems().setAll(items.stream().map(item ->
            config.fields().stream().map(field -> displayValue(field, item.get(field.key()), refs))
                .filter(value -> !value.isBlank()).reduce((a, b) -> a + "  ·  " + b).orElse("")).toList());
        refresh.run();
        var add = new Button("Tambah baris");
        add.setOnAction(event -> {
            var result = show(config.label(), config.fields(), Map.of(), null, refs);
            if (result != null) {
                items.add(result);
                refresh.run();
            }
        });
        var edit = new Button("Ubah baris");
        edit.setOnAction(event -> {
            int index = list.getSelectionModel().getSelectedIndex();
            if (index >= 0) {
                var updated = show(config.label(), config.fields(), items.get(index), null, refs);
                if (updated != null) {
                    items.set(index, updated);
                    refresh.run();
                }
            }
        });
        var remove = new Button("Hapus baris");
        remove.setOnAction(event -> {
            int index = list.getSelectionModel().getSelectedIndex();
            if (index >= 0) {
                items.remove(index);
                refresh.run();
            }
        });
        edit.disableProperty().bind(list.getSelectionModel().selectedIndexProperty().lessThan(0));
        remove.disableProperty().bind(edit.disableProperty());
        return new VBox(8, new Label(config.label()), list, new HBox(8, add, edit, remove));
    }

    private String displayValue(Field field, Object value, Map<String, JsonNode> refs) {
        if (value == null) {
            return "";
        }
        if (!"reference".equals(field.kind())) {
            return value.toString();
        }
        var choices = new ArrayList<Choice>();
        refs.get(field.source()).forEach(row -> choices.add(choice(row)));
        return choices.stream().filter(choice -> choice.value().equals(value.toString()))
            .map(Choice::display).findFirst().orElse(value.toString());
    }

    private Bound bind(Field field, Object initial, Map<String, JsonNode> refs) {
        String text = initial == null ? "" : initial.toString();
        return switch (field.kind()) {
            case "reference", "options" -> choices(field, text, refs);
            case "check" -> {
                var input = new CheckBox();
                input.setSelected("true".equalsIgnoreCase(text) || "1".equals(text));
                yield new Bound(input, input::isSelected);
            }
            case "file" -> file();
            case "date" -> {
                var input = new DatePicker(text.isBlank() ? null : LocalDate.parse(text.substring(0, 10)));
                input.setMaxWidth(Double.MAX_VALUE);
                yield new Bound(input, () -> input.getValue() == null ? "" : input.getValue().toString());
            }
            case "area" -> {
                var input = new TextArea(text);
                input.setWrapText(true);
                input.setPrefRowCount(3);
                yield new Bound(input, input::getText);
            }
            default -> {
                TextField input = "secret".equals(field.kind()) ? new PasswordField() : new TextField(text);
                if (field.label().contains("YYYY-MM-DD")) {
                    input.setPromptText("YYYY-MM-DD HH:mm");
                }
                yield new Bound(input, input::getText);
            }
        };
    }

    private Bound choices(Field field, String initial, Map<String, JsonNode> refs) {
        var dropdown = new ComboBox<Choice>();
        var entries = new ArrayList<Choice>();
        if ("reference".equals(field.kind())) {
            refs.get(field.source()).forEach(row -> entries.add(choice(row)));
        } else {
            for (String option : field.source().split("\\|")) {
                String[] pair = option.split("=", 2);
                entries.add(new Choice(pair[0], pair.length > 1 ? pair[1] : pair[0], pair[0], ""));
            }
        }
        dropdown.setMaxWidth(Double.MAX_VALUE);
        dropdown.setPromptText("Pilih " + field.label());
        dropdown.getItems().setAll(entries);
        dropdown.setValue(entries.stream().filter(item -> item.value().equals(initial)).findFirst().orElse(null));
        if ("reference".equals(field.kind())) {
            dropdown.setEditable(true);
            dropdown.setConverter(new javafx.util.StringConverter<>() {
                @Override public String toString(Choice choice) { return choice == null ? "" : choice.display(); }
                @Override public Choice fromString(String value) {
                    if (value == null || value.isBlank()) {
                        return null;
                    }
                    return entries.stream().filter(item -> item.display().equalsIgnoreCase(value.strip())
                        || item.lookup().equalsIgnoreCase(value.strip()) || item.barcode().equalsIgnoreCase(value.strip()) || item.value().equals(value.strip()))
                        .findFirst().orElse(null);
                }
            });
        }
        return new Bound(dropdown, () -> {
            Choice value = dropdown.getValue();
            if (dropdown.isEditable()) {
                String typed = dropdown.getEditor().getText();
                if (typed == null || typed.isBlank()) {
                    return "";
                }
                value = dropdown.getConverter().fromString(typed);
                if (value == null) {
                    throw new IllegalArgumentException("Pilih " + field.label() + " dari daftar.");
                }
            }
            return value == null ? "" : value.value();
        });
    }

    private Choice choice(JsonNode row) {
        String id = row.path("id").asText();
        String label = first(row, "name", "number", "plate", "title", "username", "label");
        String code = first(row, "sku", "plate", "code", "barcode", "number");
        String display = label.isBlank() ? id : label;
        if (!code.isBlank() && !code.equals(label)) {
            display += " · " + code;
        }
        return new Choice(id, display, code.isBlank() ? label : code, row.path("barcode").asText(""));
    }

    private String first(JsonNode row, String... keys) {
        for (String key : keys) {
            if (!row.path(key).asText("").isBlank()) {
                return row.path(key).asText();
            }
        }
        return "";
    }

    private Bound file() {
        var selection = new java.util.concurrent.atomic.AtomicReference<java.io.File>();
        var label = new Label("Belum dipilih");
        var choose = new Button("Pilih foto");
        choose.setOnAction(event -> {
            var dialog = new FileChooser();
            dialog.setTitle("Pilih foto PNG atau JPEG");
            dialog.getExtensionFilters().add(new FileChooser.ExtensionFilter("Foto", "*.png", "*.jpg", "*.jpeg"));
            var selected = dialog.showOpenDialog(window);
            if (selected != null) {
                selection.set(selected);
                label.setText(selected.getName());
            }
        });
        HBox.setHgrow(label, Priority.ALWAYS);
        return new Bound(new HBox(10, choose, label), () -> {
            var selected = selection.get();
            if (selected == null) {
                return "";
            }
            try {
                if (Files.size(selected.toPath()) > 2 * 1024 * 1024) {
                    throw new IllegalArgumentException("Ukuran foto maksimal 2 MB.");
                }
                return Base64.getEncoder().encodeToString(Files.readAllBytes(selected.toPath()));
            } catch (IOException error) {
                throw new IllegalArgumentException("Foto tidak dapat dibaca.", error);
            }
        });
    }

    static void alert(Window owner, String message) {
        var alert = new Alert(Alert.AlertType.INFORMATION, message == null ? "Terjadi kesalahan." : message);
        alert.initOwner(owner);
        alert.setHeaderText(null);
        alert.showAndWait();
    }
}
