package dev.mfanalyzer.engine;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.util.*;

public final class FifoMatcher {
    private static final MathContext MC = MathContext.DECIMAL128;
    public record Account(String folio, String scheme) {}
    public record Lot(Account account, LocalDate boughtOn, BigDecimal units, BigDecimal cost) {}
    public record Disposal(Account account, LocalDate boughtOn, LocalDate soldOn,
                           BigDecimal units, BigDecimal proceeds, BigDecimal cost) {
        public BigDecimal gain() { return proceeds.subtract(cost); }
    }
    public record Result(List<Lot> lots, List<Disposal> disposals) {
        public Result { lots = List.copyOf(lots); disposals = List.copyOf(disposals); }
    }

    /** Requires complete acquisition history. Never invents costs for opening holdings. */
    public Result match(List<Transaction> transactions) {
        var sorted = transactions.stream().sorted(Comparator.comparing(Transaction::date)
                .thenComparingInt(Transaction::sequence)).toList();
        Map<Account, Deque<Lot>> accounts = new LinkedHashMap<>();
        Set<List<Object>> ordering = new HashSet<>();
        List<Disposal> disposals = new ArrayList<>();
        for (var t : sorted) {
            var account = new Account(t.folio(), t.scheme());
            if (!ordering.add(List.of(account, t.date(), t.sequence())))
                throw new IllegalArgumentException("Ambiguous same-day transaction ordering");
            var lots = accounts.computeIfAbsent(account, ignored -> new ArrayDeque<>());
            if (t.type() == Transaction.Type.PURCHASE) {
                lots.addLast(new Lot(account, t.date(), t.units(), t.amount()));
                continue;
            }
            BigDecimal available = lots.stream().map(Lot::units).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (available.compareTo(t.units()) < 0)
                throw new IllegalArgumentException("Insufficient acquisition history for redemption");
            BigDecimal remaining = t.units(), proceedsLeft = t.amount();
            while (remaining.signum() > 0) {
                Lot lot = lots.removeFirst();
                BigDecimal consumed = remaining.min(lot.units());
                BigDecimal cost = consumed.compareTo(lot.units()) == 0 ? lot.cost()
                        : lot.cost().multiply(consumed).divide(lot.units(), MC);
                BigDecimal proceeds = consumed.compareTo(remaining) == 0 ? proceedsLeft
                        : t.amount().multiply(consumed).divide(t.units(), MC);
                disposals.add(new Disposal(account, lot.boughtOn(), t.date(), consumed, proceeds, cost));
                if (consumed.compareTo(lot.units()) < 0)
                    lots.addFirst(new Lot(account, lot.boughtOn(), lot.units().subtract(consumed), lot.cost().subtract(cost)));
                remaining = remaining.subtract(consumed);
                proceedsLeft = proceedsLeft.subtract(proceeds);
            }
        }
        return new Result(accounts.values().stream().flatMap(Collection::stream).toList(), disposals);
    }
}
