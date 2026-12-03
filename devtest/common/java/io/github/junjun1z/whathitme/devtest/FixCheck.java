package io.github.junjun1z.whathitme.devtest;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.junjun1z.whathitme.core.client.ClientCore;
import io.github.junjun1z.whathitme.core.config.PackConfig;
import io.github.junjun1z.whathitme.core.config.WhmConfig;
import io.github.junjun1z.whathitme.core.config.WhmConfig.Flag;
import io.github.junjun1z.whathitme.core.data.DamageRecord;
import io.github.junjun1z.whathitme.core.data.MatchKey;
import io.github.junjun1z.whathitme.core.data.Snapshot;
import io.github.junjun1z.whathitme.core.net.Packets;
import io.github.junjun1z.whathitme.core.net.WireIn;
import io.github.junjun1z.whathitme.core.net.WireOut;
import io.github.junjun1z.whathitme.core.rules.Rule;
import io.github.junjun1z.whathitme.core.rules.RuleEval;
import io.github.junjun1z.whathitme.core.text.DisplayOptions;
import io.github.junjun1z.whathitme.core.text.Msg;
import io.github.junjun1z.whathitme.core.text.RecapFormatter;
import io.github.junjun1z.whathitme.core.text.Txt;

/**
 * 2.0 pre-release fixes checked without a game: copy text without button labels, a hidden attacker / damage id hides
 * the damage name too (a rule name still wins), keys that never match ("a"), the client-run message.
 * java -cp whathitme-selftest.jar io.github.junjun1z.whathitme.devtest.FixCheck
 */
public final class FixCheck {

    private FixCheck() {}

    private static final long T0 = 1_000_000L;

    private static DamageRecord rec(long dt, String id, String type, String attacker, String attackerId, String direct, float actual, int flags) {
        return new DamageRecord(T0 + dt, id, type, attacker, "", attackerId, direct, "minecraft", "Minecraft", -1f, actual, 0f, flags, 5f, "", "", "", "", 1,
            10f, 20f, "");
    }

    private static List<DamageRecord> records() {
        List<DamageRecord> l = new ArrayList<>();
        l.add(rec(0, "mob:minecraft:zombie", "mob", "Zombie", "minecraft:zombie", "", 4f, 0));
        l.add(rec(1000, "minecraft:arrow", "arrow", "Skeleton", "minecraft:skeleton", "Arrow", 3f, DamageRecord.PROJECTILE));
        l.add(rec(2000, "minecraft:lava", "lava", "", "", "", 6f, DamageRecord.FIRE | DamageRecord.KILLING));
        return l;
    }

    private static int allFlags() {
        int m = 0;
        for (Flag f : Flag.values()) m |= f.bit();
        return m;
    }

    private static DisplayOptions opts() {
        return new DisplayOptions(allFlags(), true, 10);
    }

    private static void check(List<String[]> out, String name, boolean ok, Object detail) {
        out.add(new String[] {name, ok ? "" : String.valueOf(detail)});
    }

    private static Map<String, Object> rule(String match, String name, String... hide) {
        Map<String, Object> then = new LinkedHashMap<>();
        if (name != null) then.put("name", name);
        then.put("hide", new ArrayList<Object>(Arrays.asList((Object[]) hide)));
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("match", match);
        r.put("then", then);
        return r;
    }

    private static String plain(Txt t) {
        return RecapFormatter.plain(java.util.Collections.singletonList(t), Msg.ENGLISH_LANG).trim();
    }

    /** {name, "" = ok or failure detail} */
    public static List<String[]> run() {
        List<String[]> out = new ArrayList<>();
        List<DamageRecord> l = records();
        Snapshot dead = new Snapshot(Snapshot.DEATH, T0 + 2000, l, 2, "");

        // ---- copy text: no button labels
        RecapFormatter f = new RecapFormatter(Msg.ENGLISH, opts());
        String recap = RecapFormatter.plain(f.fullRecap(dead, T0 + 2000, null), Msg.ENGLISH_LANG);
        check(out, "the chat recap has the buttons (reference)", recap.contains("[Copy ID]") && recap.contains("[Copy Recap]"), recap);
        String cp = f.copyText(dead, T0 + 2000, Msg.ENGLISH_LANG);
        check(out, "copy text has no [Copy ID] / [Mute] / [Copy Recap]", !cp.contains("[Copy ID]") && !cp.contains("[Mute]") && !cp.contains("[Copy Recap]")
            && cp.contains("Killing Blow"), cp);
        java.util.Map<String, io.github.junjun1z.whathitme.core.text.Template> tpl = new LinkedHashMap<>();
        tpl.put(io.github.junjun1z.whathitme.core.text.Template.COPY,
            io.github.junjun1z.whathitme.core.text.Template.of(java.util.Collections.singletonList("{recap}")));
        String cpt = new RecapFormatter(Msg.ENGLISH, opts().templates(tpl)).copyText(dead, T0 + 2000, Msg.ENGLISH_LANG);
        check(out, "copy template {recap} has no button labels", !cpt.contains("[Copy") && !cpt.contains("[Mute]") && cpt.contains("Killing Blow"), cpt);

        // ---- hidden attacker / damage id hide the damage name
        try {
            List<String> warnings = new ArrayList<>();
            PackConfig pc = new PackConfig();
            pc.rules.add(Rule.read(rule("minecraft:arrow @minecraft:skeleton", null, "attacker"), "check", 0, warnings));
            pc.rules.add(Rule.read(rule("mob:minecraft:zombie", "WHMT Boss", "attacker", "damage_id"), "check", 1, warnings));
            pc.rules.add(Rule.read(rule("minecraft:lava", null, "damage_id"), "check", 2, warnings));
            RuleEval e = new RuleEval(null, pc);
            RecapFormatter fr = new RecapFormatter(Msg.ENGLISH, opts());
            DamageRecord arrow = e.apply(l.get(1));
            String an = plain(fr.displayName(arrow));
            check(out, "hidden attacker: the arrow line is ???, not Arrow / Skeleton", an.equals("???"), an);
            String ah = plain(fr.hover(arrow));
            check(out, "hidden attacker: hover names neither arrow nor skeleton", !ah.contains("Arrow") && !ah.contains("Skeleton"), ah);
            String zn = plain(fr.displayName(e.apply(l.get(0))));
            check(out, "a rule name wins over the hidden name", zn.equals("WHMT Boss"), zn);
            String lv = plain(fr.displayName(e.apply(l.get(2))));
            check(out, "hidden damage id: lava is ??? too", lv.equals("???"), lv);
            String dn = plain(fr.damageName(arrow));
            check(out, "{damage_name} of a hidden attacker is ???", dn.equals("???"), dn);
            DamageRecord fall = rec(0, "minecraft:fall", "fall", "", "", "", 2f, 0);
            check(out, "a hit without attacker keeps its name when only the attacker is hidden",
                plain(fr.displayName(RuleEvalHelper.hideAttacker(fall))).equals("Fall"), plain(fr.displayName(RuleEvalHelper.hideAttacker(fall))));
            check(out, "rules read without warnings", warnings.isEmpty(), warnings);
        } catch (Throwable ex) {
            check(out, "hidden names", false, ex);
        }

        // ---- keys that never match
        for (String bad : new String[] {"a", "@zombie", "minecraft:arrow @skeleton", "@item:", "  "}) {
            check(out, "invalid key: \"" + bad + "\"", MatchKey.invalid(bad) != null, MatchKey.invalid(bad));
        }
        for (String good : new String[] {"minecraft:cactus", "mob:minecraft:*", "*", "*@twilightforest:lich", "minecraft:fall @dim:the_nether", "lava*"}) {
            check(out, "valid key: \"" + good + "\"", MatchKey.invalid(good) == null, MatchKey.invalid(good));
        }
        List<String> v = WhmConfig.validIgnores(new String[] {"a", " minecraft:cactus ", "minecraft:cactus", "", "mob:*"});
        check(out, "loader keeps only usable ignore keys", v.equals(Arrays.asList("minecraft:cactus", "mob:*")), v);
        check(out, "pack warning for a key without namespace", !MatchKey.problems("a").isEmpty(), MatchKey.problems("a"));

        // ---- client-run message survives the wire
        Packets.Message msg = new Packets.Message(false, Packets.Message.CLIENT_RUN, "mute", "minecraft:cactus");
        WireOut w = new WireOut();
        msg.write(w);
        Packets.Packet back = Packets.read(Packets.MESSAGE, new WireIn(w.toByteArray()));
        check(out, "client-run message round trip", back instanceof Packets.Message && Packets.Message.CLIENT_RUN.equals(((Packets.Message) back).key)
            && Arrays.equals(((Packets.Message) back).args, msg.args), back);
        check(out, "chat click of another command is left to the game", !ClientCore.chatClick("/say hi") && !ClientCore.chatClick("/whmx"), null);
        return out;
    }

    /** A record as a rule hiding only the attacker leaves it */
    static final class RuleEvalHelper {
        static DamageRecord hideAttacker(DamageRecord r) {
            io.github.junjun1z.whathitme.core.data.RuleMark m = new io.github.junjun1z.whathitme.core.data.RuleMark(
                io.github.junjun1z.whathitme.core.data.RuleMark.H_ATTACKER, "", "");
            return m.strip(r).withMark(m);
        }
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
