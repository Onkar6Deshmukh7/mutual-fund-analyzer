package dev.mfanalyzer.service;

import dev.mfanalyzer.importer.NavParser;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
public class NavStore {
    private final JdbcTemplate db;
    public NavStore(JdbcTemplate db) { this.db = db; }
    @Transactional public int save(List<NavParser.Price> prices) {
        db.queryForObject("SELECT id FROM app_lock WHERE id=1 FOR UPDATE", Integer.class);
        int count = 0;
        for (var p : prices) {
            var ids = new LinkedHashSet<String>();
            if (p.isin().matches("INF[A-Z0-9]{9}")) ids.add(p.isin());
            if (p.reinvestmentIsin().matches("INF[A-Z0-9]{9}")) ids.add(p.reinvestmentIsin());
            if (ids.isEmpty()) ids.add("AMFI:" + p.code());
            for (String id : ids) {
                String category = p.category().toLowerCase(Locale.ROOT);
                // Category labels are not sufficient to prove tax qualification; keep tax asset class UNKNOWN.
                if (db.queryForObject("SELECT COUNT(*) FROM scheme WHERE id=?", Integer.class, id) == 0)
                    db.update("INSERT INTO scheme(id,name) VALUES (?,?)", id, p.name());
                db.update("UPDATE scheme SET name=?,amfi_code=?,plan=?,option_name=?,category=? WHERE id=?",
                        p.name(), p.code(), p.plan(), p.option(), p.category(), id);
                if (db.update("UPDATE nav_price SET nav=? WHERE scheme_id=? AND price_date=?", p.nav(), id, p.date()) == 0)
                    db.update("INSERT INTO nav_price(scheme_id,price_date,nav) VALUES (?,?,?)", id, p.date(), p.nav());
                count++;
            }
        }
        return count;
    }
}
