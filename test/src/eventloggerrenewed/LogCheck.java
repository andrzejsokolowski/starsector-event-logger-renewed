package eventloggerrenewed;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.thoughtworks.xstream.XStream;
import com.thoughtworks.xstream.io.xml.StaxDriver;

/**
 * Headless check: a log entry comes back from its saved form unchanged, junk is refused, and the log survives
 * the game's own save path (XStream over the JDK's StAX writer and reader, as CampaignGameManager does).
 */
public final class LogCheck {

    public static void main(String[] args) throws Exception {
        List<String> lines = Arrays.asList("    - Faction: Persean League", "- 71,000 reward, 81 days remaining", "  ");
        LogEntry e = new LogEntry("Jul 15, c206", "graphics/icons/intel/bounties.png",
                "Personal Bounty - Saturn Oyungax", 0xFFAABBCC, lines, null);
        LogEntry back = LogEntry.decode(e.encode());
        check(back != null, "decodes");
        check(back.date.equals("Jul 15, c206"), "date");
        check(back.icon.equals("graphics/icons/intel/bounties.png"), "icon");
        check(back.title.equals("Personal Bounty - Saturn Oyungax"), "title");
        check(back.titleRgb == 0xFFAABBCC, "colour " + Integer.toHexString(back.titleRgb));
        check(back.lines.equals(Arrays.asList("- Faction: Persean League", "- 71,000 reward, 81 days remaining")),
                "lines " + back.lines);
        check(back.searchText.contains("persean league"), "search text");
        check(e.encode().getClass() == ArrayList.class, "saved as a plain java.util.ArrayList");

        // A bulleted card line is two labels, the bullet and its text: they are joined into one line. Entries saved
        // before 1.0.3 hold them apart, and decoding joins them too.
        List<String> bulleted = Arrays.asList("    - ", "Skill: Energy Weapon Mastery", "    - ", "", "Personality: reckless",
                "+", "x", "-");
        LogEntry officer = new LogEntry("May 1, c206", "", "Officer Promotion Candidate", -1, bulleted, null);
        List<String> joined = Arrays.asList("- Skill: Energy Weapon Mastery", "- Personality: reckless", "+ x", "-");
        check(officer.lines.equals(joined), "bullets joined to their text " + officer.lines);
        ArrayList<String> oldBullets = new ArrayList<>(Arrays.asList("May 1, c206", "", "Officer Promotion Candidate",
                "ffffffff", "-", "Skill: Energy Weapon Mastery", "-", "Personality: reckless"));
        LogEntry reloaded = LogEntry.decode(oldBullets);
        check(reloaded != null && reloaded.lines.equals(joined.subList(0, 2)), "bullets of an older entry joined on load");
        check(LogEntry.decode(officer.encode()).lines.equals(joined), "joined bullets unchanged by a second load");
        check(!LogEntry.isBullet("ok") && !LogEntry.isBullet("1") && !LogEntry.isBullet("- a") && LogEntry.isBullet("•"),
                "what counts as a bullet");

        LogEntry bare = LogEntry.decode(new LogEntry("Jan 1, c206", "", "Monthly income: 13,435", -1,
                Collections.emptyList(), null).encode());
        check(bare != null && bare.lines.isEmpty() && bare.icon.isEmpty(), "entry without lines or icon");

        // Every character XML 1.0 refuses, next to characters it allows and that must survive.
        StringBuilder hostile = new StringBuilder("Hostile ");
        for (char c = 0; c < 0x20; c++) hostile.append(c);
        hostile.append('￾').append('￿').append('\uD800').append(" x ").append('\uDC00');
        hostile.append(" Zażółć 🚀 a\r\nb\rc end");
        String odd = hostile.toString();
        LogEntry hostileEntry = new LogEntry("d\u001E", "i\u001F", odd, 0, Arrays.asList(odd, "\u0000\u0001"), null);
        for (String field : hostileEntry.encode()) {
            check(xmlSafe(field), "saved field has no character XML refuses: " + describe(field));
        }
        check(hostileEntry.title.contains("Zażółć 🚀"), "letters and emoji kept: " + describe(hostileEntry.title));
        check(hostileEntry.title.endsWith("a\nb\nc end"), "line breaks kept as line feeds: " + describe(hostileEntry.title));
        check(hostileEntry.lines.size() == 1, "a line of nothing but refused characters is dropped");

        // The game's save path, both ways.
        List<Object> log = new ArrayList<>();
        log.add(e.encode());
        log.add(bare.encode());
        log.add(hostileEntry.encode());
        Map<String, Object> persistent = new HashMap<>();
        persistent.put(EventLog.KEY, log);
        Object loaded = saveAndLoad(persistent);
        check(loaded instanceof Map, "save loads");
        Object loadedLog = ((Map<?, ?>) loaded).get(EventLog.KEY);
        check(loadedLog instanceof ArrayList && ((List<?>) loadedLog).size() == 3, "log loads with 3 entries");
        List<?> loadedEntries = (List<?>) loadedLog;
        LogEntry e2 = LogEntry.decode(loadedEntries.get(0));
        check(e2 != null && e2.encode().equals(e.encode()), "bounty entry unchanged by save and load");
        LogEntry h2 = LogEntry.decode(loadedEntries.get(2));
        check(h2 != null && h2.encode().equals(hostileEntry.encode()),
                "hostile entry unchanged by save and load: " + (h2 == null ? "null" : describe(h2.title)));

        // The 1.0.0 and 1.0.1 form: a string with U+001E in it. The game's reader must refuse it, or this check
        // would not catch the bug it was written for.
        Map<String, Object> oldForm = new HashMap<>();
        oldForm.put(EventLog.KEY, new ArrayList<>(Collections.singletonList("Jul 15, c206\u001Eicon\u001Etitle\u001Effffffff\u001E")));
        boolean oldFormRefused = false;
        try {
            saveAndLoad(oldForm);
        } catch (RuntimeException expected) {
            // The same error the game logged on the broken saves: "An invalid XML character (Unicode: 0x1e)".
            for (Throwable t = expected; t != null; t = t.getCause()) {
                if (String.valueOf(t.getMessage()).contains("invalid XML character (Unicode: 0x1e)")) oldFormRefused = true;
            }
        }
        check(oldFormRefused, "the game's reader refuses the old U+001E form (the check reproduces the bug)");

        check(LogEntry.decode("Jul 15, c206\u001Eicon\u001Etitle\u001Effffffff\u001E") == null, "old string form refused");
        check(LogEntry.decode("not an entry") == null, "junk string refused");
        check(LogEntry.decode(42) == null, "non-list refused");
        check(LogEntry.decode(new ArrayList<>(Arrays.asList("a", "b", "c"))) == null, "too short refused");
        check(LogEntry.decode(new ArrayList<Object>(Arrays.asList("a", "b", "c", "ff", 5))) == null, "non-string field refused");
        System.out.println("LogCheck: all checks passed");
    }

    /** Writes with XStream's StaxDriver to UTF-8 bytes and reads them back, as the game saves and loads. */
    private static Object saveAndLoad(Object data) throws Exception {
        XStream xstream = new XStream(new StaxDriver());
        xstream.setMode(XStream.ID_REFERENCES);
        xstream.allowTypes(new Class[] {HashMap.class, ArrayList.class, String.class});
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (Writer out = new OutputStreamWriter(bytes, StandardCharsets.UTF_8)) {
            xstream.toXML(data, out);
        }
        return xstream.fromXML(new InputStreamReader(new ByteArrayInputStream(bytes.toByteArray()), StandardCharsets.UTF_8));
    }

    /** True if every character is one XML 1.0 allows. */
    private static boolean xmlSafe(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isHighSurrogate(c) && i + 1 < s.length() && Character.isLowSurrogate(s.charAt(i + 1))) {
                i++;
                continue;
            }
            boolean ok = c == '\t' || c == '\n' || c == '\r' || (c >= 0x20 && c <= 0xD7FF) || (c >= 0xE000 && c <= 0xFFFD);
            if (!ok) return false;
        }
        return true;
    }

    private static String describe(String s) {
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray()) {
            if (c < 0x20 || c > 0x7E) sb.append(String.format("\\u%04X", (int) c));
            else sb.append(c);
        }
        return sb.toString();
    }

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError("LogCheck failed: " + what);
    }
}
