package com.pandawamotor.backend.operations;

import java.util.List;

public record Operator(long id, String username, String role) {
    void require(String... roles) {
        if (!is("SUPER_ADMIN") && !List.of(roles).contains(role)) {
            throw Problem.forbidden();
        }
    }

    boolean is(String code) {
        return code.equals(role);
    }

    boolean manages() {
        return is("OWNER") || is("SUPER_ADMIN");
    }
}
