package dev.mfanalyzer.engine;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

/** ACT/365 annualized return. Monetary inputs remain decimals; numerical root finding uses doubles. */
public final class Xirr {
    public record CashFlow(LocalDate date, BigDecimal amount) {
        public CashFlow { Objects.requireNonNull(date); Objects.requireNonNull(amount); }
    }
    public double calculate(List<CashFlow> input) {
        TreeMap<LocalDate, BigDecimal> merged = new TreeMap<>();
        input.forEach(f -> merged.merge(f.date(), f.amount(), BigDecimal::add));
        var flows = merged.entrySet().stream().filter(e -> e.getValue().signum() != 0)
                .map(e -> new CashFlow(e.getKey(), e.getValue())).toList();
        if (flows.size() < 2) throw new IllegalArgumentException("XIRR needs nonzero flows on distinct dates");
        int changes = 0;
        for (int i = 1; i < flows.size(); i++)
            if (flows.get(i).amount().signum() != flows.get(i - 1).amount().signum()) changes++;
        if (changes != 1) throw new IllegalArgumentException(
                "XIRR needs exactly one cash-flow sign change; multiple-root cases require review");
        double scale = flows.stream().map(CashFlow::amount).map(BigDecimal::abs).max(BigDecimal::compareTo).orElseThrow().doubleValue();
        if (!Double.isFinite(scale) || scale == 0) throw new IllegalArgumentException("Cash flows outside numerical range");
        double[] values = flows.stream().mapToDouble(f -> f.amount().doubleValue() / scale).toArray();
        LocalDate start = flows.getFirst().date();
        double[] years = flows.stream().mapToDouble(f -> ChronoUnit.DAYS.between(start, f.date()) / 365.0).toArray();
        // Solve log(1 + rate), keeping every iteration inside the valid rate domain.
        double low = -30, high = 30, left = npv(low, values, years), right = npv(high, values, years);
        if (Math.signum(left) == Math.signum(right)) throw new IllegalArgumentException("No XIRR in supported numerical range");
        double x = Math.log1p(0.1);
        for (int iteration = 0; iteration < 250; iteration++) {
            double value = npv(x, values, years);
            if (value == 0 || high - low < 1e-13) return Math.expm1(x);
            if (Math.signum(value) == Math.signum(left)) { low = x; left = value; }
            else high = x;
            double derivative = 0;
            for (int i = 0; i < values.length; i++) derivative -= years[i] * values[i] * Math.exp(-x * years[i]);
            double next = x - value / derivative;
            x = Double.isFinite(next) && next > low && next < high ? next : (low + high) / 2;
        }
        throw new IllegalArgumentException("XIRR did not converge");
    }
    private double npv(double logRate, double[] values, double[] years) {
        double result = 0;
        for (int i = 0; i < values.length; i++) result += values[i] * Math.exp(-logRate * years[i]);
        return result;
    }
}
