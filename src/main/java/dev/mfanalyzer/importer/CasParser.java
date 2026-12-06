package dev.mfanalyzer.importer;

import dev.mfanalyzer.engine.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.*;
import java.util.*;
import java.util.regex.*;

/** Conservative text adapter. Unknown financial rows reject the import atomically. */
public final class CasParser {
    private static final String NUMBER = "\\(?-?[\\d,]+(?:\\.\\d+)?\\)?";
    private static final Pattern FOLIO = Pattern.compile("(?i)Folio\\s*(?:No\\.?|Number)?\\s*:?\\s*([\\w/-]+)");
    private static final Pattern ISIN = Pattern.compile("(?i)ISIN\\s*:?\\s*(INF[A-Z0-9]{9})");
    private static final Pattern OPEN = Pattern.compile("(?i)Opening\\s+(?:Unit\\s+)?Balance\\s*(?::|as on [\\w-]+\\s*:)?\\s*(" + NUMBER + ")");
    private static final Pattern CLOSE = Pattern.compile("(?i)Closing\\s+(?:Unit\\s+)?Balance\\s*(?::|as on [\\w-]+\\s*:)?\\s*(" + NUMBER + ")");
    private static final Pattern ROW = Pattern.compile("^(\\d{2}-[A-Za-z]{3}-\\d{4})\\s+(.+?)\\s+(" + NUMBER + ")\\s+(" + NUMBER + ")\\s+(" + NUMBER + ")\\s+(" + NUMBER + ")\\s*$");
    private static final Pattern DATED = Pattern.compile("^\\d{2}-[A-Za-z]{3}-\\d{4}\\b.*");
    private static final DateTimeFormatter DATE = new DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("dd-MMM-uuuu").toFormatter(Locale.ENGLISH).withResolverStyle(ResolverStyle.STRICT);
    public record Fund(String id, String name, String plan, String option) {}
    public record Balance(String folio, String scheme, BigDecimal opening, BigDecimal closing) {}
    public record Parsed(String source, List<Fund> funds, List<Transaction> transactions, List<Balance> balances) {
        public Parsed { funds = List.copyOf(funds); transactions = List.copyOf(transactions); balances = List.copyOf(balances); }
    }
    public Parsed parse(String text) {
        String upper = text.toUpperCase(Locale.ROOT);
        if (upper.contains("MFCENTRAL") || (!upper.contains("CAMS") && !upper.contains("KFINTECH") && !upper.contains("KARVY")))
            throw new IllegalArgumentException("Unsupported statement. Use an original CAMS or KFintech detailed CAS.");
        List<Transaction> transactions = new ArrayList<>(); List<Fund> funds = new ArrayList<>(); List<Balance> balances = new ArrayList<>();
        String folio = null, scheme = null, previous = "";
        BigDecimal opening = null; List<Transaction> section = new ArrayList<>();
        int sequence = 0; String[] lines = text.replace('\u00a0', ' ').split("\\R");
        for (int index = 0; index < lines.length; index++) {
            String line = lines[index].strip();
            var fm = FOLIO.matcher(line);
            if (fm.find()) {
                if (opening != null) throw new IllegalArgumentException("A scheme has no closing unit balance; use a detailed statement");
                folio = fm.group(1); scheme = null;
            }
            var sm = ISIN.matcher(line);
            if (sm.find()) {
                if (opening != null) throw new IllegalArgumentException("A scheme has no closing unit balance");
                if (folio == null) throw new IllegalArgumentException("Scheme appears before its folio; unsupported PDF layout");
                scheme = sm.group(1).toUpperCase(Locale.ROOT);
                String name = line.substring(0, sm.start()).replaceAll("[()\\s-]+$", "").strip();
                if (name.length() < 5) name = previous;
                if (name.isBlank() || name.length() > 500 || name.matches("(?i).*(PAN|Email|Address|Investor).*")) name = scheme;
                String normalized = name.toUpperCase(Locale.ROOT);
                funds.add(new Fund(scheme, name, normalized.contains("DIRECT") ? "DIRECT" : normalized.contains("REGULAR") ? "REGULAR" : "UNKNOWN",
                        normalized.contains("GROWTH") ? "GROWTH" : normalized.contains("IDCW") || normalized.contains("DIVIDEND") ? "IDCW" : "UNKNOWN"));
                section = new ArrayList<>();
            }
            var om = OPEN.matcher(line);
            if (om.find()) {
                if (scheme == null) throw new IllegalArgumentException("Opening balance has no recognized ISIN");
                opening = number(om.group(1));
            }
            if (DATED.matcher(line).matches()) {
                if (scheme == null || opening == null) throw new IllegalArgumentException("Transaction outside a recognized scheme at line " + (index + 1));
                // Join wrapped descriptions only until the next recognizable statement boundary.
                String combined = line;
                for (int wrap = 0; wrap < 3 && !ROW.matcher(combined).matches() && index + 1 < lines.length; wrap++) {
                    String next = lines[index + 1].strip();
                    if (DATED.matcher(next).matches() || CLOSE.matcher(next).find() || ISIN.matcher(next).find() || FOLIO.matcher(next).find()) break;
                    combined += " " + next; index++;
                }
                var row = ROW.matcher(combined);
                if (!row.matches()) throw new IllegalArgumentException("Needs review: unsupported transaction columns near line " + (index + 1));
                String description = row.group(2).toLowerCase(Locale.ROOT);
                Transaction.Type type;
                if (description.contains("switch") || description.contains("merger") || description.contains("reversal") || description.contains("bonus")
                        || description.contains("dividend") || description.contains("idcw") || description.contains("stamp") || description.contains("stt"))
                    throw new IllegalArgumentException("Needs review: switch, dividend, bonus, reversal or tax row near line " + (index + 1));
                if (description.contains("redemption") || description.contains("withdrawal") || description.contains("systematic withdrawal")) type = Transaction.Type.REDEMPTION;
                else if (description.contains("purchase") || description.contains("sip") || description.contains("systematic investment")) type = Transaction.Type.PURCHASE;
                else throw new IllegalArgumentException("Needs review: unknown transaction type near line " + (index + 1));
                BigDecimal amount = number(row.group(3)), units = number(row.group(4)), nav = number(row.group(5));
                if (type == Transaction.Type.PURCHASE && (amount.signum() < 0 || units.signum() < 0))
                    throw new IllegalArgumentException("Needs review: reversed purchase");
                if (nav.signum() <= 0) throw new IllegalArgumentException("Transaction NAV must be positive");
                var t = new Transaction(folio, scheme, LocalDate.parse(row.group(1), DATE), sequence++, type, units.abs(), amount.abs());
                section.add(t); transactions.add(t);
                BigDecimal running = section.stream().map(Transaction::signedUnits).reduce(opening, BigDecimal::add);
                if (running.compareTo(number(row.group(6))) != 0) throw new IllegalArgumentException("Unit balance mismatch near line " + (index + 1));
            }
            var cm = CLOSE.matcher(line);
            if (cm.find()) {
                if (opening == null || scheme == null) throw new IllegalArgumentException("Closing balance without opening balance");
                BigDecimal closing = number(cm.group(1));
                if (!new Reconciliation().check(folio, scheme, opening, closing, section).matches())
                    throw new IllegalArgumentException("Statement does not reconcile; no transactions were imported");
                balances.add(new Balance(folio, scheme, opening, closing)); opening = null;
            }
            if (!line.isBlank()) previous = line;
        }
        if (opening != null || balances.isEmpty() || transactions.isEmpty()) throw new IllegalArgumentException("No complete, reconciled transaction sections found. Summary or unsupported CAS layout.");
        if (transactions.size() > 20000) throw new IllegalArgumentException("Statement exceeds 20,000 transactions");
        return new Parsed(upper.contains("CAMS") ? "CAMS" : "KFINTECH", funds, transactions, balances);
    }
    private static BigDecimal number(String value) {
        String clean = value.replace(",", "");
        return clean.startsWith("(") ? new BigDecimal(clean.substring(1, clean.length() - 1)).negate() : new BigDecimal(clean);
    }
}
