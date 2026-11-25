package io.github.junjun1z.whathitme.core.config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import io.github.junjun1z.whathitme.core.data.Json;
import io.github.junjun1z.whathitme.core.text.Template;

/**
 * The settings part of the pack: a value and a lock per config setting, command locks, personal locks, template output
 * locks and switched-off template variables. Read from the pack files ("settings", "locks", "disabledVariables"),
 * enforced on the server and sent to clients as JSON. Immutable once built.
 *
 * <pre>
 * "settings": { "showDamageAmount": { "value": false, "locked": true }, "historySize": { "value": 100 } },
 * "locks": { "commands": ["stats"], "personal": ["renames", "hints", "ignore", "templates"], "templates": ["hover"] },
 * "disabledVariables": ["attacker_distance"]
 * </pre>
 */
public final class PackSettings {

    /** Player commands a pack can lock (/whm pack and /whm reload cannot be locked) */
    public static final List<String> COMMANDS = Collections.unmodifiableList(Arrays.asList("history", "last", "snapshot", "effects", "stats", "search",
        "togglechat", "ignore", "rename", "sethint", "template"));
    /** Personal features a pack can lock */
    public static final List<String> PERSONAL = Collections.unmodifiableList(Arrays.asList("renames", "hints", "ignore", "templates"));

    /** A setting value from the pack (value null = not set, only the lock) */
    public static final class Value {
        public final String value;
        public final boolean locked;

        public Value(String value, boolean locked) {
            this.value = value;
            this.locked = locked;
        }
    }

    /**
     * 2.0 (spec 8): a display setting or command lock that depends on the player's progress. Met: value / locked; not
     * met: elseValue / elseLocked (also what {@link #value} reports before a player is known). message: chat line when
     * the conditions become met (null = none).
     */
    public static final class Cond {
        public final io.github.junjun1z.whathitme.core.rules.Conds conds;
        public final String value;
        public final boolean locked;
        public final String elseValue;
        public final boolean elseLocked;
        public final String message;

        public Cond(io.github.junjun1z.whathitme.core.rules.Conds conds, String value, boolean locked, String elseValue, boolean elseLocked, String message) {
            this.conds = conds;
            this.value = value;
            this.locked = locked;
            this.elseValue = elseValue;
            this.elseLocked = elseLocked;
            this.message = message;
        }
    }

    public static final PackSettings EMPTY = new PackSettings();

    /** Setting key (as declared) -> value */
    private final Map<String, Value> values = new LinkedHashMap<>();
    private final Set<String> commands = new LinkedHashSet<>();
    private final Set<String> personal = new LinkedHashSet<>();
    private final Set<String> templates = new LinkedHashSet<>();
    private final Set<String> variables = new LinkedHashSet<>();
    /** Conditional display settings (key as declared) and command locks (command name) */
    private final Map<String, Cond> condSettings = new LinkedHashMap<>();
    private final Map<String, Cond> condCommands = new LinkedHashMap<>();
    /** Resolved settings of one player: conditional rows (setting key / "command.name") -> conditions met */
    private final Map<String, Boolean> progress = new LinkedHashMap<>();

    public Map<String, Cond> conditionalSettings() {
        return Collections.unmodifiableMap(condSettings);
    }

    public Map<String, Cond> conditionalCommands() {
        return Collections.unmodifiableMap(condCommands);
    }

    /** Some row depends on the player's progress */
    public boolean hasConditions() {
        return !condSettings.isEmpty() || !condCommands.isEmpty();
    }

    /** Conditions of a setting key or "command.&lt;name&gt;" (null = none) */
    public Cond condition(String key) {
        if (key == null) return null;
        String k = key.toLowerCase(Locale.ROOT);
        if (k.startsWith("command.")) return condCommands.get(k.substring(8));
        for (Map.Entry<String, Cond> e : condSettings.entrySet()) if (e.getKey().equalsIgnoreCase(key)) return e.getValue();
        return null;
    }

    /**
     * Whether a row depends on the player's progress: TRUE = conditions met, FALSE = not met, null = no conditions.
     * Resolved settings (from the server) carry the player's state; unresolved ones count as not met.
     */
    public Boolean progress(String key) {
        if (key == null) return null;
        for (Map.Entry<String, Boolean> e : progress.entrySet()) if (e.getKey().equalsIgnoreCase(key)) return e.getValue();
        return condition(key) != null ? Boolean.FALSE : null;
    }

    /** Settings with every conditional row decided by met (no conditions left) */
    public PackSettings resolve(java.util.function.Predicate<io.github.junjun1z.whathitme.core.rules.Conds> met) {
        PackSettings r = new PackSettings();
        r.values.putAll(values);
        r.commands.addAll(commands);
        r.personal.addAll(personal);
        r.templates.addAll(templates);
        r.variables.addAll(variables);
        for (Map.Entry<String, Cond> e : condSettings.entrySet()) {
            Cond c = e.getValue();
            boolean m = met.test(c.conds);
            String v = m ? c.value : c.elseValue;
            boolean l = m ? c.locked : c.elseLocked;
            if (v == null && !l) r.values.remove(e.getKey());
            else r.values.put(e.getKey(), new Value(v, l));
            r.progress.put(e.getKey(), m);
        }
        for (Map.Entry<String, Cond> e : condCommands.entrySet()) {
            Cond c = e.getValue();
            boolean m = met.test(c.conds);
            if (m ? c.locked : c.elseLocked) r.commands.add(e.getKey());
            else r.commands.remove(e.getKey());
            r.progress.put("command." + e.getKey(), m);
        }
        return r;
    }

    /** Row ("setting key" or "command.name") -&gt; conditions met */
    public Map<String, Boolean> metStates(java.util.function.Predicate<io.github.junjun1z.whathitme.core.rules.Conds> met) {
        Map<String, Boolean> out = new LinkedHashMap<>();
        for (Map.Entry<String, Cond> e : condSettings.entrySet()) out.put(e.getKey(), met.test(e.getValue().conds));
        for (Map.Entry<String, Cond> e : condCommands.entrySet()) out.put("command." + e.getKey(), met.test(e.getValue().conds));
        return out;
    }

    /** A setting that may carry conditions: display switches (layout and server limits are global) */
    public static boolean conditional(String key) {
        Setting s = WhmConfig.setting(key);
        return s != null && WhmConfig.CAT_DISPLAY.equals(s.category);
    }

    public Map<String, Value> values() {
        return Collections.unmodifiableMap(values);
    }

    public Value value(String key) {
        if (key == null) return null;
        for (Map.Entry<String, Value> e : values.entrySet()) if (e.getKey().equalsIgnoreCase(key)) return e.getValue();
        return null;
    }

    public boolean settingLocked(String key) {
        Value v = value(key);
        return v != null && v.locked;
    }

    public boolean commandLocked(String cmd) {
        return cmd != null && commands.contains(cmd.toLowerCase(Locale.ROOT));
    }

    public boolean personalLocked(String what) {
        return what != null && personal.contains(what.toLowerCase(Locale.ROOT));
    }

    public boolean templateLocked(String output) {
        return output != null && templates.contains(output.toLowerCase(Locale.ROOT));
    }

    /** A switched-off template variable (canonical name, e.g. attacker_name or script:x) */
    public boolean variableOff(String name) {
        return name != null && !variables.isEmpty() && variables.contains(Template.canonical(name));
    }

    public Set<String> lockedCommands() {
        return Collections.unmodifiableSet(commands);
    }

    public Set<String> lockedPersonal() {
        return Collections.unmodifiableSet(personal);
    }

    public Set<String> lockedTemplates() {
        return Collections.unmodifiableSet(templates);
    }

    public Set<String> disabledVariables() {
        return Collections.unmodifiableSet(variables);
    }

    /**
     * One lock key: a setting key, "templates.&lt;output&gt;", "templates" (personal templates), "command.&lt;name&gt;" or
     * "personal.&lt;name&gt;".
     */
    public boolean isLocked(String key) {
        if (key == null) return false;
        String k = key.toLowerCase(Locale.ROOT);
        if (k.equals("templates")) return personalLocked("templates");
        if (k.startsWith("templates.")) return templateLocked(k.substring(10));
        if (k.startsWith("command.")) return commandLocked(k.substring(8));
        if (k.startsWith("personal.")) return personalLocked(k.substring(9));
        return settingLocked(key);
    }

    public boolean isEmpty() {
        return values.isEmpty() && commands.isEmpty() && personal.isEmpty() && templates.isEmpty() && variables.isEmpty() && !hasConditions() && progress.isEmpty();
    }

    // ---------------------------------------------------------------- reading

    /** Builds the settings of the pack: later files override a setting of earlier ones, lock lists add up */
    public static final class Builder {
        private final PackSettings s = new PackSettings();

        /**
         * Reads "settings", "locks" and "disabledVariables" of one root
         *
         * @param known setting keys that exist (null = accept any)
         */
        public Builder read(Map<String, Object> root, String file, Set<String> known, List<String> warnings) {
            Object sv = root.get("settings");
            if (sv != null && !(sv instanceof Map)) warnings.add(file + ": settings is ignored: expected an object { ... }");
            for (Map.Entry<String, Object> e : Json.obj(sv).entrySet()) {
                String raw = e.getKey().trim();
                if (raw.toLowerCase(Locale.ROOT).startsWith("command.")) {
                    commandRow(raw.substring(8).trim().toLowerCase(Locale.ROOT), e.getValue(), file, warnings);
                    continue;
                }
                String key = canonicalKey(raw, known);
                if (key == null) {
                    warnings.add(file + ": settings: unknown setting \"" + e.getKey() + "\"");
                    continue;
                }
                Object v = e.getValue();
                if (v instanceof Map) {
                    Map<String, Object> o = Json.obj(v);
                    Object val = o.get("value");
                    io.github.junjun1z.whathitme.core.rules.Conds c = io.github.junjun1z.whathitme.core.rules.Conds.read(o);
                    if (!c.isEmpty() && (known == null || conditional(key))) {
                        Map<String, Object> els = Json.obj(o.get("else"));
                        Object ev = els.get("value");
                        if (known != null) {
                            invalid(file, key, val, warnings);
                            invalid(file, key, ev, warnings);
                        }
                        Cond cd = new Cond(c, val == null ? null : text(val), Json.bool(o.get("locked"), false), ev == null ? null : text(ev),
                            Json.bool(els.get("locked"), false), message(o));
                        s.condSettings.put(key, cd);
                        s.values.remove(key);
                        if (cd.elseValue != null || cd.elseLocked) s.values.put(key, new Value(cd.elseValue, cd.elseLocked));
                        continue;
                    }
                    if (!c.isEmpty()) warnings.add(file + ": settings \"" + key + "\": conditions only work for display switches and command locks (ignored)");
                    s.condSettings.remove(key);
                    if (known != null) invalid(file, key, val, warnings);
                    s.values.put(key, new Value(val == null ? null : text(val), Json.bool(o.get("locked"), false)));
                } else if (v != null && !(v instanceof List)) {
                    if (known != null) invalid(file, key, v, warnings);
                    s.values.put(key, new Value(text(v), false));
                } else {
                    warnings.add(file + ": settings \"" + key + "\": expected { \"value\": ..., \"locked\": true }");
                }
            }
            // wire only: the player's state of conditional rows
            if (known == null) for (Map.Entry<String, Object> e : Json.obj(root.get("progress")).entrySet()) s.progress.put(e.getKey(), Json.bool(e.getValue(), false));
            Object lv = root.get("locks");
            if (lv != null && !(lv instanceof Map)) warnings.add(file + ": locks is ignored: expected an object { ... }");
            Map<String, Object> locks = Json.obj(lv);
            names(locks.get("commands"), COMMANDS, s.commands, file + ": locks.commands", warnings);
            names(locks.get("personal"), PERSONAL, s.personal, file + ": locks.personal", warnings);
            names(locks.get("templates"), Arrays.asList(Template.OUTPUTS), s.templates, file + ": locks.templates", warnings);
            for (Object o : Json.list(root.get("disabledVariables"))) {
                String n = Template.canonical(Json.str(o, "").trim());
                if (n.startsWith("{") && n.endsWith("}")) n = n.substring(1, n.length() - 1);
                if (n.isEmpty()) continue;
                if (!io.github.junjun1z.whathitme.core.text.TemplateVars.isKnown(n)) warnings.add(file + ": disabledVariables: unknown variable {" + n + "}");
                s.variables.add(n);
            }
            return this;
        }

        /** "command.&lt;name&gt;": a command lock, with conditions when it has them */
        private void commandRow(String cmd, Object v, String file, List<String> warnings) {
            if (!COMMANDS.contains(cmd)) {
                warnings.add(file + ": settings: unknown command \"" + cmd + "\" (known: " + String.join(", ", COMMANDS) + ")");
                return;
            }
            Map<String, Object> o = v instanceof Map ? Json.obj(v) : new LinkedHashMap<String, Object>();
            if (v != null && !(v instanceof Map) && !(v instanceof Boolean)) {
                warnings.add(file + ": settings \"command." + cmd + "\": expected true (locked) or { \"locked\": true, \"if\": [...] }");
                if ("true".equalsIgnoreCase(String.valueOf(v).trim())) v = Boolean.TRUE;
            }
            boolean locked = v instanceof Boolean ? (Boolean) v : Json.bool(o.get("locked"), false);
            io.github.junjun1z.whathitme.core.rules.Conds c = io.github.junjun1z.whathitme.core.rules.Conds.read(o);
            s.condCommands.remove(cmd);
            if (c.isEmpty()) {
                if (locked) s.commands.add(cmd);
                return;
            }
            Cond cd = new Cond(c, null, locked, null, Json.bool(Json.obj(o.get("else")).get("locked"), false), message(o));
            s.condCommands.put(cmd, cd);
            if (cd.elseLocked) s.commands.add(cmd);
            else s.commands.remove(cmd);
        }

        /** Warns about a value the setting does not accept (it would be ignored) */
        private static void invalid(String file, String key, Object v, List<String> warnings) {
            if (v == null) return;
            io.github.junjun1z.whathitme.core.config.Setting st = WhmConfig.setting(key);
            if (st == null || WhmConfig.normalize(st, text(v)) != null) return;
            warnings.add(file + ": settings \"" + key + "\": value \"" + text(v) + "\" is not valid (ignored)");
        }

        private static String message(Map<String, Object> o) {
            String m = Json.str(o.get("message"), "");
            return m.trim().isEmpty() ? null : m;
        }

        public PackSettings build() {
            return s;
        }
    }

    private static String canonicalKey(String key, Set<String> known) {
        if (key.isEmpty()) return null;
        if (known == null) return key;
        for (String k : known) if (k.equalsIgnoreCase(key)) return k;
        return null;
    }

    private static void names(Object v, List<String> allowed, Set<String> into, String where, List<String> warnings) {
        List<Object> l = v instanceof String ? Collections.<Object>singletonList(v) : Json.list(v);
        for (Object o : l) {
            String n = Json.str(o, "").trim().toLowerCase(Locale.ROOT);
            if (n.isEmpty()) continue;
            if (!allowed.contains(n)) {
                warnings.add(where + ": unknown name \"" + n + "\" (known: " + String.join(", ", allowed) + ")");
                continue;
            }
            into.add(n);
        }
    }

    private static String text(Object v) {
        if (v instanceof Double) {
            double d = (Double) v;
            if (d == Math.rint(d) && Math.abs(d) < 1e15) return String.valueOf((long) d);
        }
        return Json.str(v, String.valueOf(v));
    }

    // ---------------------------------------------------------------- JSON (wire and files)

    /** The pack JSON shape ("settings", "locks", "disabledVariables"; empty parts left out) */
    public Map<String, Object> toJson() {
        Map<String, Object> root = new LinkedHashMap<>();
        Map<String, Object> m = new LinkedHashMap<>();
        for (Map.Entry<String, Value> e : values.entrySet()) {
            if (condSettings.containsKey(e.getKey())) continue;
            Map<String, Object> o = new LinkedHashMap<>();
            if (e.getValue().value != null) o.put("value", e.getValue().value);
            if (e.getValue().locked) o.put("locked", true);
            m.put(e.getKey(), o);
        }
        for (Map.Entry<String, Cond> e : condSettings.entrySet()) m.put(e.getKey(), condJson(e.getValue(), true));
        for (Map.Entry<String, Cond> e : condCommands.entrySet()) m.put("command." + e.getKey(), condJson(e.getValue(), false));
        if (!m.isEmpty()) root.put("settings", m);
        Map<String, Object> locks = new LinkedHashMap<>();
        List<Object> cmds = new ArrayList<>();
        for (String c : commands) if (!condCommands.containsKey(c)) cmds.add(c);
        if (!cmds.isEmpty()) locks.put("commands", cmds);
        if (!personal.isEmpty()) locks.put("personal", new ArrayList<Object>(personal));
        if (!templates.isEmpty()) locks.put("templates", new ArrayList<Object>(templates));
        if (!locks.isEmpty()) root.put("locks", locks);
        if (!variables.isEmpty()) root.put("disabledVariables", new ArrayList<Object>(variables));
        if (!progress.isEmpty()) root.put("progress", new LinkedHashMap<String, Object>(progress));
        return root;
    }

    /** The JSON object of a conditional row */
    public static Map<String, Object> condJson(Cond c, boolean withValue) {
        Map<String, Object> o = new LinkedHashMap<>();
        if (!c.conds.all.isEmpty()) o.put("if", names(c.conds.all));
        if (!c.conds.any.isEmpty()) o.put("any", names(c.conds.any));
        if (!c.conds.unless.isEmpty()) o.put("unless", names(c.conds.unless));
        if (withValue && c.value != null) o.put("value", c.value);
        if (c.locked) o.put("locked", true);
        Map<String, Object> els = new LinkedHashMap<>();
        if (withValue && c.elseValue != null) els.put("value", c.elseValue);
        if (c.elseLocked) els.put("locked", true);
        if (!els.isEmpty()) o.put("else", els);
        if (c.message != null) o.put("message", c.message);
        return o;
    }

    private static List<Object> names(List<io.github.junjun1z.whathitme.core.rules.Condition> l) {
        List<Object> out = new ArrayList<>();
        for (io.github.junjun1z.whathitme.core.rules.Condition c : l) out.add(c.toString());
        return out;
    }

    /** Parses {@link #toJson()} text (from the server); bad text = no settings */
    public static PackSettings fromJson(String json) {
        if (json == null || json.trim().isEmpty()) return EMPTY;
        try {
            return new Builder().read(Json.obj(Json.parse(json)), "server", null, new ArrayList<String>()).build();
        } catch (Exception e) {
            return EMPTY;
        }
    }
}
