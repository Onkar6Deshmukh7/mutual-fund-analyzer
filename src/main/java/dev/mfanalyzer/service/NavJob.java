package dev.mfanalyzer.service;

import dev.mfanalyzer.importer.NavParser;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;

@Service
public class NavJob {
    private final JdbcTemplate db; private final NavStore store; private final boolean enabled; private final URI uri;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();
    public NavJob(JdbcTemplate db, NavStore store, @Value("${app.nav.enabled}") boolean enabled, @Value("${app.nav.url}") URI uri) {
        this.db = db; this.store = store; this.enabled = enabled; this.uri = uri;
    }
    @Scheduled(cron="${app.nav.cron}", zone="Asia/Kolkata")
    public void scheduled() { if (enabled) refresh(); }
    @Async @EventListener(ApplicationReadyEvent.class)
    public void initialRefresh() { if (enabled) refresh(); }
    public synchronized void refresh() {
        UUID run = UUID.randomUUID(); db.update("INSERT INTO job_run(id,status) VALUES (?,?)", run, "RUNNING");
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                var request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(45)).header("User-Agent", "MutualFundAnalyzer/0.1").GET().build();
                var response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
                byte[] bytes;
                try (var body = response.body()) {
                    if (response.statusCode() != 200) throw new IllegalStateException("HTTP failure");
                    bytes = body.readNBytes(10 * 1024 * 1024 + 1);
                }
                if (bytes.length > 10 * 1024 * 1024) throw new IllegalArgumentException("Feed too large");
                var prices = new NavParser().parse(new String(bytes, StandardCharsets.UTF_8));
                LocalDate latest = prices.stream().map(NavParser.Price::date).max(LocalDate::compareTo).orElseThrow();
                LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
                if (latest.isBefore(today.minusDays(5)) || latest.isAfter(today)) throw new IllegalArgumentException("Stale or future feed");
                int rows = store.save(prices);
                db.update("UPDATE job_run SET status='SUCCESS',finished_at=CURRENT_TIMESTAMP,rows_loaded=? WHERE id=?", rows, run); return;
            } catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
            catch (Exception e) {
                if (attempt < 2) try { Thread.sleep(1000L * (attempt + 1)); } catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); break; }
            }
        }
        db.update("UPDATE job_run SET status='FAILED',finished_at=CURRENT_TIMESTAMP,message=? WHERE id=?", "NAV refresh failed after retries. Check provider availability and server connectivity.", run);
        org.slf4j.LoggerFactory.getLogger(NavJob.class).error("NAV refresh failed; holdings may be stale");
    }
    public Map<String,Object> status() {
        var rows = db.queryForList("SELECT status,started_at,finished_at,rows_loaded,message FROM job_run ORDER BY started_at DESC LIMIT 1");
        return rows.isEmpty() ? Map.of("status", "NOT_RUN", "message", enabled ? "Waiting for scheduled refresh" : "Automatic refresh disabled in local development") : rows.getFirst();
    }
}
