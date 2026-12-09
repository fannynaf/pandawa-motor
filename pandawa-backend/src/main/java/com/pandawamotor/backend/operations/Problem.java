package com.pandawamotor.backend.operations;

import org.springframework.http.HttpStatus;

final class Problem extends RuntimeException {
    final HttpStatus status;

    private Problem(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    static Problem input(String message) {
        return new Problem(HttpStatus.BAD_REQUEST, message);
    }

    static Problem conflict(String message) {
        return new Problem(HttpStatus.CONFLICT, message);
    }

    static Problem forbidden() {
        return new Problem(HttpStatus.FORBIDDEN, "Akses untuk tindakan ini tidak tersedia.");
    }

    static Problem unauthorized() {
        return new Problem(HttpStatus.UNAUTHORIZED, "Nama pengguna atau kata sandi salah, atau sesi sudah berakhir.");
    }

    static Problem missing() {
        return new Problem(HttpStatus.NOT_FOUND, "Data tidak ditemukan.");
    }
}
