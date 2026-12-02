package io.github.junjun1z.whathitme.core.rules;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import io.github.junjun1z.whathitme.core.data.Json;
import io.github.junjun1z.whathitme.core.data.MatchKey;
import io.github.junjun1z.whathitme.core.data.RuleMark;

/**
 * One entry of the pack "rules" list (2.0 shape). Immutable.
 *
 * <pre>
 * { "match": "*@twilightforest:lich", "if": [...], "any": [...], "unless": [...],
 *   "then": { "name": "...", "hint": "...", "deathMessage": "...", "ignore": true, "hide": ["damage_id"],
 *             "triggers": { "commands": ["say {player}"], "oncePerPlayer": true, "cooldownSeconds": 0 } },
 *   "else": { ... only used with conditions ... },
 *   "memo": "note", "enabled": false }
 * </pre>
 */
public final class Rule {

    /** Field names of a branch, in the order the editor and /whm test show them */
    public static final String NAME = "name";
    public static final String HINT = "hint";
    public static final String DEATH_MESSAGE = "deathMessage";
    public static final String TRIGGERS = "triggers";
    public static final String IGNORE = "ignore";
    public static final String HIDE = "hide";
    public static final String[] FIELDS = {NAME, HINT, DEATH_MESSAGE, TRIGGERS, IGNORE, HIDE};

    /** Commands run on a matching death */
    public static final class Triggers {
        public final List<String> commands;
        public final boolean oncePerPlayer;
        public final int cooldownSeconds;

        public Triggers(List<String> commands, boolean oncePerPlayer, int cooldownSeconds) {
            this.commands = Collections.unmodifiableList(new ArrayList<>(commands));
            this.oncePerPlayer = oncePerPlayer;
            this.cooldownSeconds = Math.max(0, cooldownSeconds);
        }
    }

    /** The actions of "then" or "else"; every null / 0 field is not set and falls through to the next rule */
    public static final class Branch {
        public static final Branch EMPTY = new Branch(null, null, null, null, null, 0);

        public final String name;
        public final String hint;
        public final String deathMessage;
        public final Triggers triggers;
        public final Boolean ignore;
        /** RuleMark.H_* bits, 0 = not set */
        public final int hide;

        public Branch(String name, String hint, String deathMessage, Triggers triggers, Boolean ignore, int hide) {
            this.name = name;
            this.hint = hint;
            this.deathMessage = deathMessage;
            this.triggers = triggers;
            this.ignore = ignore;
            this.hide = hide;
        }

        public boolean has(String field) {
            switch (field) {
                case NAME:
                    return name != null;
                case HINT:
                    return hint != null;
                case DEATH_MESSAGE:
                    return deathMessage != null;
                case TRIGGERS:
                    return triggers != null;
                case IGNORE:
                    return ignore != null;
                case HIDE:
                    return hide != 0;
                default:
                    return false;
            }
        }

        public boolean isEmpty() {
            for (String f : FIELDS) if (has(f)) return false;
            return true;
        }

        static Branch read(Object v, String source, List<String> warnings) {
            if (v == null) return EMPTY;
            if (!(v instanceof Map)) {
                warnings.add(source + ": a branch must be an object { ... }");
                return EMPTY;
            }
            Map<String, Object> o = Json.obj(v);
            unknownKeys(o, BRANCH_KEYS, source, warnings);
            int hide = 0;
            List<Object> hl = o.get(HIDE) instanceof String ? Collections.<Object>singletonList(o.get(HIDE)) : Json.list(o.get(HIDE));
            for (Object h : hl) {
                String n = Json.str(h, "").trim();
                if (n.isEmpty()) continue;
                int bit = RuleMark.hideBit(n);
                if (bit == 0) warnings.add(source + ": unknown hide field \"" + n + "\" (known: " + String.join(", ", RuleMark.HIDE_NAMES) + ")");
                hide |= bit;
            }
            Triggers trig = null;
            Object tv = o.get(TRIGGERS);
            if (tv instanceof Map) {
                Map<String, Object> t = Json.obj(tv);
                unknownKeys(t, TRIGGER_KEYS, source + " triggers", warnings);
                Object cd = t.get("cooldownSeconds");
                if (cd != null && !(cd instanceof Number)) warnings.add(source + " triggers: \"cooldownSeconds\" must be a number of seconds");
                List<String> cmds = new ArrayList<>();
                Object cv = t.get("commands");
                for (Object c : cv instanceof String ? Collections.singletonList(cv) : Json.list(cv)) {
                    String s = Json.str(c, "").trim();
                    if (s.startsWith("/")) s = s.substring(1);
                    if (!s.isEmpty()) cmds.add(s);
                }
                if (!cmds.isEmpty()) trig = new Triggers(cmds, Json.bool(t.get("oncePerPlayer"), false), (int) Json.num(t.get("cooldownSeconds"), 0));
                else warnings.add(source + " triggers: no \"commands\" (nothing runs)");
            } else if (tv != null) {
                warnings.add(source + ": triggers must be an object { \"commands\": [...] }");
            }
            Object iv = o.get(IGNORE);
            Boolean ignore = iv instanceof Boolean ? (Boolean) iv : null;
            if (iv != null && ignore == null) {
                String t = String.valueOf(iv).trim();
                if (t.equalsIgnoreCase("true") || t.equalsIgnoreCase("false")) ignore = Boolean.valueOf(t.toLowerCase(java.util.Locale.ROOT));
                else warnings.add(source + ": \"ignore\" must be true or false");
            }
            for (String f : new String[] {NAME, HINT, DEATH_MESSAGE}) {
                Object fv = o.get(f);
                if (fv instanceof Map || fv instanceof List) warnings.add(source + ": \"" + f + "\" must be a text");
            }
            return new Branch(text(o.get(NAME)), text(o.get(HINT)), text(o.get(DEATH_MESSAGE)), trig, ignore, hide);
        }

        /** "" and missing values are "not set" */
        private static String text(Object v) {
            if (v == null || v instanceof Map || v instanceof List) return null;
            String s = Json.str(v, "");
            return s.trim().isEmpty() ? null : s;
        }

        /** The mark this branch gives a record (name, tip, hidden fields, ignore); null = nothing */
        public RuleMark mark() {
            int bits = hide;
            if (hide != 0) bits |= RuleMark.ENFORCE;
            if (name != null) bits |= RuleMark.NAME;
            if (hint != null) bits |= RuleMark.HINT;
            if (Boolean.TRUE.equals(ignore)) bits |= RuleMark.IGNORE;
            return bits == 0 ? null : new RuleMark(bits, name, hint);
        }
    }

    public final String match;
    public final MatchKey key;
    public final Conds conds;
    public final Branch then;
    /** Used when the conditions are not met (EMPTY without conditions) */
    public final Branch otherwise;
    public final String memo;
    /** "file #n" for messages */
    public final String source;
    /** Position in the merged list (0 = first) */
    public final int index;

    public Rule(String match, Conds conds, Branch then, Branch otherwise, String memo, String source, int index) {
        this.match = match;
        this.key = MatchKey.parse(match);
        this.conds = conds == null ? Conds.NONE : conds;
        this.then = then == null ? Branch.EMPTY : then;
        this.otherwise = otherwise == null || this.conds.isEmpty() ? Branch.EMPTY : otherwise;
        this.memo = memo == null ? "" : memo;
        this.source = source;
        this.index = index;
    }

    /** Keys of a 1.3 rule object that are not read any more (actions outside "then") */
    public static final String[] OLD_KEYS = {"name", "hint", "hide", "command", "commands", "enforce", "oncePerPlayer", "cooldownSeconds"};

    /** Is this a rule object of the 1.3 shape (actions at the top level)? */
    public static boolean isOldShape(Object v) {
        if (!(v instanceof Map)) return false;
        Map<String, Object> o = Json.obj(v);
        for (String k : OLD_KEYS) if (o.containsKey(k)) return true;
        return false;
    }

    static final List<String> RULE_KEYS = java.util.Arrays.asList("match", "if", "any", "unless", "then", "else", "memo", "enabled");
    static final List<String> BRANCH_KEYS = java.util.Arrays.asList(NAME, HINT, DEATH_MESSAGE, TRIGGERS, IGNORE, HIDE);
    static final List<String> TRIGGER_KEYS = java.util.Arrays.asList("commands", "oncePerPlayer", "cooldownSeconds");

    /** Keys a pack author probably meant (the editor says "tip") */
    private static String meant(String key) {
        switch (key.toLowerCase(java.util.Locale.ROOT)) {
            case "tip": case "tips": case "hints": return HINT;
            case "deathmessage": case "death_message": case "message": return DEATH_MESSAGE;
            case "command": return "commands";
            case "trigger": return TRIGGERS;
            case "ignored": return IGNORE;
            case "hidden": return HIDE;
            case "conditions": case "all": return "if";
            case "than": return "then";
            case "otherwise": return "else";
            case "once": case "onceperplayer": return "oncePerPlayer";
            case "cooldown": return "cooldownSeconds";
            default: return null;
        }
    }

    private static void unknownKeys(Map<String, Object> o, List<String> known, String source, List<String> warnings) {
        for (String k : o.keySet()) {
            if (known.contains(k)) continue;
            String m = meant(k);
            for (String n : known) if (n.equalsIgnoreCase(k)) m = n;
            warnings.add(source + ": unknown key \"" + k + "\" is ignored" + (m != null && known.contains(m) ? " (did you mean \"" + m + "\"?)" : ""));
        }
    }

    /** Reads one rule object; null when it is switched off ("enabled": false) or has no match key */
    public static Rule read(Map<String, Object> o, String source, int index, List<String> warnings) {
        if (!Json.bool(o.get("enabled"), true)) return null;
        String match = Json.str(o.get("match"), "").trim();
        unknownKeys(o, RULE_KEYS, source, warnings);
        if (match.isEmpty()) {
            // a missing key would otherwise match every damage
            warnings.add(source + ": rule without \"match\" is ignored (use \"*\" for every damage)");
            return null;
        }
        for (String w : MatchKey.problems(match)) warnings.add(source + ": match " + w);
        Conds c = Conds.read(o);
        Branch t = Branch.read(o.get("then"), source + " then", warnings);
        Branch e = Branch.read(o.get("else"), source + " else", warnings);
        if (c.isEmpty() && !e.isEmpty()) warnings.add(source + ": \"else\" is only used with conditions (if / any / unless)");
        return new Rule(match, c, t, e, Json.str(o.get("memo"), ""), source, index);
    }

    /** The branch that applies for the conditions of this evaluator */
    public Branch branch(RuleEval e) {
        if (conds.isEmpty()) return then;
        return conds.met(e) ? then : otherwise;
    }

    /** Identity used for oncePerPlayer / cooldowns of the commands of one branch */
    public String id(Branch b) {
        return "rule " + match + (b == otherwise && b != then ? " else" : "") + " -> " + (b.triggers == null ? "" : String.join(" ; ", b.triggers.commands));
    }

    @Override
    public String toString() {
        return "\"" + match + "\" (" + source + ")";
    }
}
