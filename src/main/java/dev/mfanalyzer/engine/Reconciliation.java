package dev.mfanalyzer.engine;

import java.math.BigDecimal;
import java.util.List;

public final class Reconciliation {
    public record Result(BigDecimal expectedClosing, BigDecimal statedClosing, BigDecimal difference) {
        public boolean matches() { return difference.signum() == 0; }
    }
    public Result check(String folio, String scheme, BigDecimal opening, BigDecimal closing, List<Transaction> transactions) {
        if (opening.signum() < 0 || closing.signum() < 0) throw new IllegalArgumentException("Negative statement balance");
        BigDecimal expected = transactions.stream().filter(t -> t.folio().equals(folio) && t.scheme().equals(scheme))
                .map(Transaction::signedUnits).reduce(opening, BigDecimal::add);
        return new Result(expected, closing, expected.subtract(closing));
    }
}
