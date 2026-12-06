package dev.mfanalyzer.engine;

import dev.mfanalyzer.importer.*;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class ImportPolicyTest {
    private String statement(String row) {return "CAMS Detailed Statement\nFolio No: TEST\nSynthetic Direct Growth ISIN: INF999999999\nOpening Unit Balance: 0\n"+row+"\nClosing Unit Balance: 10";}
    @Test void reconcilesAndRejectsUnknownRows() {
        assertEquals(1,new CasParser().parse(statement("01-Jan-2024 SIP Purchase 100 10 10 10")).transactions().size());
        assertThrows(IllegalArgumentException.class,()->new CasParser().parse(statement("01-Jan-2024 Unknown 100 10 10 10")));
        assertThrows(IllegalArgumentException.class,()->new CasParser().parse(statement("01-Jan-2024 Purchase 100 9 10 10")));
        assertThrows(IllegalArgumentException.class,()->new CasParser().parse(statement("01-Jan-2024 Switch In 100 10 10 10")));
    }
    @Test void parsesWrappedDescriptionAndRejectsUnsupportedProvider() {
        assertEquals(1,new CasParser().parse(statement("01-Jan-2024 Systematic\nInvestment Purchase 100 10 10 10")).transactions().size());
        assertThrows(IllegalArgumentException.class,()->new CasParser().parse(statement("01-Jan-2024 Purchase 100 10 10 10").replace("CAMS","MFCentral")));
    }
    @Test void parsesOldAndNewAmfiLayouts() {
        var parser=new NavParser();
        assertEquals("DIRECT", parser.parse("123;INF999999999;-;Test Direct Growth;12.345;04-Dec-2026").getFirst().plan());
        var p=parser.parse("123;INF999999999;-;Test;Regular Plan;Growth Option;12.345;04-Dec-2026").getFirst();
        assertEquals("GROWTH",p.option()); assertEquals("REGULAR",p.plan());assertEquals(LocalDate.of(2026,12,4),p.date());
        assertThrows(IllegalArgumentException.class,()->parser.parse("<html>upstream failed</html>"));
    }
    @Test void taxBoundaryAndGrandfathering() {
        var rule=new TaxRules.Rule(LocalDate.of(2024,7,23),LocalDate.of(2027,3,31),12,24,new BigDecimal(".20"),new BigDecimal(".125"),new BigDecimal(".125"),false);
        var rules=new TaxRules(List.of(rule));
        assertEquals("SHORT_TERM",rules.assess(disposal("2023-08-01","2024-08-01"),TaxRules.Asset.EQUITY_STT).term());
        assertEquals("LONG_TERM",rules.assess(disposal("2023-08-01","2024-08-02"),TaxRules.Asset.EQUITY_STT).term());
        assertEquals("NEEDS_REVIEW",rules.assess(disposal("2017-01-01","2024-08-02"),TaxRules.Asset.EQUITY_STT).term());
        assertEquals("SHORT_TERM",rules.assess(disposal("2023-04-01","2026-08-02"),TaxRules.Asset.SPECIFIED_DEBT).term());
    }
    private FifoMatcher.Disposal disposal(String bought,String sold){return new FifoMatcher.Disposal(new FifoMatcher.Account("A","B"),LocalDate.parse(bought),LocalDate.parse(sold),BigDecimal.ONE,BigDecimal.TEN,BigDecimal.ONE);}
}
