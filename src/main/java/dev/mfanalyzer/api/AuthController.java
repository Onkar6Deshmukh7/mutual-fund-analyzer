package dev.mfanalyzer.api;

import jakarta.servlet.http.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.security.SecureRandom;
import java.time.*;
import java.util.*;

@RestController
@RequestMapping("/api")
public class AuthController {
    private final JdbcTemplate db;
    private final PasswordEncoder passwords;
    private final boolean secure;
    private final String dummyHash;
    public AuthController(JdbcTemplate db, PasswordEncoder passwords, @Value("${app.secure-cookies}") boolean secure) {
        this.db = db; this.passwords = passwords; this.secure = secure; this.dummyHash = passwords.encode(UUID.randomUUID().toString());
    }
    public record Credentials(@NotBlank @Email @Size(max=254) String email, @NotBlank @Size(min=12,max=64) String password) {}
    @GetMapping("/csrf") Map<String, String> csrf(CsrfToken token) { return Map.of("token", token.getToken(), "header", token.getHeaderName()); }
    @PostMapping("/auth/register") @Transactional
    Map<String, String> register(@Valid @RequestBody Credentials c, HttpServletResponse response) {
        if (c.password().getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) throw new IllegalArgumentException("Password must be at most 72 UTF-8 bytes");
        UUID id = UUID.randomUUID(); String email = c.email().strip().toLowerCase(Locale.ROOT);
        try { db.update("INSERT INTO app_user(id,email,password_hash) VALUES (?,?,?)", id, email, passwords.encode(c.password())); }
        catch (DuplicateKeyException e) { throw new ResponseStatusException(HttpStatus.CONFLICT, "Unable to create account with these details"); }
        session(id, response); return Map.of("email", email);
    }
    @PostMapping("/auth/login")
    Map<String, String> login(@Valid @RequestBody Credentials c, HttpServletResponse response) {
        String email = c.email().strip().toLowerCase(Locale.ROOT);
        var users = db.query("SELECT id,password_hash FROM app_user WHERE email=?", (rs, row) -> Map.entry(rs.getObject(1, UUID.class), rs.getString(2)), email);
        boolean valid = passwords.matches(c.password(), users.isEmpty() ? dummyHash : users.getFirst().getValue());
        if (users.isEmpty() || !valid) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Email or password is incorrect");
        session(users.getFirst().getKey(), response); return Map.of("email", email);
    }
    private void session(UUID id, HttpServletResponse response) {
        byte[] bytes = new byte[32]; new SecureRandom().nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        db.update("DELETE FROM login_session WHERE expires_at < CURRENT_TIMESTAMP");
        db.update("INSERT INTO login_session(token_hash,user_id,expires_at) VALUES (?,?,?)", SecurityConfig.hash(token), id, OffsetDateTime.now(ZoneOffset.UTC).plusDays(7));
        cookie(response, token, Duration.ofDays(7));
    }
    private void cookie(HttpServletResponse response, String token, Duration age) {
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from("MF_SESSION", token).httpOnly(true).secure(secure).sameSite("Strict").path("/").maxAge(age).build().toString());
    }
    @GetMapping("/auth/me") Map<String, String> me(Authentication auth) {
        return Map.of("email", db.queryForObject("SELECT email FROM app_user WHERE id=?", String.class, UUID.fromString(auth.getName())));
    }
    @PostMapping("/auth/logout") void logout(HttpServletRequest request, HttpServletResponse response) {
        if (request.getCookies() != null) for (var cookie : request.getCookies()) if (cookie.getName().equals("MF_SESSION"))
            db.update("DELETE FROM login_session WHERE token_hash=?", SecurityConfig.hash(cookie.getValue()));
        cookie(response, "", Duration.ZERO);
    }
    @DeleteMapping("/account") @Transactional
    void delete(Authentication auth, HttpServletResponse response) {
        db.update("DELETE FROM app_user WHERE id=?", UUID.fromString(auth.getName())); cookie(response, "", Duration.ZERO);
    }
}
