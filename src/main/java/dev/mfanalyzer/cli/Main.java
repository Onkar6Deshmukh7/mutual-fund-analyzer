package dev.mfanalyzer.cli;

import dev.mfanalyzer.engine.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.nio.file.Files;
import java.nio.file.Path;
import dev.mfanalyzer.importer.TransactionFile;

public final class Main {
    public static void main(String[] args) throws java.io.IOException {
        if (args.length != 0) {
            if (args.length != 2) throw new IllegalArgumentException("Usage: <transactions.tsv> <financial-year-start>");
            var transactions = new TransactionFile().parse(Files.readString(Path.of(args[0])));
            var result = new FifoMatcher().match(transactions);
            System.out.print(new GainsReport().csv(result.disposals(), Integer.parseInt(args[1])));
            return;
        }
        var transactions = List.of(
                transaction("2023-04-01", 0, Transaction.Type.PURCHASE, "100", "1000"),
                transaction("2023-05-01", 1, Transaction.Type.PURCHASE, "50", "600"),
                transaction("2024-04-01", 2, Transaction.Type.REDEMPTION, "120", "1800"));
        var balance = new Reconciliation().check("DEMO", "DEMO-GROWTH", BigDecimal.ZERO, new BigDecimal("30"), transactions);
        if (!balance.matches()) throw new IllegalStateException("Statement reconciliation failed");
        var result = new FifoMatcher().match(transactions);
        System.out.println("Synthetic sample only. Not tax advice.");
        System.out.println("Reconciled closing units: " + balance.expectedClosing());
        System.out.println("Remaining acquisition cost: " + result.lots().getFirst().cost());
        var xirr = new Xirr().calculate(List.of(
                new Xirr.CashFlow(LocalDate.of(2023, 1, 1), new BigDecimal("-100")),
                new Xirr.CashFlow(LocalDate.of(2024, 1, 1), new BigDecimal("110"))));
        System.out.printf(java.util.Locale.ROOT, "Independent 365-day XIRR example: %.6f%%%n", xirr * 100);
        System.out.print(new GainsReport().csv(result.disposals(), 2024));
    }
    private static Transaction transaction(String date, int sequence, Transaction.Type type, String units, String amount) {
        return new Transaction("DEMO", "DEMO-GROWTH", LocalDate.parse(date), sequence, type, new BigDecimal(units), new BigDecimal(amount));
    }
}
