package org.orthodox.communioncounter.model;

import java.util.List;

/**
 * Formats chronicle records as CSV. Semicolons are used because spreadsheets
 * in the Serbian locale treat the comma as a decimal separator.
 */
public final class ChronicleCsv {

    private static final char SEPARATOR = ';';
    private static final String LINE_END = "\r\n";

    private ChronicleCsv() {
    }

    public static String format(List<LiturgyRecord> records) {
        // The byte order mark makes Excel read the Cyrillic text as UTF-8
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append("Датум;Дан;Служба;Причесника;Белешка;Временска ознака (ms)").append(LINE_END);
        for (LiturgyRecord r : records) {
            sb.append(quote(r.getDateFormatted())).append(SEPARATOR)
                    .append(quote(r.getDayName())).append(SEPARATOR)
                    .append(quote(r.getFeastName())).append(SEPARATOR)
                    .append(r.getCount()).append(SEPARATOR)
                    .append(quote(r.getNotes())).append(SEPARATOR)
                    .append(r.getTimestamp()).append(LINE_END);
        }
        return sb.toString();
    }

    private static String quote(String value) {
        return "\"" + (value == null ? "" : value.replace("\"", "\"\"")) + "\"";
    }
}
