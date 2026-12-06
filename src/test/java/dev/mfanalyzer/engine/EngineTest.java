package dev.mfanalyzer.engine;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class EngineTest {
    private static BigDecimal n(String value) { return new BigDecimal(value); }
    private static Transaction tx(String folio, String date, int sequence, Transaction.Type type, String units, String amount) {
        return new Transaction(folio, "SCHEME", LocalDate.parse(date), sequence, type, n(units), n(amount));
    }
    private static Xirr.CashFlow flow(String date, String amount) { return new Xirr.CashFlow(LocalDate.parse(date), n(amount)); }
    private static void decimal(String expected, BigDecimal actual) { assertEquals(0, n(expected).compareTo(actual)); }

    @Test void partialSaleConsumesOldestLotsAndPreservesCosts() {
        var result = new FifoMatcher().match(List.of(
                tx("A", "2023-01-01", 0, Transaction.Type.PURCHASE, "100", "1000"),
                tx("A", "2023-02-01", 1, Transaction.Type.PURCHASE, "50", "600"),
                tx("A", "2024-04-01", 2, Transaction.Type.REDEMPTION, "120", "1800")));
        assertEquals(2, result.disposals().size());
        decimal("500", result.disposals().get(0).gain());
        decimal("60", result.disposals().get(1).gain());
        decimal("30", result.lots().getFirst().units());
        decimal("360", result.lots().getFirst().cost());
        decimal("1800", result.disposals().stream().map(FifoMatcher.Disposal::proceeds).reduce(BigDecimal.ZERO, BigDecimal::add));
    }
    @Test void fractionalAllocationsPreserveEveryRupeeOnFullExit() {
        var result = new FifoMatcher().match(List.of(
                tx("A", "2023-01-01", 0, Transaction.Type.PURCHASE, "3", "100"),
                tx("A", "2023-02-01", 1, Transaction.Type.REDEMPTION, "1", "40"),
                tx("A", "2023-03-01", 2, Transaction.Type.REDEMPTION, "2", "80")));
        assertTrue(result.lots().isEmpty());
        decimal("100", result.disposals().stream().map(FifoMatcher.Disposal::cost).reduce(BigDecimal.ZERO, BigDecimal::add));
        decimal("20", result.disposals().stream().map(FifoMatcher.Disposal::gain).reduce(BigDecimal.ZERO, BigDecimal::add));
    }
    @Test void holdingsCannotBeBorrowedFromAnotherFolio() {
        assertThrows(IllegalArgumentException.class, () -> new FifoMatcher().match(List.of(
                tx("A", "2023-01-01", 0, Transaction.Type.PURCHASE, "100", "1000"),
                tx("B", "2023-02-01", 1, Transaction.Type.REDEMPTION, "1", "10"))));
    }
    @Test void duplicateOrderingIsRejected() {
        var t = tx("A", "2023-01-01", 0, Transaction.Type.PURCHASE, "1", "10");
        assertThrows(IllegalArgumentException.class, () -> new FifoMatcher().match(List.of(t, t)));
    }
    @Test void sameDaySalesRespectExplicitStatementSequence() {
        assertThrows(IllegalArgumentException.class, () -> new FifoMatcher().match(List.of(
                tx("A", "2023-01-01", 1, Transaction.Type.PURCHASE, "1", "10"),
                tx("A", "2023-01-01", 0, Transaction.Type.REDEMPTION, "1", "10"))));
    }
    @Test void xirrMatchesAnnualGrowthAndLoss() {
        assertEquals(0.1, new Xirr().calculate(List.of(flow("2023-01-01", "-100"), flow("2024-01-01", "110"))), 1e-10);
        assertEquals(-0.2, new Xirr().calculate(List.of(flow("2023-01-01", "-100"), flow("2024-01-01", "80"))), 1e-10);
    }
    @Test void xirrMatchesPublishedSpreadsheetExample() {
        var flows = List.of(flow("2008-01-01", "-10000"), flow("2008-03-01", "2750"),
                flow("2008-10-30", "4250"), flow("2009-02-15", "3250"), flow("2009-04-01", "2750"));
        assertEquals(0.373362535, new Xirr().calculate(flows), 1e-8);
    }
    @Test void xirrRejectsUndefinedAndAmbiguousCases() {
        assertThrows(IllegalArgumentException.class, () -> new Xirr().calculate(List.of(flow("2023-01-01", "100"), flow("2024-01-01", "110"))));
        assertThrows(IllegalArgumentException.class, () -> new Xirr().calculate(List.of(flow("2023-01-01", "-100"), flow("2023-01-01", "110"))));
        assertThrows(IllegalArgumentException.class, () -> new Xirr().calculate(List.of(flow("2023-01-01", "-100"), flow("2024-01-01", "230"), flow("2025-01-01", "-132"))));
    }
    @Test void xirrCombinesSameDayCashFlowsAndHandlesShortHistory() {
        assertEquals(0, new Xirr().calculate(List.of(flow("2023-01-01", "-50"), flow("2023-01-01", "-50"), flow("2023-01-02", "100"))), 1e-10);
    }
    @Test void reconciliationIncludesOpeningBalanceAndFiltersAccounts() {
        var txs = List.of(tx("A", "2023-01-01", 0, Transaction.Type.PURCHASE, "1.125", "10"),
                tx("B", "2023-01-01", 1, Transaction.Type.PURCHASE, "99", "100"));
        assertTrue(new Reconciliation().check("A", "SCHEME", n("2"), n("3.125"), txs).matches());
        assertFalse(new Reconciliation().check("A", "SCHEME", n("2"), n("3.126"), txs).matches());
    }
    @Test void financialYearsChangeOnAprilFirst() {
        assertEquals(2023, GainsReport.financialYear(LocalDate.parse("2024-03-31")));
        assertEquals(2024, GainsReport.financialYear(LocalDate.parse("2024-04-01")));
    }
    @Test void reportFiltersYearAndEscapesSpreadsheetFormulas() {
        var d = new FifoMatcher.Disposal(new FifoMatcher.Account("=1+1", "A,\"B"), LocalDate.parse("2023-01-01"),
                LocalDate.parse("2024-04-01"), n("1"), n("20"), n("10"));
        String csv = new GainsReport().csv(List.of(d), 2024);
        assertTrue(csv.contains("\"'=1+1\",\"A,\"\"B\""));
        assertTrue(csv.contains("Not tax advice"));
        assertEquals(1, new GainsReport().csv(List.of(d), 2023).lines().count());
    }
}
