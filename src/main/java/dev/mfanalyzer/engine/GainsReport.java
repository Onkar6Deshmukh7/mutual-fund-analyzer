package dev.mfanalyzer.engine;

import java.time.LocalDate;
import java.util.List;

public final class GainsReport {
    public static int financialYear(LocalDate date) { return date.getMonthValue() < 4 ? date.getYear() - 1 : date.getYear(); }
    public String csv(List<FifoMatcher.Disposal> disposals, int year) {
        StringBuilder result = new StringBuilder("folio,scheme,bought_on,sold_on,units,proceeds,cost,gain,notice\r\n");
        for (var d : disposals) {
            if (financialYear(d.soldOn()) != year) continue;
            result.append(cell(d.account().folio())).append(',').append(cell(d.account().scheme())).append(',')
                    .append(d.boughtOn()).append(',').append(d.soldOn()).append(',').append(d.units().toPlainString()).append(',')
                    .append(d.proceeds().toPlainString()).append(',').append(d.cost().toPlainString()).append(',')
                    .append(d.gain().toPlainString()).append(",Not tax advice; tax classification pending\r\n");
        }
        return result.toString();
    }
    private String cell(String value) {
        if (value.stripLeading().matches("^[=+@-].*")) value = "'" + value;
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
