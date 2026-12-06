package dev.mfanalyzer.engine;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/** Units and amount are positive magnitudes; type determines direction. */
public record Transaction(String folio, String scheme, LocalDate date, int sequence,
                          Type type, BigDecimal units, BigDecimal amount) {
    public enum Type { PURCHASE, REDEMPTION }
    public Transaction {
        Objects.requireNonNull(date); Objects.requireNonNull(type);
        Objects.requireNonNull(units); Objects.requireNonNull(amount);
        if (folio == null || folio.isBlank() || scheme == null || scheme.isBlank())
            throw new IllegalArgumentException("Folio and scheme are required");
        if (sequence < 0 || units.signum() <= 0 || amount.signum() <= 0)
            throw new IllegalArgumentException("Sequence must be nonnegative; units and amount must be positive");
    }
    public BigDecimal signedUnits() { return type == Type.PURCHASE ? units : units.negate(); }
}
