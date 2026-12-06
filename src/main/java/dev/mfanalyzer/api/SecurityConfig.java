package dev.mfanalyzer.api;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.csrf.*;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Configuration
public class SecurityConfig {
    public static String hash(String input) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    @Bean PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(12); }
    @Bean SecurityFilterChain chain(HttpSecurity http, JdbcTemplate db, @Value("${app.secure-cookies}") boolean secure) throws Exception {
        var csrf = CookieCsrfTokenRepository.withHttpOnlyFalse();
        csrf.setCookieCustomizer(cookie -> cookie.secure(secure).sameSite("Strict").path("/"));
        http.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .csrf(c -> c.csrfTokenRepository(csrf).csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()))
            .authorizeHttpRequests(a -> a.requestMatchers("/api/config", "/api/csrf", "/api/auth/register", "/api/auth/login", "/actuator/health").permitAll()
                    .requestMatchers("/api/**", "/v3/api-docs/**", "/swagger-ui/**").authenticated().anyRequest().permitAll())
            .exceptionHandling(e -> e.authenticationEntryPoint((request, response, exception) -> jsonError(response, 401, "Please sign in"))
                    .accessDeniedHandler((request, response, exception) -> jsonError(response, 403, "Request could not be verified; refresh and retry")))
            .headers(h -> h.contentSecurityPolicy(c -> c.policyDirectives("default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; connect-src 'self'; frame-ancestors 'none'; base-uri 'self'; form-action 'self'")))
            .addFilterBefore(new AuthFilter(db), UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
    static void jsonError(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status); response.setContentType("application/json");
        response.getWriter().write("{\"message\":\"" + message + "\"}");
    }
    static final class AuthFilter extends OncePerRequestFilter {
        private final JdbcTemplate db;
        private final Map<String, Window> attempts = new ConcurrentHashMap<>();
        private record Window(long start, int count) {}
        AuthFilter(JdbcTemplate db) { this.db = db; }
        @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
            response.setHeader("Cache-Control", "no-store");
            if (request.getMethod().equals("POST") && Set.of("/api/auth/login", "/api/auth/register").contains(request.getRequestURI())) {
                long now = System.currentTimeMillis();
                if (attempts.size() > 10000) attempts.entrySet().removeIf(e -> now - e.getValue().start > 600000);
                if (attempts.size() > 10000) { jsonError(response, 429, "Try again later"); return; }
                var w = attempts.compute(request.getRemoteAddr(), (key, old) -> old == null || now - old.start > 600000 ? new Window(now, 1) : new Window(old.start, old.count + 1));
                if (w.count > 25) { jsonError(response, 429, "Too many sign-in attempts; try again in ten minutes"); return; }
            }
            if (request.getCookies() != null) for (var cookie : request.getCookies()) {
                if (!cookie.getName().equals("MF_SESSION") || cookie.getValue().length() > 100) continue;
                var users = db.query("SELECT user_id FROM login_session WHERE token_hash=? AND expires_at > CURRENT_TIMESTAMP",
                        (rs, row) -> rs.getObject(1, UUID.class), hash(cookie.getValue()));
                if (!users.isEmpty()) SecurityContextHolder.getContext().setAuthentication(
                        new UsernamePasswordAuthenticationToken(users.getFirst().toString(), null, List.of()));
            }
            chain.doFilter(request, response);
        }
    }
}
