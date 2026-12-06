package dev.mfanalyzer.importer;

import dev.mfanalyzer.engine.Transaction;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Strict normalized TSV for local engine verification; this is not a CAS parser. */
public final class TransactionFile {
    public List<Transaction> parse(String text) {
        var lines = text.lines().toList();
        if (lines.isEmpty() || !lines.getFirst().equals("folio\tscheme\tdate\tsequence\ttype\tunits\tamount"))
            throw new IllegalArgumentException("Expected normalized transaction TSV header");
        var transactions = new ArrayList<Transaction>();
        for (int i = 1; i < lines.size(); i++) {
            if (lines.get(i).isBlank()) continue;
            String[] fields = lines.get(i).split("\t", -1);
            try {
                if (fields.length != 7) throw new IllegalArgumentException();
                transactions.add(new Transaction(fields[0], fields[1], LocalDate.parse(fields[2]), Integer.parseInt(fields[3]),
                        Transaction.Type.valueOf(fields[4]), new BigDecimal(fields[5]), new BigDecimal(fields[6])));
            } catch (RuntimeException e) {
                // Do not include the input row, which may contain financial identifiers.
                throw new IllegalArgumentException("Invalid or unsupported transaction at line " + (i + 1));
            }
        }
        if (transactions.isEmpty()) throw new IllegalArgumentException("No transactions found");
        return List.copyOf(transactions);
    }
}
