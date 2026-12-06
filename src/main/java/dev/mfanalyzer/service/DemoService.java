package dev.mfanalyzer.service;

import dev.mfanalyzer.engine.Transaction;
import dev.mfanalyzer.importer.CasParser;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.*;
import java.time.*;
import java.util.*;

@Service
public class DemoService {
    private final JdbcTemplate db; private final LedgerStore ledger;
    public DemoService(JdbcTemplate db, LedgerStore ledger) { this.db = db; this.ledger = ledger; }
    @Transactional public LedgerStore.ImportResult reimport(UUID user) {
        db.queryForObject("SELECT id FROM app_user WHERE id=? FOR UPDATE", UUID.class, user);
        var transactions = ledger.transactions(user);
        if (transactions.isEmpty()) return load(user);
        if (transactions.stream().anyMatch(t -> !t.scheme().startsWith("INF000000")))
            throw new IllegalArgumentException("Sample re-import is available only for a sample portfolio");
        return ledger.save(user, new CasParser.Parsed("DEMO", List.of(), transactions, List.of()));
    }
    @Transactional public LedgerStore.ImportResult load(UUID user) {
        db.queryForObject("SELECT id FROM app_user WHERE id=? FOR UPDATE", UUID.class, user);
        if (!ledger.transactions(user).isEmpty()) throw new IllegalArgumentException("Sample data can only be loaded into an empty account");
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        List<CasParser.Fund> funds = List.of(new CasParser.Fund("INF000000001", "Sample Nifty 50 Index Fund — Regular Growth", "REGULAR", "GROWTH"),
                new CasParser.Fund("INF000000002", "Sample Flexi Cap Fund — Direct Growth", "DIRECT", "GROWTH"),
                new CasParser.Fund("INF000000003", "Sample Short Duration Fund — Direct Growth", "DIRECT", "GROWTH"));
        List<Transaction> transactions = new ArrayList<>(); int sequence = 0;
        for (int fund = 0; fund < funds.size(); fund++) {
            for (int month = 24; month >= 6; month -= 3) {
                BigDecimal units = new BigDecimal(fund == 0 ? "100" : fund == 1 ? "80" : "60");
                BigDecimal nav = BigDecimal.valueOf(100 + (24 - month) * (fund == 2 ? 0.45 : 1.2));
                transactions.add(new Transaction("SAMPLE-" + fund, funds.get(fund).id(), today.minusMonths(month), sequence++, Transaction.Type.PURCHASE, units, units.multiply(nav)));
            }
        }
        transactions.add(new Transaction("SAMPLE-0", funds.getFirst().id(), today.minusMonths(2), sequence, Transaction.Type.REDEMPTION, new BigDecimal("150"), new BigDecimal("21000")));
        var result = ledger.save(user, new CasParser.Parsed("DEMO", funds, transactions, List.of()));
        if (db.queryForObject("SELECT COUNT(*) FROM scheme WHERE id='INF000000004'", Integer.class) == 0)
            db.update("INSERT INTO scheme(id,name,plan,option_name) VALUES ('INF000000004','Sample Nifty 50 Index Fund — Direct Growth','DIRECT','GROWTH')");
        for (int fund = 0; fund < 4; fund++) {
            String id = fund < 3 ? funds.get(fund).id() : "INF000000004";
            for (int month = 24; month >= 0; month--) {
                LocalDate date = today.minusMonths(month);
                BigDecimal nav = BigDecimal.valueOf(100 + (24 - month) * (fund == 2 ? 0.45 : fund == 3 ? 1.35 : 1.2)).setScale(4, RoundingMode.HALF_UP);
                if (db.update("UPDATE nav_price SET nav=? WHERE scheme_id=? AND price_date=?", nav, id, date) == 0)
                    db.update("INSERT INTO nav_price(scheme_id,price_date,nav) VALUES (?,?,?)", id, date, nav);
            }
        }
        return result;
    }
}
