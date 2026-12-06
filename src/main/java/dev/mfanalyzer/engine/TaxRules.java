package dev.mfanalyzer.engine;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Pure policy evaluation. Classification must be explicitly confirmed; scheme names are insufficient. */
public final class TaxRules {
    public enum Asset { UNKNOWN, EQUITY_STT, SPECIFIED_DEBT, OTHER_UNLISTED }
    public record Rule(LocalDate from, LocalDate through, int equityMonths, int otherMonths,
                       BigDecimal equityShortRate, BigDecimal equityLongRate, BigDecimal otherLongRate, boolean indexation) {}
    public record Assessment(String term, BigDecimal indicativeRate, String review) {}
    private final List<Rule> rules;
    public TaxRules(List<Rule> rules) { this.rules = List.copyOf(rules); }
    public Assessment assess(FifoMatcher.Disposal d, Asset asset) {
        var rule = rules.stream().filter(r -> !d.soldOn().isBefore(r.from()) && !d.soldOn().isAfter(r.through())).findFirst();
        if (rule.isEmpty() || asset == Asset.UNKNOWN) return new Assessment("NEEDS_REVIEW", null, "Confirm asset classification and applicable tax rules");
        var r = rule.get();
        if (asset == Asset.EQUITY_STT && !d.boughtOn().isAfter(LocalDate.of(2018,1,31)))
            return new Assessment("NEEDS_REVIEW", null, "Pre-February 2018 equity acquisition needs grandfathered cost basis");
        if (asset == Asset.SPECIFIED_DEBT && !d.boughtOn().isBefore(LocalDate.of(2023,4,1)))
            return new Assessment("SHORT_TERM", null, "Specified-fund qualification must be verified for the applicable year; slab rate applies");
        int months = asset == Asset.EQUITY_STT ? r.equityMonths() : r.otherMonths();
        boolean longTerm = d.soldOn().isAfter(d.boughtOn().plusMonths(months));
        BigDecimal rate = asset == Asset.EQUITY_STT ? longTerm ? r.equityLongRate() : r.equityShortRate() : longTerm ? r.otherLongRate() : null;
        return new Assessment(longTerm ? "LONG_TERM" : "SHORT_TERM", rate,
                asset != Asset.EQUITY_STT && longTerm && r.indexation() ? "Indexed cost required; displayed gain is unindexed" : "Indicative rate before exemptions, loss set-off, surcharge and cess");
    }
}
