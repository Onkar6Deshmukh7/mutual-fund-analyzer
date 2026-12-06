package dev.mfanalyzer.engine;

import dev.mfanalyzer.importer.TransactionFile;
import org.junit.jupiter.api.Test;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class TransactionFileTest {
    @Test void sampleFileProducesExpectedGains() throws Exception {
        var transactions = new TransactionFile().parse(Files.readString(Path.of("examples/transactions.tsv")));
        var result = new FifoMatcher().match(transactions);
        assertEquals(2, result.disposals().size());
        assertEquals(560, result.disposals().stream().map(FifoMatcher.Disposal::gain).reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add).intValueExact());
    }
    @Test void unsupportedTypesFailWithoutLeakingInput() {
        String header = "folio\tscheme\tdate\tsequence\ttype\tunits\tamount\n";
        var e = assertThrows(IllegalArgumentException.class, () -> new TransactionFile().parse(
                header + "PRIVATE-FOLIO\tFUND\t2024-01-01\t0\tSWITCH\t1\t10"));
        assertEquals("Invalid or unsupported transaction at line 2", e.getMessage());
    }
}
