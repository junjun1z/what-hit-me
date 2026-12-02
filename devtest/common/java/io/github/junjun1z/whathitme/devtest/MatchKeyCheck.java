package io.github.junjun1z.whathitme.devtest;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.junjun1z.whathitme.core.data.MatchKey;
import io.github.junjun1z.whathitme.core.data.MatchKey.Target;

/**
 * Checks of the match key matcher without a game (wildcards, prefixes, case, empty parts, specificity of personal maps,
 * key warnings). Used by WildcardPlan and runnable alone:
 * java -cp whathitme-selftest.jar io.github.junjun1z.whathitme.devtest.MatchKeyCheck
 */
public final class MatchKeyCheck {

    private MatchKeyCheck() {}

    /** {name, "" = ok or failure detail} */
    public static List<String[]> run() {
        List<String[]> out = new ArrayList<>();
        Target zombie = new Target("mob:minecraft:zombie", "minecraft:zombie", "minecraft:iron_sword", "minecraft:overworld");
        Target arrow = new Target("minecraft:arrow", "minecraft:skeleton", "minecraft:bow", "minecraft:the_nether");
        Target fall = new Target("minecraft:fall", "", "", "minecraft:overworld");
        Target fall12 = new Target("minecraft:outOfWorld", "", "", "dim:twilight_forest");
        Target modded = new Target("somemod:acid", "somemod:slime", "", "somemod:caves");
        Target unknown = Target.id("unknown:weird_type");
        Target lich = new Target("twilightforest:lich_bolt", "twilightforest:lich", "", "twilightforest:twilight_forest");
        Target modMelee = Target.id("mob:somemod:beast");

        // bare and prefix / suffix wildcards
        yes(out, "*", fall, zombie, arrow, modded, unknown);
        yes(out, "minecraft:*", fall, arrow, fall12);
        no(out, "minecraft:*", zombie, modded);
        yes(out, "mob:*", zombie, modMelee);
        no(out, "mob:*", arrow, fall);
        yes(out, "mob:minecraft:*", zombie);
        no(out, "mob:minecraft:*", modMelee);
        yes(out, "*:fall", fall);
        yes(out, "*acid*", modded);
        yes(out, "*arrow", arrow);
        yes(out, "somemod:*", modded);
        no(out, "somemod:*", modMelee);
        yes(out, "*somemod:*", modded, modMelee);
        yes(out, "unknown:*", unknown);
        yes(out, "mob:minecraft:z?mbie", zombie);
        no(out, "mob:minecraft:z?bie", zombie);
        // case-insensitive, 1.12 camelCase ids
        yes(out, "MINECRAFT:FALL", fall);
        yes(out, "minecraft:outofworld", fall12);
        yes(out, "*OUTOF*", fall12);
        yes(out, "Mob:Minecraft:*", zombie);
        // attacker / item / dimension parts
        yes(out, "@minecraft:zombie", zombie);
        yes(out, "*@minecraft:skel*", arrow);
        yes(out, "@MOB:minecraft:skeleton", arrow);
        yes(out, "@entity:minecraft:skeleton", arrow);
        yes(out, "@twilightforest:*", lich);
        yes(out, "@*", zombie, arrow, lich);
        no(out, "@*", fall, unknown);
        yes(out, "@item:*", zombie, arrow);
        no(out, "@item:*", lich, fall);
        yes(out, "@item:*sword", zombie);
        no(out, "@item:*sword", arrow);
        yes(out, "@dim:*", fall, zombie);
        no(out, "@dim:*", unknown);
        yes(out, "@dim:the_nether", arrow);
        yes(out, "@dim:minecraft:the_*", arrow);
        yes(out, "@dim:the_*", arrow);
        yes(out, "@dim:*nether", arrow);
        no(out, "@dim:the_*", fall);
        yes(out, "@dim:twilight_forest", fall12);
        yes(out, "@dim:twilight*", fall12, lich);
        yes(out, "@dim:dim:*", fall12);
        // combined keys: separators, several wildcards, every part must match
        yes(out, "minecraft:arrow @minecraft:skeleton", arrow);
        yes(out, "minecraft:arrow&@minecraft:skeleton", arrow);
        yes(out, "minecraft:arrow@minecraft:skeleton", arrow);
        yes(out, "  mob:*   @item:*  @dim:*  ", zombie);
        yes(out, "*@*:*e*@item:*:*@dim:*:*", zombie, arrow);
        yes(out, "mob:*:z* @minecraft:* @item:*_sword @dim:*world", zombie);
        no(out, "mob:*:z* @minecraft:* @item:*_axe", zombie);
        no(out, "minecraft:arrow @minecraft:zombie", arrow);
        no(out, "twilightforest:*@minecraft:*", lich);
        // empty parts never match, the empty key matches nothing
        no(out, "", fall, zombie);
        no(out, "@", zombie);
        no(out, "@item:", zombie);
        no(out, "@dim:", zombie);
        no(out, "mob:minecraft:zombie @item:", zombie);
        yes(out, "mob:minecraft:zombie &", zombie);
        // two damage ids must both match: never for different exact ids
        no(out, "minecraft:fall minecraft:lava", fall);
        // mod: is not a prefix
        no(out, "mod:minecraft", fall, zombie);
        no(out, "mod:*", fall, zombie, modded);

        // specificity of personal maps (most narrowing conditions, then fewer wildcards, then first)
        spec(out, "*", 0, 1);
        spec(out, "**", 0, 1);
        spec(out, "*@*", 1, 2);
        spec(out, "@item:*", 1, 1);
        spec(out, "mob:*", 1, 1);
        spec(out, "minecraft:fall", 1, 0);
        spec(out, "mob:minecraft:zombie @item:*", 2, 1);
        spec(out, "?", 1, 1);
        best(out, "exact damage id beats wildcard", zombie, "exact", "mob:*", "wild", "mob:minecraft:zombie", "exact", "*", "any");
        best(out, "more conditions beat the exact id", zombie, "sword", "mob:minecraft:zombie", "exact", "mob:minecraft:zombie @item:*sword", "sword");
        best(out, "* is the fallback only", fall, "any", "*", "any", "mob:*", "melee");
        best(out, "*@* beats * (needs an attacker)", zombie, "attacker", "*", "any", "*@*", "attacker");
        best(out, "fewer wildcards win on a tie", arrow, "skel", "*@minecraft:*", "mc", "*@minecraft:skeleton", "skel");
        best(out, "first key wins a full tie", zombie, "first", "mob:minecraft:*", "first", "mob:*:zombie", "second");
        best(out, "case of the exact key", fall, "upper", "MINECRAFT:FALL", "upper");
        best(out, "no key matches", modded, null, "minecraft:*", "x", "mob:*", "y");

        // warnings for keys that cannot work
        warn(out, "mod:twilightforest", "twilightforest:* (damage ids");
        warn(out, "mod:*", "<modid>:*");
        warn(out, "@item:", "\"@item:\" has no value");
        warn(out, "mob:minecraft:zombie @", "\"@\" has no value");
        warn(out, "minecraft:fall minecraft:lava", "are all damage ids");
        warn(out, "*fire* *lava*", "are all damage ids");
        noWarn(out, "*");
        noWarn(out, "*@twilightforest:lich");
        noWarn(out, "mob:*:z* @minecraft:* @item:*_sword @dim:*world");
        return out;
    }

    private static String show(Target t) {
        return t.damageId + "|" + t.entityId + "|" + t.itemId + "|" + t.dimension;
    }

    private static void yes(List<String[]> out, String key, Target... ts) {
        for (Target t : ts) out.add(new String[] {"\"" + key + "\" matches " + show(t), MatchKey.parse(key).matches(t) ? "" : "no match"});
    }

    private static void no(List<String[]> out, String key, Target... ts) {
        for (Target t : ts) out.add(new String[] {"\"" + key + "\" does not match " + show(t), MatchKey.parse(key).matches(t) ? "matched" : ""});
    }

    private static void spec(List<String[]> out, String key, int spec, int wild) {
        MatchKey k = MatchKey.parse(key);
        out.add(new String[] {"\"" + key + "\" specificity " + spec + ", wildcards " + wild,
            k.specificity() == spec && k.wildcards() == wild ? "" : k.specificity() + " / " + k.wildcards()});
    }

    /** kv: key, value, key, value ... in map order */
    private static void best(List<String[]> out, String name, Target t, String expect, String... kv) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        String got = MatchKey.best(m, MatchKey.parseAll(m.keySet()), t);
        out.add(new String[] {"personal map: " + name, expect == null ? (got == null ? "" : got) : expect.equals(got) ? "" : String.valueOf(got)});
    }

    private static void warn(List<String[]> out, String key, String part) {
        List<String> w = MatchKey.problems(key);
        boolean hit = false;
        for (String s : w) if (s.contains(part)) hit = true;
        out.add(new String[] {"warning for \"" + key + "\"", hit ? "" : w.toString()});
    }

    private static void noWarn(List<String[]> out, String key) {
        List<String> w = MatchKey.problems(key);
        out.add(new String[] {"no warning for \"" + key + "\"", w.isEmpty() ? "" : w.toString()});
    }

    public static void main(String[] args) {
        int fails = 0;
        List<String[]> r = run();
        for (String[] c : r) {
            boolean ok = c[1].isEmpty();
            if (!ok) fails++;
            System.out.println((ok ? "[OK]   " : "[FAIL] ") + c[0] + (ok ? "" : "  -> " + c[1]));
        }
        System.out.println(r.size() + " checks, " + (fails == 0 ? "ALL PASSED" : fails + " FAILED"));
        if (fails > 0) System.exit(1);
    }
}
