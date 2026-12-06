package dev.mfanalyzer.service;

import dev.mfanalyzer.engine.*;
import dev.mfanalyzer.importer.CasParser;
import dev.mfanalyzer.api.SecurityConfig;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

@Service
public class LedgerStore {
    private final JdbcTemplate db;
    public LedgerStore(JdbcTemplate db) { this.db = db; }
    public record ImportResult(UUID id, int added, int duplicates, int total) {}
    public List<Transaction> transactions(UUID user) {
        return db.query("SELECT * FROM fund_transaction WHERE user_id=? ORDER BY trade_date,sequence_no", (rs, row) ->
                new Transaction(rs.getString("folio"), rs.getString("scheme_id"), rs.getObject("trade_date", LocalDate.class), rs.getInt("sequence_no"),
                        Transaction.Type.valueOf(rs.getString("kind")), rs.getBigDecimal("units"), rs.getBigDecimal("amount")), user);
    }
    public List<Map<String,Object>> imports(UUID user) {
        return db.queryForList("SELECT id,uploaded_at,source,period_start,period_end,transaction_count,added_count,duplicate_count FROM cas_import WHERE user_id=? ORDER BY uploaded_at DESC", user);
    }
    @Transactional
    public ImportResult save(UUID user, CasParser.Parsed parsed) {
        db.queryForObject("SELECT id FROM app_user WHERE id=? FOR UPDATE", UUID.class, user);
        db.queryForObject("SELECT id FROM app_lock WHERE id=1 FOR UPDATE", Integer.class);
        for (var f : parsed.funds()) {
            if (db.queryForObject("SELECT COUNT(*) FROM scheme WHERE id=?", Integer.class, f.id()) == 0)
                db.update("INSERT INTO scheme(id,name,plan,option_name) VALUES (?,?,?,?)", f.id(), f.name(), f.plan(), f.option());
        }
        var existing = transactions(user);
        var merged = new ArrayList<>(existing);
        Map<String,Integer> seen = new HashMap<>(); List<Transaction> additions = new ArrayList<>(); List<String> fingerprints = new ArrayList<>(); List<Integer> occurrences = new ArrayList<>();
        int sequence = existing.stream().mapToInt(Transaction::sequence).max().orElse(-1) + 1;
        for (var t : parsed.transactions()) {
            if (t.units().scale() > 10 || t.amount().scale() > 10 || t.units().precision() > 25 || t.amount().precision() > 25)
                throw new IllegalArgumentException("Transaction exceeds supported decimal precision");
            if (t.date().isAfter(LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")))) throw new IllegalArgumentException("Future transaction date");
            String fingerprint = fingerprint(t); int occurrence = seen.merge(fingerprint, 1, Integer::sum);
            int count = db.queryForObject("SELECT COUNT(*) FROM fund_transaction WHERE user_id=? AND fingerprint=? AND occurrence_no=?", Integer.class, user, fingerprint, occurrence);
            if (count == 0) {
                var ordered = new Transaction(t.folio(), t.scheme(), t.date(), sequence++, t.type(), t.units(), t.amount());
                additions.add(ordered); fingerprints.add(fingerprint); occurrences.add(occurrence); merged.add(ordered);
            }
        }
        // Complete history is needed for both cost and XIRR. A nonzero opening balance is
        // accepted only when earlier imported history accounts for it exactly.
        for (var b : parsed.balances()) {
            var section = parsed.transactions().stream().filter(t -> t.folio().equals(b.folio()) && t.scheme().equals(b.scheme())).toList();
            if (section.isEmpty()) continue;
            LocalDate first = section.stream().map(Transaction::date).min(LocalDate::compareTo).orElseThrow();
            BigDecimal prior = merged.stream().filter(t -> t.folio().equals(b.folio()) && t.scheme().equals(b.scheme()) && t.date().isBefore(first))
                    .map(Transaction::signedUnits).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (prior.compareTo(b.opening()) != 0) throw new IllegalArgumentException("Opening units do not match available history. Import a detailed CAS from inception first.");
            LocalDate last = section.stream().map(Transaction::date).max(LocalDate::compareTo).orElseThrow();
            BigDecimal mergedClosing = merged.stream().filter(t -> t.folio().equals(b.folio()) && t.scheme().equals(b.scheme()) && !t.date().isAfter(last))
                    .map(Transaction::signedUnits).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (mergedClosing.compareTo(b.closing()) != 0) throw new IllegalArgumentException("Overlapping statement conflicts with saved history. No transactions were imported.");
        }
        new FifoMatcher().match(merged);
        UUID importId = UUID.randomUUID(); int duplicateCount = parsed.transactions().size() - additions.size();
        LocalDate first = parsed.transactions().stream().map(Transaction::date).min(LocalDate::compareTo).orElseThrow();
        LocalDate last = parsed.transactions().stream().map(Transaction::date).max(LocalDate::compareTo).orElseThrow();
        db.update("INSERT INTO cas_import(id,user_id,source,period_start,period_end,transaction_count,added_count,duplicate_count) VALUES (?,?,?,?,?,?,?,?)",
                importId, user, parsed.source(), first, last, parsed.transactions().size(), additions.size(), duplicateCount);
        for (int i = 0; i < additions.size(); i++) {
            var t = additions.get(i);
            db.update("INSERT INTO fund_transaction(id,user_id,import_id,folio,scheme_id,trade_date,sequence_no,kind,units,amount,fingerprint,occurrence_no) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",
                    UUID.randomUUID(), user, importId, t.folio(), t.scheme(), t.date(), t.sequence(), t.type().name(), t.units(), t.amount(), fingerprints.get(i), occurrences.get(i));
        }
        return new ImportResult(importId, additions.size(), duplicateCount, merged.size());
    }
    private static String fingerprint(Transaction t) {
        // Length-prefixed identifiers avoid delimiter collisions. Occurrence preserves genuine identical SIPs.
        return SecurityConfig.hash(t.folio().length() + ":" + t.folio() + t.scheme().length() + ":" + t.scheme() + "|" + t.date() + "|" + t.type()
                + "|" + t.units().stripTrailingZeros().toPlainString() + "|" + t.amount().stripTrailingZeros().toPlainString());
    }
}
