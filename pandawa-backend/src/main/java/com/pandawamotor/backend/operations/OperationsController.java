package com.pandawamotor.backend.operations;

import java.util.List;
import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
class OperationsController {
    private final Accounts accounts;
    private final Operations operations;
    private final ReadModels reads;
    private final Administration admin;

    OperationsController(Accounts accounts, Operations operations, ReadModels reads, Administration admin) {
        this.accounts = accounts;
        this.operations = operations;
        this.reads = reads;
        this.admin = admin;
    }

    @GetMapping("/auth/state")
    Map<String, Object> state() {
        return accounts.setupState();
    }

    @PostMapping("/auth/setup")
    Map<String, Object> setup(@RequestBody Map<String, Object> request) {
        return accounts.setup(new Fields(request));
    }

    @PostMapping("/auth/login")
    Map<String, Object> login(@RequestBody Map<String, Object> request) {
        return accounts.login(new Fields(request));
    }

    @GetMapping("/auth/me")
    Operator me(@AuthenticationPrincipal Operator user) {
        return user;
    }

    @PostMapping("/auth/logout")
    ResponseEntity<Void> logout(@RequestHeader(HttpHeaders.AUTHORIZATION) String header) {
        accounts.logout(header.substring(7));
        return ResponseEntity.noContent().build();
    }

    @GetMapping({"/data/{view}", "/{view:products|customers|bookings|work-orders|orders|purchases|inventory}"})
    List<Map<String, Object>> data(@AuthenticationPrincipal Operator user, @PathVariable String view,
            @RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "0") int page,
            @RequestParam(required = false) Long id) {
        return reads.data(user, "inventory".equals(view) ? "stock" : view, q, page, id);
    }

    @PostMapping("/actions/{action}")
    Map<String, Object> action(@AuthenticationPrincipal Operator user, @PathVariable String action,
            @RequestBody Map<String, Object> request) {
        if (!action.matches("[a-z-]{1,40}")) {
            throw Problem.missing();
        }
        return operations.run(user, action, request);
    }

    @GetMapping("/invoices/{id}")
    Map<String, Object> invoice(@AuthenticationPrincipal Operator user, @PathVariable long id) {
        return reads.invoice(user, id);
    }

    @GetMapping("/work-orders/{id}")
    Map<String, Object> work(@AuthenticationPrincipal Operator user, @PathVariable long id) {
        return reads.workDetail(user, id);
    }

    @GetMapping("/company-profile")
    Map<String, Object> profile() {
        return reads.profile();
    }

    @GetMapping("/reports/summary")
    Map<String, Object> report(@AuthenticationPrincipal Operator user,
            @RequestParam(required = false) String from, @RequestParam(required = false) String to) {
        return reads.report(user, from, to);
    }

    @GetMapping("/media/{id}")
    ResponseEntity<byte[]> image(@AuthenticationPrincipal Operator user, @PathVariable String id) {
        var asset = admin.media(user, id);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .contentType(MediaType.parseMediaType((String) asset.get("mime")))
            .body((byte[]) asset.get("contents"));
    }

    @ExceptionHandler(Problem.class)
    ResponseEntity<Map<String, String>> problem(Problem error) {
        return ResponseEntity.status(error.status).body(Map.of("message", error.getMessage()));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<Map<String, String>> constraints() {
        return problem(Problem.conflict("Data sudah digunakan, tidak valid, atau memiliki hubungan yang tidak dapat diubah."));
    }

    @ExceptionHandler(TransientDataAccessException.class)
    ResponseEntity<Map<String, String>> lock() {
        return problem(Problem.conflict("Data sedang diperbarui. Coba kirim kembali."));
    }
}
