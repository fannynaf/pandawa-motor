package com.pandawamotor.backend.operations;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

record Fields(Map<String, Object> values) {
    static final BigDecimal MAX_MONEY = new BigDecimal("9999999999999.99");

    String optional(String key, int length) {
        Object value = values.get(key);
        if (value == null) {
            return null;
        }
        if (!(value instanceof String) && !(value instanceof Number)) {
            throw Problem.input("Nilai " + key + " tidak sah.");
        }
        String text = value.toString().strip();
        if (text.length() > length) {
            throw Problem.input("Nilai " + key + " terlalu panjang.");
        }
        return text.isBlank() ? null : text;
    }

    String text(String key, int length) {
        String value = optional(key, length);
        if (value == null) {
            throw Problem.input("Isi kolom " + key + ".");
        }
        return value;
    }

    String password(String key) {
        Object value = values.get(key);
        if (!(value instanceof String password) || password.length() > 72
                || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
            throw Problem.input("Kata sandi maksimal 72 byte.");
        }
        return password;
    }

    Long optionalId(String key) {
        String value = optional(key, 19);
        if (value == null) {
            return null;
        }
        try {
            long id = Long.parseLong(value);
            if (id > 0) {
                return id;
            }
        } catch (NumberFormatException ignored) {
            // Use the same validation error for all invalid identifiers.
        }
        throw Problem.input("Pilih " + key + " yang valid.");
    }

    long id(String key) {
        Long id = optionalId(key);
        if (id == null) {
            throw Problem.input("Pilih " + key + ".");
        }
        return id;
    }

    int count(String key, int lower, int upper) {
        String value = text(key, 12);
        try {
            int number = Integer.parseInt(value);
            if (number >= lower && number <= upper) {
                return number;
            }
        } catch (NumberFormatException ignored) {
            // A non-integer is outside the allowed range.
        }
        throw Problem.input(key + " harus bilangan bulat antara " + lower + " dan " + upper + ".");
    }

    BigDecimal optionalMoney(String key) {
        String value = optional(key, 18);
        if (value == null) {
            return null;
        }
        if (!value.matches("[0-9]{1,13}(\\.[0-9]{1,2})?")) {
            throw Problem.input("Gunakan angka untuk " + key + ", dengan paling banyak dua desimal.");
        }
        return new BigDecimal(value).setScale(2, RoundingMode.UNNECESSARY);
    }

    BigDecimal money(String key) {
        BigDecimal amount = optionalMoney(key);
        if (amount == null) {
            throw Problem.input("Isi nominal " + key + ".");
        }
        return amount;
    }

    BigDecimal zeroIfBlank(String key) {
        BigDecimal amount = optionalMoney(key);
        return amount == null ? BigDecimal.ZERO : amount;
    }

    String selected(String key, String... allowed) {
        String value = text(key, 40);
        if (!List.of(allowed).contains(value)) {
            throw Problem.input("Pilihan " + key + " tidak sah.");
        }
        return value;
    }

    boolean flag(String key) {
        Object value = values.get(key);
        return value instanceof Boolean flag ? flag : "true".equalsIgnoreCase(optional(key, 5));
    }

    LocalDate date(String key) {
        try {
            return LocalDate.parse(text(key, 10));
        } catch (DateTimeParseException error) {
            throw Problem.input("Masukkan tanggal " + key + " dengan format YYYY-MM-DD.");
        }
    }

    LocalDateTime dateTime(String key) {
        try {
            return LocalDateTime.parse(text(key, 16).replace(' ', 'T'));
        } catch (DateTimeParseException error) {
            throw Problem.input("Masukkan " + key + " dengan format YYYY-MM-DD HH:mm.");
        }
    }

    List<Fields> lines(String key) {
        if (!(values.get(key) instanceof List<?> items) || items.isEmpty() || items.size() > 50) {
            throw Problem.input("Masukkan 1 sampai 50 baris " + key + ".");
        }
        List<Fields> converted = new ArrayList<>();
        for (Object item : items) {
            if (!(item instanceof Map<?, ?> map)) {
                throw Problem.input("Format baris " + key + " tidak sah.");
            }
            Map<String, Object> row = new HashMap<>();
            map.forEach((column, value) -> row.put(column.toString(), value));
            converted.add(new Fields(row));
        }
        return converted;
    }

    String requestId() {
        try {
            return UUID.fromString(text("requestId", 36)).toString();
        } catch (IllegalArgumentException error) {
            throw Problem.input("ID permintaan tidak sah.");
        }
    }
}
