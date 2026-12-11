package eventloggerrenewed;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import com.fs.starfarer.api.campaign.comm.IntelInfoPlugin;

/**
 * One fleet log message as it was shown: the date, the icon, the title line and the lines below it.
 *
 * Saved as a plain list of strings (date, icon, title, title colour in hex, then one string per line), so the
 * save never holds a class of this mod and stays loadable after the mod is removed. The intel the message
 * came from is kept for this session only, to open it on click.
 *
 * The game saves to XML, and XML 1.0 refuses most control characters (U+0000 to U+001F except tab, line feed
 * and carriage return), lone surrogates, U+FFFE and U+FFFF. The game writes them without complaint and then
 * cannot read the save back. Every string is cleaned of them before it is stored. 1.0.0 and 1.0.1 used
 * U+001E and U+001F as separators and broke every save that held an entry.
 */
final class LogEntry {

    /** Date, icon, title and colour come first in a saved entry; the lines follow. */
    private static final int FIXED_FIELDS = 4;

    final String date;
    final String icon;
    final String title;
    final int titleRgb;
    final List<String> lines;
    /** Lower case text of the whole entry, for the search box. */
    final String searchText;
    /** The intel this message is about. This session only, never saved. May be null. */
    transient IntelInfoPlugin intel;

    LogEntry(String date, String icon, String title, int titleRgb, List<String> lines, IntelInfoPlugin intel) {
        this.date = clean(date);
        this.icon = clean(icon);
        this.title = clean(title);
        this.titleRgb = titleRgb;
        List<String> kept = new ArrayList<>();
        String bullet = null;
        for (String line : lines) {
            String c = clean(line);
            if (c.isEmpty()) continue;
            if (bullet != null) {
                c = bullet + " " + c;
                bullet = null;
            } else if (isBullet(c)) {
                bullet = c;
                continue;
            }
            kept.add(c);
        }
        if (bullet != null) kept.add(bullet);
        this.lines = Collections.unmodifiableList(kept);
        this.intel = intel;
        StringBuilder sb = new StringBuilder(this.date).append(' ').append(this.title);
        for (String line : this.lines) sb.append(' ').append(line);
        this.searchText = sb.toString().toLowerCase(Locale.ROOT);
    }

    Color titleColor() {
        return new Color(titleRgb, true);
    }

    /** The saved form: a new ArrayList of strings, every one safe for the save file. */
    ArrayList<String> encode() {
        ArrayList<String> fields = new ArrayList<>(FIXED_FIELDS + lines.size());
        fields.add(date);
        fields.add(icon);
        fields.add(title);
        fields.add(Integer.toHexString(titleRgb));
        fields.addAll(lines);
        return fields;
    }

    /**
     * The entry a saved record holds, or null if the record is not one of ours. A string (the 1.0.0 and 1.0.1
     * form) is refused: no save that holds one could be loaded, so it can only be left over from a repaired save.
     */
    static LogEntry decode(Object saved) {
        if (!(saved instanceof List)) return null;
        List<?> fields = (List<?>) saved;
        if (fields.size() < FIXED_FIELDS) return null;
        for (Object field : fields) {
            if (!(field instanceof String)) return null;
        }
        int rgb;
        try {
            rgb = (int) Long.parseLong((String) fields.get(3), 16);
        } catch (NumberFormatException e) {
            rgb = 0xFFFFFFFF;
        }
        List<String> lines = new ArrayList<>();
        for (int i = FIXED_FIELDS; i < fields.size(); i++) lines.add((String) fields.get(i));
        return new LogEntry((String) fields.get(0), (String) fields.get(1), (String) fields.get(2), rgb, lines, null);
    }

    /**
     * A bulleted line of a card is two labels: the bullet ("    - " for most intel) and then its text. A line
     * that is only a bullet is joined to the line after it, so "- Skill: ..." stays on one row. Entries logged
     * before 1.0.3 hold them apart and are joined when the save loads.
     */
    static boolean isBullet(String cleaned) {
        if (cleaned.isEmpty() || cleaned.length() > 2) return false;
        for (int i = 0; i < cleaned.length(); i++) {
            if (Character.isLetterOrDigit(cleaned.charAt(i))) return false;
        }
        return true;
    }

    /**
     * The text with every character XML refuses turned into a space, line breaks as plain line feeds (the XML
     * reader would turn a carriage return into one anyway), trimmed.
     */
    static String clean(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isHighSurrogate(c) && i + 1 < s.length() && Character.isLowSurrogate(s.charAt(i + 1))) {
                sb.append(c).append(s.charAt(++i));
            } else if (c == '\r') {
                boolean crlf = i + 1 < s.length() && s.charAt(i + 1) == '\n';
                if (!crlf) sb.append('\n');
            } else if (c == '\t' || c == '\n' || (c >= 0x20 && c <= 0xD7FF) || (c >= 0xE000 && c <= 0xFFFD)) {
                sb.append(c);
            } else {
                sb.append(' ');
            }
        }
        return sb.toString().trim();
    }
}
