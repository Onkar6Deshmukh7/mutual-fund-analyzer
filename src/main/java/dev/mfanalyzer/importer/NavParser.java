package dev.mfanalyzer.importer;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.*;
import java.util.*;

public final class NavParser {
    public record Price(String code, String isin, String reinvestmentIsin, String name, String plan, String option, String category, BigDecimal nav, LocalDate date) {}
    private static final DateTimeFormatter DATE = new DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("dd-MMM-uuuu").toFormatter(Locale.ENGLISH).withResolverStyle(ResolverStyle.STRICT);
    public List<Price> parse(String text) {
        List<Price> prices = new ArrayList<>(); String category = "";
        for (String line : text.split("\\R")) {
            if (line.contains("Schemes(")) category = line.strip();
            if (!line.matches("^\\d+;.*")) continue;
            String[] f = line.split(";", -1);
            if (f.length != 6 && f.length != 8) throw new IllegalArgumentException("Unexpected AMFI column count");
            int navIndex = f.length - 2;
            if (f[navIndex].equalsIgnoreCase("N.A.") || f[navIndex].isBlank()) continue;
            try {
                BigDecimal nav = new BigDecimal(f[navIndex]);
                if (nav.signum() <= 0) continue;
                String planText = (f.length == 8 ? f[4] : f[3]).toUpperCase(Locale.ROOT);
                String optionText = (f.length == 8 ? f[5] : f[3]).toUpperCase(Locale.ROOT);
                String plan = planText.contains("DIRECT") ? "DIRECT" : planText.contains("REGULAR") ? "REGULAR" : "UNKNOWN";
                String option = optionText.contains("GROWTH") ? "GROWTH" : optionText.contains("IDCW") || optionText.contains("DIVIDEND") ? "IDCW" : "UNKNOWN";
                prices.add(new Price(f[0], f[1], f[2], f[3], plan, option, category, nav, LocalDate.parse(f[f.length - 1], DATE)));
            } catch (RuntimeException e) { throw new IllegalArgumentException("Invalid AMFI price row"); }
        }
        if (prices.isEmpty()) throw new IllegalArgumentException("AMFI download contains no NAV prices");
        return List.copyOf(prices);
    }
}
