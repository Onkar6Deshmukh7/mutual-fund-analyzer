package dev.mfanalyzer.service;

import dev.mfanalyzer.engine.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.math.*;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class PortfolioService {
    private final JdbcTemplate db; private final LedgerStore ledger;
    private static final MathContext MC = MathContext.DECIMAL128;
    public PortfolioService(JdbcTemplate db, LedgerStore ledger) { this.db = db; this.ledger = ledger; }
    public record ReturnValue(Double rate, String reason) {}
    public record Holding(String scheme, String name, String plan, String option, BigDecimal units, BigDecimal cost,
                          BigDecimal value, BigDecimal nav, LocalDate navDate, boolean stale, ReturnValue xirr) {}
    public record Point(LocalDate date, BigDecimal value, BigDecimal netInvested) {}
    public record Snapshot(List<Holding> holdings, BigDecimal value, BigDecimal cost, BigDecimal realizedGain,
                           ReturnValue xirr, List<Point> history, List<Integer> years, List<String> warnings, boolean demo) {}
    public record Price(LocalDate date, BigDecimal nav) {}
    public Snapshot snapshot(UUID user) {
        var transactions = ledger.transactions(user); var fifo = new FifoMatcher().match(transactions);
        List<Holding> holdings = new ArrayList<>(); List<String> warnings = new ArrayList<>();
        Map<String,List<Transaction>> grouped = new LinkedHashMap<>(); transactions.forEach(t -> grouped.computeIfAbsent(t.scheme(), k -> new ArrayList<>()).add(t));
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        BigDecimal total = BigDecimal.ZERO, cost = BigDecimal.ZERO; boolean complete = true;
        Map<String,List<Price>> histories = new LinkedHashMap<>();
        for (var entry : grouped.entrySet()) {
            String id = entry.getKey(); var tx = entry.getValue(); var metadata = db.queryForMap("SELECT * FROM scheme WHERE id=?", id);
            BigDecimal units = tx.stream().map(Transaction::signedUnits).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal basis = fifo.lots().stream().filter(l -> l.account().scheme().equals(id)).map(FifoMatcher.Lot::cost).reduce(BigDecimal.ZERO, BigDecimal::add);
            var prices = prices(id); histories.put(id, prices);
            Price price = latest(prices, today); BigDecimal value = units.signum() == 0 ? BigDecimal.ZERO : price == null ? null : units.multiply(price.nav());
            boolean stale = units.signum() > 0 && (price == null || price.date().isBefore(today.minusDays(5)));
            LocalDate lastTrade = tx.stream().map(Transaction::date).max(LocalDate::compareTo).orElse(today);
            ReturnValue xirr = value == null || stale || (units.signum() > 0 && price.date().isBefore(lastTrade))
                    ? new ReturnValue(null, "Fresh NAV required") : returns(tx, value, units.signum() == 0 ? lastTrade : price.date());
            holdings.add(new Holding(id, (String)metadata.get("name"), (String)metadata.get("plan"), (String)metadata.get("option_name"), units, basis, value,
                    price == null ? null : price.nav(), price == null ? null : price.date(), stale, xirr));
            if (value == null) { complete = false; warnings.add("NAV unavailable for " + metadata.get("name")); }
            else total = total.add(value);
            if (stale) warnings.add("A holding has stale or missing NAV data. Values are not current.");
            cost = cost.add(basis);
        }
        // Use a common NAV date for portfolio return; do not mix terminal values from different dates.
        LocalDate commonDate = holdings.stream().filter(h -> h.units().signum() > 0 && h.navDate() != null).map(Holding::navDate).min(LocalDate::compareTo).orElse(today);
        BigDecimal terminal = BigDecimal.ZERO;
        boolean returnReady = complete && holdings.stream().noneMatch(Holding::stale) && transactions.stream().noneMatch(t -> t.date().isAfter(commonDate));
        for (var h : holdings) if (h.units().signum() > 0) {
            Price p = latest(histories.get(h.scheme()), commonDate);
            if (p == null || p.date().isBefore(commonDate.minusDays(5))) returnReady = false;
            else terminal = terminal.add(h.units().multiply(p.nav()));
        }
        ReturnValue overall = transactions.isEmpty() ? new ReturnValue(null, "Import a statement to calculate returns")
                : returnReady ? returns(transactions, terminal, commonDate) : new ReturnValue(null, "Awaiting aligned NAV history after the latest transaction");
        var years = fifo.disposals().stream().map(d -> GainsReport.financialYear(d.soldOn())).distinct().sorted(Comparator.reverseOrder()).toList();
        boolean demo = grouped.keySet().stream().anyMatch(s -> s.startsWith("INF000000"));
        return new Snapshot(List.copyOf(holdings), complete ? total : null, cost,
                fifo.disposals().stream().map(FifoMatcher.Disposal::gain).reduce(BigDecimal.ZERO, BigDecimal::add), overall,
                history(transactions, histories), years, warnings.stream().distinct().toList(), demo);
    }
    public List<Price> prices(String scheme) {
        return db.query("SELECT price_date,nav FROM nav_price WHERE scheme_id=? ORDER BY price_date", (rs, row) -> new Price(rs.getObject(1, LocalDate.class), rs.getBigDecimal(2)), scheme);
    }
    static Price latest(List<Price> prices, LocalDate date) {
        for (int i = prices.size() - 1; i >= 0; i--) if (!prices.get(i).date().isAfter(date)) return prices.get(i);
        return null;
    }
    private ReturnValue returns(List<Transaction> transactions, BigDecimal value, LocalDate date) {
        List<Xirr.CashFlow> flows = new ArrayList<>();
        transactions.forEach(t -> flows.add(new Xirr.CashFlow(t.date(), t.type() == Transaction.Type.PURCHASE ? t.amount().negate() : t.amount())));
        if (value.signum() > 0) flows.add(new Xirr.CashFlow(date, value));
        try { return new ReturnValue(new Xirr().calculate(flows), ""); }
        catch (IllegalArgumentException e) { return new ReturnValue(null, e.getMessage()); }
    }
    private List<Point> history(List<Transaction> transactions, Map<String,List<Price>> prices) {
        SortedSet<LocalDate> dates = new TreeSet<>(); prices.values().forEach(list -> list.forEach(p -> dates.add(p.date())));
        List<Point> points = new ArrayList<>();
        for (LocalDate date : dates) {
            var eligible = transactions.stream().filter(t -> !t.date().isAfter(date)).toList();
            if (eligible.isEmpty()) continue;
            Map<String,BigDecimal> units = new HashMap<>(); eligible.forEach(t -> units.merge(t.scheme(), t.signedUnits(), BigDecimal::add));
            BigDecimal value = BigDecimal.ZERO; boolean complete = true;
            for (var entry : units.entrySet()) {
                if (entry.getValue().signum() == 0) continue;
                var p = latest(prices.get(entry.getKey()), date);
                if (p == null || p.date().isBefore(date.minusDays(5))) { complete = false; break; }
                value = value.add(entry.getValue().multiply(p.nav()));
            }
            if (complete) points.add(new Point(date, value, eligible.stream().map(t -> t.type() == Transaction.Type.PURCHASE ? t.amount() : t.amount().negate()).reduce(BigDecimal.ZERO, BigDecimal::add)));
        }
        return points;
    }
    public Map<String,Object> comparison(UUID user, String id, BigDecimal assumedGap, int years) {
        if (assumedGap.signum() < 0 || assumedGap.compareTo(new BigDecimal("0.05")) > 0 || years < 1 || years > 40)
            throw new IllegalArgumentException("Gap must be 0–5% and horizon 1–40 years");
        var holding = snapshot(user).holdings().stream().filter(h -> h.scheme().equals(id)).findFirst().orElseThrow(() -> new IllegalArgumentException("Holding not found"));
        if (!holding.plan().equals("REGULAR") || !holding.option().equals("GROWTH")) throw new IllegalArgumentException("Comparison currently supports regular growth holdings");
        var scheme = db.queryForMap("SELECT * FROM scheme WHERE id=?", id);
        String normalized = normalize((String)scheme.get("name"));
        var candidates = db.queryForList("SELECT id,name FROM scheme WHERE plan='DIRECT' AND option_name='GROWTH'").stream()
                .filter(m -> normalize((String)m.get("name")).equals(normalized)).toList();
        double gap = assumedGap.doubleValue(); String method = "ASSUMED", twin = "", explanation = "Editable annual cost-gap assumption; not measured commission.";
        long days = 0;
        if (candidates.size() == 1) {
            twin = (String)candidates.getFirst().get("id");
            var regular = prices(id); var direct = prices(twin); Map<LocalDate,BigDecimal> directMap = new HashMap<>(); direct.forEach(p -> directMap.put(p.date(), p.nav()));
            var common = regular.stream().filter(p -> directMap.containsKey(p.date())).toList();
            if (common.size() >= 2) {
                Price first = common.getFirst(), last = common.getLast(); days = ChronoUnit.DAYS.between(first.date(), last.date());
                if (days >= 180 && !last.date().isBefore(LocalDate.now(ZoneId.of("Asia/Kolkata")).minusDays(5))) {
                    double relative = directMap.get(last.date()).divide(directMap.get(first.date()), MC).divide(last.nav().divide(first.nav(), MC), MC).doubleValue();
                    gap = Math.pow(relative, 365.0 / days) - 1;
                    method = "MEASURED"; explanation = "Annualized relative NAV growth over common dates; not a commission invoice or future-return forecast.";
                }
            }
        } else if (candidates.size() > 1) explanation = "Multiple possible direct twins; using your assumption instead of guessing.";
        double value = holding.value() == null ? 0 : holding.value().doubleValue();
        double difference = value * (Math.pow(1 + gap, years) - 1);
        return Map.of("method", method, "annualGap", gap, "years", years, "projectedDifference", difference,
                "twin", twin, "historyDays", days, "explanation", explanation, "valueAvailable", holding.value() != null);
    }
    private static String normalize(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("\\b(direct|regular|plan|growth|option)\\b", "").replaceAll("[^a-z0-9]", "");
    }
}
