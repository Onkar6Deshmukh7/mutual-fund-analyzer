package dev.mfanalyzer.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.mfanalyzer.engine.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

@Service
public class ReportService {
    private final JdbcTemplate db; private final LedgerStore ledger; private final TaxRules rules; private final String notice; private final String source;
    public record TaxConfig(LocalDate reviewedOn, String source, String notice, List<TaxRules.Rule> rules) {}
    public record Row(String folio, String scheme, String name, LocalDate boughtOn, LocalDate soldOn, BigDecimal units,
                      BigDecimal proceeds, BigDecimal cost, BigDecimal gain, TaxRules.Asset asset, TaxRules.Assessment tax) {}
    public record Report(int year, BigDecimal gain, List<Row> rows, String notice, String source) {}
    public ReportService(JdbcTemplate db, LedgerStore ledger, ObjectMapper mapper) throws IOException {
        this.db = db; this.ledger = ledger;
        try (var stream = new ClassPathResource("tax-rules.json").getInputStream()) {
            var config = mapper.readValue(stream, TaxConfig.class); rules = new TaxRules(config.rules()); notice = config.notice(); source = config.source();
        }
    }
    public Report report(UUID user, int year) {
        if (year < 1990 || year > LocalDate.now().getYear()) throw new IllegalArgumentException("Invalid financial year");
        var rows = new FifoMatcher().match(ledger.transactions(user)).disposals().stream().filter(d -> GainsReport.financialYear(d.soldOn()) == year).map(d -> {
            var profiles = db.queryForList("SELECT asset_class FROM tax_profile WHERE user_id=? AND scheme_id=?", String.class, user, d.account().scheme());
            var asset = profiles.isEmpty() ? TaxRules.Asset.UNKNOWN : TaxRules.Asset.valueOf(profiles.getFirst());
            return new Row(d.account().folio(), d.account().scheme(), db.queryForObject("SELECT name FROM scheme WHERE id=?", String.class, d.account().scheme()),
                    d.boughtOn(), d.soldOn(), d.units(), d.proceeds(), d.cost(), d.gain(), asset, rules.assess(d, asset));
        }).toList();
        return new Report(year, rows.stream().map(Row::gain).reduce(BigDecimal.ZERO, BigDecimal::add), rows, notice, source);
    }
    @Transactional public void classify(UUID user, String scheme, TaxRules.Asset asset) {
        db.queryForObject("SELECT id FROM app_user WHERE id=? FOR UPDATE", UUID.class, user);
        if (db.queryForObject("SELECT COUNT(*) FROM fund_transaction WHERE user_id=? AND scheme_id=?", Integer.class, user, scheme) == 0)
            throw new IllegalArgumentException("Holding not found");
        if (db.update("UPDATE tax_profile SET asset_class=? WHERE user_id=? AND scheme_id=?", asset.name(), user, scheme) == 0)
            db.update("INSERT INTO tax_profile(user_id,scheme_id,asset_class) VALUES (?,?,?)", user, scheme, asset.name());
    }
    public String csv(Report report) {
        StringBuilder csv = new StringBuilder("folio,scheme,bought_on,sold_on,units,proceeds,cost,unadjusted_gain,term,indicative_rate,review,notice\r\n");
        for (var r : report.rows()) csv.append(cell(r.folio())).append(',').append(cell(r.name())).append(',').append(r.boughtOn()).append(',').append(r.soldOn()).append(',')
                .append(r.units().toPlainString()).append(',').append(r.proceeds().toPlainString()).append(',').append(r.cost().toPlainString()).append(',').append(r.gain().toPlainString())
                .append(',').append(r.tax().term()).append(',').append(r.tax().indicativeRate() == null ? "" : r.tax().indicativeRate().toPlainString()).append(',')
                .append(cell(r.tax().review())).append(',').append(cell(report.notice())).append("\r\n");
        return csv.toString();
    }
    private static String cell(String value) {
        if (value.stripLeading().matches("^[=+@-].*")) value = "'" + value;
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
