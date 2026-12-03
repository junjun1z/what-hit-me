package io.github.junjun1z.whathitme.devtest;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.github.junjun1z.whathitme.core.cmd.CommandText;
import io.github.junjun1z.whathitme.core.config.PackConfig;
import io.github.junjun1z.whathitme.core.config.WhmConfig.Flag;
import io.github.junjun1z.whathitme.core.data.DamageRecord;
import io.github.junjun1z.whathitme.core.data.MatchKey;
import io.github.junjun1z.whathitme.core.data.Stats;
import io.github.junjun1z.whathitme.core.net.Packets;
import io.github.junjun1z.whathitme.core.rules.Rule;
import io.github.junjun1z.whathitme.core.rules.RuleEval;
import io.github.junjun1z.whathitme.core.text.DisplayOptions;
import io.github.junjun1z.whathitme.core.text.Msg;
import io.github.junjun1z.whathitme.core.text.RecapFormatter;

/**
 * 2.0.0 release additions checked without a game: why a key can never match (codes for the editor), /whm stats by
 * attacker (counts, ignore and hide rules), the cut ignore list (whole keys, kept count, key limit).
 * java -cp whathitme-selftest.jar io.github.junjun1z.whathitme.devtest.RelCheck
 */
public final class RelCheck {

    private RelCheck() {}

    private static DamageRecord kill(String id, String type, String attacker, String attackerId) {
        return new DamageRecord(1000L, id, type, attacker, "", attackerId, "", "minecraft", "Minecraft", -1f, 20f, 0f, DamageRecord.KILLING, 5f, "", "", "", "",
            1, 0f, 20f, "");
    }

    private static void check(List<String[]> out, String name, boolean ok, Object detail) {
        out.add(new String[] {name, ok ? "" : String.valueOf(detail)});
    }

    private static Map<String, Object> rule(String match, boolean ignore, String... hide) {
        Map<String, Object> then = new LinkedHashMap<>();
        if (ignore) then.put("ignore", true);
        if (hide.length > 0) then.put("hide", new ArrayList<Object>(Arrays.asList((Object[]) hide)));
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("match", match);
        r.put("then", then);
        return r;
    }

    private static int allFlags() {
        int m = 0;
        for (Flag f : Flag.values()) m |= f.bit();
        return m;
    }

    private static String stats(Stats st, DisplayOptions o) {
        return RecapFormatter.plain(CommandText.stats(Msg.ENGLISH, new RecapFormatter(Msg.ENGLISH, o), st, "You"), Msg.ENGLISH_LANG);
    }

    /** {name, "" = ok or failure detail} */
    public static List<String[]> run() {
        List<String[]> out = new ArrayList<>();

        // ---- why a key can never match (the editor shows it while typing)
        check(out, "invalidPart \"a\": no namespace, suggests minecraft:a", Arrays.equals(MatchKey.invalidPart("a"), new String[] {"nonamespace", "a", "minecraft:a"}),
            Arrays.toString(MatchKey.invalidPart("a")));
        check(out, "invalidPart \"@zombie\": suggests @minecraft:zombie",
            Arrays.equals(MatchKey.invalidPart("minecraft:arrow @zombie"), new String[] {"nonamespace", "@zombie", "@minecraft:zombie"}),
            Arrays.toString(MatchKey.invalidPart("minecraft:arrow @zombie")));
        check(out, "invalidPart \"@item:\": no value", Arrays.equals(MatchKey.invalidPart("mob:minecraft:zombie @item:"), new String[] {"novalue", "@item:", ""}),
            Arrays.toString(MatchKey.invalidPart("mob:minecraft:zombie @item:")));
        for (String good : new String[] {"minecraft:cactus", "*", "lava*", "mob:minecraft:*", "*@twilightforest:lich", "minecraft:fall @dim:the_nether"}) {
            check(out, "invalidPart \"" + good + "\": usable", MatchKey.invalidPart(good) == null, Arrays.toString(MatchKey.invalidPart(good)));
        }
        check(out, "invalid() still explains in English", "\"a\" has no namespace (modid:)".equals(MatchKey.invalid("a"))
            && "\"@item:\" has no value".equals(MatchKey.invalid("minecraft:fall @item:")), MatchKey.invalid("a") + " / " + MatchKey.invalid("minecraft:fall @item:"));

        // ---- /whm stats by attacker
        Stats st = Stats.detached(UUID.randomUUID());
        st.addDeath(kill("minecraft:arrow", "arrow", "Skeleton", "minecraft:skeleton"));
        st.addDeath(kill("minecraft:arrow", "arrow", "Skeleton", "minecraft:skeleton"));
        st.addDeath(kill("minecraft:arrow", "arrow", "Stray", "minecraft:stray"));
        st.addDeath(kill("minecraft:arrow", "arrow", "", ""));
        st.addDeath(kill("mob:minecraft:zombie", "mob", "Zombie", "minecraft:zombie"));
        Stats.Cause arrow = st.causes.get("minecraft:arrow");
        check(out, "arrow deaths per attacker: skeleton 2, stray 1, 1 without attacker", arrow != null && arrow.deaths == 4 && arrow.attackers().size() == 2
            && arrow.attackers().get(0).id.equals("minecraft:skeleton") && arrow.attackers().get(0).deaths == 2 && arrow.unattributed() == 1,
            arrow == null ? "no cause" : arrow.deaths + " " + arrow.attackers().size() + " " + arrow.unattributed());
        DisplayOptions plainOpts = new DisplayOptions(allFlags(), true, 10);
        String s = stats(st, plainOpts);
        check(out, "stats: Arrow 4 with by Skeleton 2 and by Stray 1", s.contains("Arrow - 4 death(s)") && s.contains("by Skeleton - 2") && s.contains("by Stray - 1"), s);
        check(out, "stats: Skeleton listed before Stray", s.indexOf("by Skeleton") >= 0 && s.indexOf("by Skeleton") < s.indexOf("by Stray"), s);
        check(out, "stats: melee has no attacker line", s.contains("Zombie - 1 death(s)") && !s.contains("by Zombie"), s);
        try {
            List<String> warnings = new ArrayList<>();
            PackConfig pc = new PackConfig();
            pc.rules.add(Rule.read(rule("minecraft:arrow @minecraft:skeleton", true), "check", 0, warnings));
            pc.rules.add(Rule.read(rule("*@minecraft:stray", false, "attacker"), "check", 1, warnings));
            DisplayOptions o = new DisplayOptions(allFlags(), true, 10).rules(new RuleEval(null, pc));
            String r = stats(st, o);
            check(out, "ignore rule on the skeleton: Arrow counts 2, no Skeleton line", r.contains("Arrow - 2 death(s)") && !r.contains("Skeleton"), r);
            check(out, "hide rule on the stray: by ??? - 1, no Stray", r.contains("by ??? - 1") && !r.contains("Stray"), r);
            check(out, "rules read without warnings", warnings.isEmpty(), warnings);
            DisplayOptions personal = new DisplayOptions(allFlags(), true, 10).ignore(Arrays.asList("minecraft:arrow"));
            String q = stats(st, personal);
            check(out, "personally ignored cause: no Arrow and no attacker lines", !q.contains("Arrow") && !q.contains("by ") && q.contains("Zombie"), q);
        } catch (Throwable ex) {
            check(out, "stats rules", false, ex);
        }
        Stats old = Stats.detached(UUID.randomUUID());
        old.addDeath(kill("minecraft:lava", "lava", "", ""));
        String ol = stats(old, plainOpts);
        check(out, "a cause without attacker has no attacker line", ol.contains("Lava - 1 death(s)") && !ol.contains("by "), ol);
        Stats many = Stats.detached(UUID.randomUUID());
        for (int i = 0; i < Stats.MAX_ATTACKERS + 5; i++) many.addDeath(kill("minecraft:arrow", "arrow", "M" + i, "whmt:m" + i));
        Stats.Cause ma = many.causes.get("minecraft:arrow");
        check(out, "attackers per cause are capped, the rest counts without attacker", ma.attackers.size() == Stats.MAX_ATTACKERS && ma.unattributed() == 5,
            ma.attackers.size() + " / " + ma.unattributed());

        // ---- the cut ignore list
        List<String> keys = new ArrayList<>();
        keys.add("minecraft:cactus");
        StringBuilder sb = new StringBuilder("minecraft:cactus");
        int i = 0;
        // fill up to just before the limit, then a wildcard key that starts at the last kept character
        while (sb.length() < Packets.Request.MAX_IGNORE - 60) {
            String k = String.format("whmtfill:padding_%04d", i++);
            keys.add(k);
            sb.append('\n').append(k);
        }
        String pad = "whmtfill:p";
        int need = Packets.Request.MAX_IGNORE - 1 - sb.length() - 2;
        StringBuilder last = new StringBuilder(pad);
        while (last.length() < need) last.append('x');
        keys.add(last.toString());
        sb.append('\n').append(last);
        sb.append('\n');
        int star = sb.length();
        keys.add("*@whmtboss:boss");
        keys.add("minecraft:lava");
        String joined = String.join("\n", keys);
        String sent = Packets.Request.ignoreArg(joined);
        check(out, "test list puts the wildcard key at the cut", star == Packets.Request.MAX_IGNORE - 1 && joined.charAt(star) == '*', star);
        check(out, "cut ignore list fits", sent.length() <= Packets.Request.MAX_IGNORE, sent.length());
        boolean whole = true;
        for (String k : sent.split("\n")) if (!keys.contains(k)) whole = false;
        check(out, "cut ignore list has whole keys only (no stray *)", whole && !sent.endsWith("*") && !Arrays.asList(sent.split("\n")).contains("*"),
            sent.substring(Math.max(0, sent.length() - 40)));
        int kept = Packets.Request.ignoreKept(keys);
        check(out, "kept count = keys sent, fewer than the list", kept == sent.split("\n").length && kept < keys.size() && kept == keys.size() - 2,
            kept + " of " + keys.size());
        List<String> fit = keys.subList(0, 10);
        check(out, "a short list is sent whole", Packets.Request.ignoreArg(String.join("\n", fit)).equals(String.join("\n", fit))
            && Packets.Request.ignoreKept(fit) == 10, Packets.Request.ignoreKept(fit));
        List<String> exact = new ArrayList<>();
        StringBuilder eb = new StringBuilder();
        int n = 0;
        while (eb.length() < Packets.Request.MAX_IGNORE) {
            String k = String.format("whmt:%07d", n++);
            exact.add(k);
            eb.append(eb.length() == 0 ? "" : "\n").append(k);
        }
        String ex = Packets.Request.ignoreArg(eb.toString());
        boolean exWhole = true;
        for (String k : ex.split("\n")) if (!exact.contains(k)) exWhole = false;
        check(out, "a key ending at the limit stays whole", exWhole, ex.substring(Math.max(0, ex.length() - 30)));
        List<String> small = new ArrayList<>();
        for (int k = 0; k < 600; k++) small.add("a:" + k);
        check(out, "the server keeps at most " + Packets.Request.MAX_IGNORE_KEYS + " keys", Packets.Request.ignoreKept(small) == Packets.Request.MAX_IGNORE_KEYS,
            Packets.Request.ignoreKept(small));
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
