package io.github.junjun1z.whathitme.devtest;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.junjun1z.whathitme.core.config.PackConfig;
import io.github.junjun1z.whathitme.core.config.WhmConfig.Flag;
import io.github.junjun1z.whathitme.core.data.DamageRecord;
import io.github.junjun1z.whathitme.core.data.RuleMark;
import io.github.junjun1z.whathitme.core.data.Snapshot;
import io.github.junjun1z.whathitme.core.rules.Rule;
import io.github.junjun1z.whathitme.core.rules.RuleEval;
import io.github.junjun1z.whathitme.core.text.DisplayOptions;
import io.github.junjun1z.whathitme.core.text.Msg;
import io.github.junjun1z.whathitme.core.text.RecapFormatter;
import io.github.junjun1z.whathitme.core.text.Template;
import io.github.junjun1z.whathitme.core.text.Txt;

/**
 * Ignored damage counts nowhere, checked without a game: history count and total, the respawn summary, the full recap,
 * the copy text, template variables, alerts and the killing blow, for the personal list, rule marks (server) and rules
 * resolved locally. Used by IgnorePlan and runnable alone:
 * java -cp whathitme-selftest.jar io.github.junjun1z.whathitme.devtest.IgnoreCheck
 */
public final class IgnoreCheck {

    private IgnoreCheck() {}

    private static final long T0 = 1_000_000L;
    private static final String MAGIC = "minecraft:magic";
    private static final String VOID = "minecraft:outOfWorld";

    private static DamageRecord rec(long dt, String id, String type, String attacker, float actual, int hits, int flags) {
        return new DamageRecord(T0 + dt, id, type, attacker, "", attacker.isEmpty() ? "" : "minecraft:zombie", "", "minecraft", "Minecraft", -1f, actual, 0f,
            flags, -1f, "", "", "", "", hits, 10f, 20f, "");
    }

    /** zombie 4 HP, magic 2 x 3 HP (merged), generic 2 HP, void 10 HP (killing blow), oldest first */
    private static List<DamageRecord> records() {
        List<DamageRecord> l = new ArrayList<>();
        l.add(rec(0, "mob:minecraft:zombie", "mob", "Zombie", 4f, 1, 0));
        l.add(rec(1000, MAGIC, "magic", "", 6f, 2, DamageRecord.MAGIC));
        l.add(rec(2000, "minecraft:generic", "generic", "", 2f, 1, 0));
        l.add(rec(3000, VOID, "outOfWorld", "", 10f, 1, DamageRecord.KILLING | DamageRecord.ABSOLUTE));
        return l;
    }

    private static Snapshot death(List<DamageRecord> l) {
        return new Snapshot(Snapshot.DEATH, T0 + 3000, l, 3, "");
    }

    private static int allFlags() {
        int m = 0;
        for (Flag f : Flag.values()) m |= f.bit();
        return m;
    }

    private static DisplayOptions opts(String... ignore) {
        return new DisplayOptions(allFlags(), true, 10).ignore(Arrays.asList(ignore));
    }

    private static String plain(List<Txt> lines) {
        return RecapFormatter.plain(lines, Msg.ENGLISH_LANG);
    }

    private static void check(List<String[]> out, String name, boolean ok, Object detail) {
        out.add(new String[] {name, ok ? "" : String.valueOf(detail)});
    }

    private static void total(List<String[]> out, String name, RecapFormatter f, List<DamageRecord> l, float hp, int hits) {
        float[] t = f.totals(l, T0 + 3000);
        check(out, name + ": totals " + hp + " HP / " + hits + " hits", Math.abs(t[0] - hp) < 0.01f && (int) t[1] == hits, t[0] + " / " + t[1]);
    }

    private static Map<String, Object> rule(String match, boolean ignore) {
        Map<String, Object> then = new LinkedHashMap<>();
        then.put("ignore", ignore);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("match", match);
        r.put("then", then);
        return r;
    }

    /** {name, "" = ok or failure detail} */
    public static List<String[]> run() {
        List<String[]> out = new ArrayList<>();
        List<DamageRecord> l = records();
        Snapshot dead = death(l);

        // nothing ignored: the reference values
        RecapFormatter none = new RecapFormatter(Msg.ENGLISH, opts());
        total(out, "nothing ignored", none, l, 22f, 5);
        String h0 = plain(none.history(l, T0 + 3000, 15, 0, false, null));
        check(out, "nothing ignored: history count 4, total 11 hearts / 5 hits", h0.contains("Damage History (4)") && h0.contains("Total: 11 ❤ taken (5 hits)"), h0);

        // personal ignore: magic
        RecapFormatter f = new RecapFormatter(Msg.ENGLISH, opts(MAGIC));
        total(out, "personal ignore magic", f, l, 16f, 3);
        String h = plain(f.history(l, T0 + 3000, 15, 0, false, null));
        check(out, "personal ignore: history count 3", h.contains("Damage History (3)"), h);
        check(out, "personal ignore: history total 8 hearts / 3 hits", h.contains("Total: 8 ❤ taken (3 hits)"), h);
        check(out, "personal ignore: magic not listed", !h.contains("Magic / Poison"), h);
        String hi = plain(f.history(l, T0 + 3000, 15, 0, false, "Alex"));
        check(out, "personal ignore: inspect history count 3", hi.contains("Damage History of Alex (3)") && hi.contains("Total: 8 ❤ taken (3 hits)"), hi);
        String h2 = plain(f.history(l, T0 + 3000, 2, 0, false, null));
        check(out, "personal ignore: count is every shown record, not the line limit", h2.contains("Damage History (3)") && h2.contains("Total: 8 ❤"), h2);
        Snapshot s = f.shown(dead);
        check(out, "shown(): magic removed, killing blow kept and re-indexed", s.records.size() == 3 && s.keyIndex == 2 && s.key() == l.get(3),
            s.records.size() + " / " + s.keyIndex);
        check(out, "shown(): nothing ignored returns the same snapshot", none.shown(dead) == dead, null);
        String sum = plain(f.respawnSummary(dead));
        check(out, "personal ignore: summary killing blow Void, total 8 hearts / 3 hits", sum.contains("Killing Blow: Void") && sum.contains("Total: 8 ❤ taken (3 hits)")
            && !sum.contains("Magic / Poison"), sum);
        String rc = plain(f.fullRecap(dead, T0 + 3000, null));
        check(out, "personal ignore: recap total 8 hearts / 3 hits, no magic line", rc.contains("Total: 8 ❤ taken (3 hits)") && !rc.contains("Magic / Poison"), rc);
        String cp = f.copyText(dead, T0 + 3000, Msg.ENGLISH_LANG);
        check(out, "personal ignore: copy text total 8 hearts, no magic", cp.contains("Total: 8 ❤ taken (3 hits)") && !cp.contains("Magic / Poison"), cp);

        // template variables
        Map<String, Template> tpl = new LinkedHashMap<>();
        tpl.put(Template.SUMMARY, Template.of(Collections.singletonList("T={total} H={total_hits} K={killing_blow}")));
        tpl.put(Template.COPY, Template.of(Collections.singletonList("{timeline}")));
        RecapFormatter ft = new RecapFormatter(Msg.ENGLISH, opts(MAGIC).templates(tpl));
        String ts = plain(ft.respawnSummary(dead));
        check(out, "template {total} / {total_hits} leave out ignored damage", ts.contains("T=8.0 H=3 K=Void"), ts);
        String tc = ft.copyText(dead, T0 + 3000, Msg.ENGLISH_LANG);
        check(out, "template {timeline} leaves out ignored damage", !tc.contains("Magic / Poison") && tc.contains("Generic Damage"), tc);

        // the killing blow is ignored: no killing blow (death message / Unknown), totals without it
        RecapFormatter fk = new RecapFormatter(Msg.ENGLISH, opts(VOID));
        total(out, "ignored killing blow", fk, l, 12f, 4);
        Snapshot sk = fk.shown(dead);
        check(out, "ignored killing blow: no key", sk.key() == null && sk.keyIndex == -1 && sk.records.size() == 3, sk.keyIndex);
        String sk1 = plain(fk.respawnSummary(dead));
        check(out, "ignored killing blow: summary says Unknown, total 6 hearts / 4 hits, no Void", sk1.contains("Killing Blow: Unknown")
            && sk1.contains("Total: 6 ❤ taken (4 hits)") && !sk1.contains("Void"), sk1);
        String sk2 = plain(fk.fullRecap(dead, T0 + 3000, null));
        check(out, "ignored killing blow: recap without Void, total 6 hearts", !sk2.contains("Void") && sk2.contains("Total: 6 ❤ taken (4 hits)"), sk2);
        String sk3 = plain(new RecapFormatter(Msg.ENGLISH, opts(VOID).templates(tpl)).respawnSummary(dead));
        check(out, "ignored killing blow: {killing_blow} is Unknown", sk3.contains("T=6.0 H=4 K=Unknown"), sk3);

        // everything ignored: the normal empty state
        RecapFormatter fa = new RecapFormatter(Msg.ENGLISH, opts("*"));
        total(out, "everything ignored", fa, l, 0f, 0);
        String ha = plain(fa.history(l, T0 + 3000, 15, 0, false, null));
        check(out, "everything ignored: history count 0, empty text, no total", ha.contains("Damage History (0)") && ha.contains("No damage recorded yet.")
            && !ha.contains("Total"), ha);
        String ra = plain(fa.fullRecap(dead, T0 + 3000, null));
        check(out, "everything ignored: recap empty text, no total", ra.contains("No damage recorded yet.") && !ra.contains("Total") && ra.contains("Unknown"), ra);
        String sa = plain(fa.respawnSummary(dead));
        check(out, "everything ignored: summary without total", !sa.contains("Total") && sa.contains("Killing Blow: Unknown"), sa);
        String hn = plain(none.history(new ArrayList<DamageRecord>(), T0, 15, 0, false, null));
        check(out, "empty history looks the same", ha.replace("(0)", "").equals(hn.replace("(0)", "")), hn + " / " + ha);

        // alerts: an ignored trigger sends none
        Snapshot heavyMagic = new Snapshot(Snapshot.HEAVY, T0 + 1000, l.subList(0, 2), 1, "");
        check(out, "alert with an ignored trigger is hidden", f.alertHidden(heavyMagic) && !none.alertHidden(heavyMagic) && !fk.alertHidden(heavyMagic), null);

        // wildcard personal key
        RecapFormatter fw = new RecapFormatter(Msg.ENGLISH, opts("mob:*"));
        total(out, "personal ignore mob:*", fw, l, 18f, 4);

        // rule marks (what the server sends): magic marked as ignored
        List<DamageRecord> marked = new ArrayList<>(l);
        marked.set(1, l.get(1).withMark(new RuleMark(RuleMark.IGNORE, "", "")));
        RecapFormatter fm = new RecapFormatter(Msg.ENGLISH, opts());
        total(out, "rule mark ignore", fm, marked, 16f, 3);
        String hm = plain(fm.history(marked, T0 + 3000, 15, 0, false, null));
        check(out, "rule mark ignore: history count 3, total 8 hearts", hm.contains("Damage History (3)") && hm.contains("Total: 8 ❤ taken (3 hits)"), hm);

        // rules resolved locally (client without a server that has the mod)
        try {
            List<String> warnings = new ArrayList<>();
            PackConfig pc = new PackConfig();
            pc.rules.add(Rule.read(rule(MAGIC, true), "check", 0, warnings));
            RecapFormatter fr = new RecapFormatter(Msg.ENGLISH, opts().rules(new RuleEval(null, pc)));
            total(out, "local rule ignore", fr, l, 16f, 3);
            String hr = plain(fr.history(l, T0 + 3000, 15, 0, false, null));
            check(out, "local rule ignore: history count 3", hr.contains("Damage History (3)"), hr);
            PackConfig pc2 = new PackConfig();
            pc2.rules.add(Rule.read(rule(MAGIC, false), "check", 0, warnings));
            pc2.rules.add(Rule.read(rule("*", true), "check", 1, warnings));
            RecapFormatter fr2 = new RecapFormatter(Msg.ENGLISH, opts().rules(new RuleEval(null, pc2)));
            total(out, "\"ignore\": false above \"*\" keeps only magic", fr2, l, 6f, 2);
            check(out, "rules read without warnings", warnings.isEmpty(), warnings);
        } catch (Throwable e) {
            check(out, "local rules", false, e);
        }

        // armor break lines never count, ignored or not
        List<DamageRecord> withBreak = new ArrayList<>(l);
        withBreak.add(2, rec(1500, DamageRecord.ARMOR_BREAK_ID, "armorBroken.head", "", 0f, 1, DamageRecord.ARMOR_BREAK));
        total(out, "armor break line", f, withBreak, 16f, 3);
        return out;
    }

    public static void main(String[] args) {
        int fails = 0;
        List<String[]> r = run();
        for (String[] c : r) {
            boolean ok = c[1].isEmpty();
            if (!ok) fails++;
            System.out.println((ok ? "[OK]   " : "[FAIL] ") + c[0] + (ok ? "" : "  -> " + c[1].replace('\n', '|')));
        }
        System.out.println(r.size() + " checks, " + (fails == 0 ? "ALL PASSED" : fails + " FAILED"));
        if (fails > 0) System.exit(1);
    }
}
