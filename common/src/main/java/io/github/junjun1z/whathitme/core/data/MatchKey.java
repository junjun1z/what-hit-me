package io.github.junjun1z.whathitme.core.data;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import io.github.junjun1z.whathitme.core.config.WhmConfig;

/**
 * A composite match key of renameMap, hintMap, ignoredDamageIds and deathTriggers. Conditions in any order, separated by
 * spaces, '&amp;' or written directly before an '@' ({@code *@twilightforest:lich}): a damage id ({@code minecraft:lava},
 * {@code mob:minecraft:zombie}), {@code @entity_id} or
 * {@code @mob:entity_id} (the attacker), {@code @item:modid:item_id} (attacker main hand), {@code @dim:dimension_id}.
 * Every condition may use * and ? wildcards (case-insensitive). All conditions must match; a condition never matches an
 * empty value, so {@code @*}, {@code @item:*} and {@code @dim:*} mean "has an attacker / item / dimension". When several
 * keys match (personal maps only; pack rules go by list order), the one with the most narrowing conditions wins (a
 * damage id of only * does not narrow); on a tie the one with fewer wildcard conditions wins, then the first.
 */
public final class MatchKey {

    /** What a key is matched against */
    public static final class Target {
        public final String damageId;
        public final String entityId;
        public final String itemId;
        public final String dimension;

        public Target(String damageId, String entityId, String itemId, String dimension) {
            this.damageId = damageId == null ? "" : damageId;
            this.entityId = entityId == null ? "" : entityId;
            this.itemId = itemId == null ? "" : itemId;
            this.dimension = dimension == null ? "" : dimension;
        }

        public static Target of(DamageRecord r) {
            String ent = r.attackerId;
            if (ent.isEmpty() && r.damageId.startsWith("mob:")) ent = r.damageId.substring(4);
            return new Target(r.damageId, ent, r.weaponId, r.dimension);
        }

        public static Target id(String damageId) {
            return new Target(damageId, damageId != null && damageId.startsWith("mob:") ? damageId.substring(4) : "", "", "");
        }
    }

    /** Kinds of a condition */
    public static final int DAMAGE = 0;
    public static final int ENTITY = 1;
    public static final int ITEM = 2;
    public static final int DIM = 3;

    public final String text;
    private final int[] kinds;
    private final Pattern[] patterns;
    private final String[] exact;
    private final String[] values;
    private final int specificity;
    private final int wildCount;

    private MatchKey(String text, List<Integer> kinds, List<String> values) {
        this.text = text;
        int n = kinds.size();
        this.kinds = new int[n];
        this.patterns = new Pattern[n];
        this.exact = new String[n];
        this.values = values.toArray(new String[0]);
        int spec = 0;
        int ex = 0;
        for (int i = 0; i < n; i++) {
            this.kinds[i] = kinds.get(i);
            String v = values.get(i);
            if (v.indexOf('*') >= 0 || v.indexOf('?') >= 0) {
                patterns[i] = WhmConfig.glob(v);
                // "*" as damage id matches everything; "@*" still needs an attacker
                if (!v.replace("*", "").isEmpty() || this.kinds[i] != DAMAGE) spec++;
            } else {
                exact[i] = v.toLowerCase(Locale.ROOT);
                spec++;
                ex++;
            }
        }
        this.specificity = spec;
        this.wildCount = n - ex;
    }

    public static MatchKey parse(String key) {
        List<Integer> kinds = new ArrayList<>();
        List<String> values = new ArrayList<>();
        String t = key == null ? "" : key.trim();
        for (String part : t.split("[\\s&]+|(?=@)")) {
            if (part.isEmpty()) continue;
            String low = part.toLowerCase(Locale.ROOT);
            if (low.startsWith("@item:")) {
                kinds.add(ITEM);
                values.add(part.substring(6));
            } else if (low.startsWith("@dim:")) {
                kinds.add(DIM);
                values.add(part.substring(5));
            } else if (low.startsWith("@mob:")) {
                kinds.add(ENTITY);
                values.add(part.substring(5));
            } else if (low.startsWith("@entity:")) {
                kinds.add(ENTITY);
                values.add(part.substring(8));
            } else if (part.startsWith("@")) {
                kinds.add(ENTITY);
                values.add(part.substring(1));
            } else {
                kinds.add(DAMAGE);
                values.add(part);
            }
        }
        return new MatchKey(t, kinds, values);
    }

    /** Number of conditions */
    public int size() {
        return kinds.length;
    }

    /** Kind of condition i (DAMAGE, ENTITY, ITEM, DIM) */
    public int kind(int i) {
        return kinds[i];
    }

    /** Value of condition i without its prefix, as written */
    public String value(int i) {
        return values[i];
    }

    /** Conditions that narrow the match (a bare * does not) */
    public int specificity() {
        return specificity;
    }

    /** Conditions with * or ? */
    public int wildcards() {
        return wildCount;
    }

    private boolean beats(int spec, int wild) {
        return specificity > spec || (specificity == spec && wildCount < wild);
    }

    private boolean test(int i, String v) {
        if (one(i, v)) return true;
        // a dimension may be written without namespace: "the_nether", "the_*", 1.12 "twilight_forest" for "dim:twilight_forest"
        if (kinds[i] == DIM) {
            int c = v.indexOf(':');
            return c >= 0 && c + 1 < v.length() && one(i, v.substring(c + 1));
        }
        return false;
    }

    private boolean one(int i, String v) {
        if (patterns[i] != null) return patterns[i].matcher(v).matches();
        return exact[i].equals(v.toLowerCase(Locale.ROOT));
    }

    public boolean matches(Target t) {
        if (kinds.length == 0) return false;
        for (int i = 0; i < kinds.length; i++) {
            String v;
            switch (kinds[i]) {
                case ENTITY:
                    v = t.entityId;
                    break;
                case ITEM:
                    v = t.itemId;
                    break;
                case DIM:
                    v = t.dimension;
                    break;
                default:
                    v = t.damageId;
            }
            if (v.isEmpty() || !test(i, v)) return false;
        }
        return true;
    }

    /** The value of the best (most specific, then first) matching key of a map, or null */
    public static String best(Map<String, String> map, List<MatchKey> parsed, Target t) {
        if (map == null || map.isEmpty()) return null;
        String direct = map.get(t.damageId);
        MatchKey bestKey = null;
        int bestSpec = direct != null ? 1 : -1;
        int bestWild = direct != null ? 0 : Integer.MAX_VALUE;
        for (MatchKey k : parsed) {
            if (k.beats(bestSpec, bestWild) && k.matches(t)) {
                bestKey = k;
                bestSpec = k.specificity;
                bestWild = k.wildCount;
            }
        }
        if (bestKey != null) return map.get(bestKey.text);
        if (direct != null) return direct;
        return null;
    }

    /**
     * Mistakes in a key that make it match nothing or not what was meant (English, for pack warnings): a prefix without a
     * value ("@item:"), a "mod:" damage id (there is no mod condition), several damage ids (all must match).
     */
    public static List<String> problems(String key) {
        List<String> out = new ArrayList<>();
        MatchKey k = parse(key);
        List<String> damage = new ArrayList<>();
        String[] prefix = {"", "@", "@item:", "@dim:"};
        for (int i = 0; i < k.kinds.length; i++) {
            String v = k.values[i];
            if (v.isEmpty()) out.add("\"" + prefix[k.kinds[i]] + "\" has no value and never matches");
            if (k.kinds[i] != DAMAGE) continue;
            damage.add(v);
            if (v.toLowerCase(Locale.ROOT).startsWith("mod:")) {
                String m = v.substring(4).replace("*", "");
                if (m.endsWith(":")) m = m.substring(0, m.length() - 1);
                if (m.isEmpty()) m = "<modid>";
                out.add("\"" + v + "\": there is no mod: condition; use " + m + ":* (damage ids of the mod), mob:" + m + ":* (melee of its mobs) or @"
                    + m + ":* (any hit by its mobs)");
            }
        }
        if (damage.size() > 1) out.add("\"" + String.join("\" and \"", damage) + "\" are all damage ids: every part of a key must match, so use one rule per damage id");
        for (int i = 0; i < k.kinds.length; i++) {
            if (noNamespace(k.kinds[i], k.values[i])) out.add("\"" + prefix[k.kinds[i]] + k.values[i] + "\" has no namespace (modid:) and never matches");
        }
        return out;
    }

    /** A damage / entity / item value without "modid:" and without wildcard: ids always have a namespace */
    private static boolean noNamespace(int kind, String v) {
        return kind != DIM && !v.isEmpty() && v.indexOf(':') < 0 && v.indexOf('*') < 0 && v.indexOf('?') < 0;
    }

    /**
     * Why a key can never match anything (empty, a part without value, a damage / entity / item part without namespace
     * and wildcard such as a stray "a"), null = it can match. English, for logs and editor errors.
     */
    public static String invalid(String key) {
        String[] r = invalidPart(key);
        if (r == null) return null;
        if (r[0].equals("empty")) return "empty key";
        return "\"" + r[1] + "\" " + (r[0].equals("novalue") ? "has no value" : "has no namespace (modid:)");
    }

    /**
     * Same check as {@link #invalid} for translated messages: null = it can match, else {code, part, suggestion} with code
     * "empty", "novalue" (part = the bare prefix) or "nonamespace" (part as typed, suggestion = the part with "minecraft:").
     */
    public static String[] invalidPart(String key) {
        MatchKey k = parse(key);
        if (k.kinds.length == 0) return new String[] {"empty", "", ""};
        String[] prefix = {"", "@", "@item:", "@dim:"};
        for (int i = 0; i < k.kinds.length; i++) {
            String v = k.values[i];
            String pre = prefix[k.kinds[i]];
            if (v.isEmpty()) return new String[] {"novalue", pre, ""};
            if (noNamespace(k.kinds[i], v)) return new String[] {"nonamespace", pre + v, pre + "minecraft:" + v};
        }
        return null;
    }

    public static List<MatchKey> parseAll(Iterable<String> keys) {
        List<MatchKey> out = new ArrayList<>();
        if (keys == null) return out;
        for (String k : keys) {
            if (k == null || k.trim().isEmpty()) continue;
            out.add(parse(k));
        }
        return Collections.unmodifiableList(out);
    }

    public static boolean any(List<MatchKey> keys, Target t) {
        for (MatchKey k : keys) if (k.matches(t)) return true;
        return false;
    }
}
