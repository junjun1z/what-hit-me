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

    public static final PackSettings EMPTY = new PackSettings();

    /** Setting key (as declared) -> value */
    private final Map<String, Value> values = new LinkedHashMap<>();
    private final Set<String> commands = new LinkedHashSet<>();
    private final Set<String> personal = new LinkedHashSet<>();
    private final Set<String> templates = new LinkedHashSet<>();
    private final Set<String> variables = new LinkedHashSet<>();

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
        return values.isEmpty() && commands.isEmpty() && personal.isEmpty() && templates.isEmpty() && variables.isEmpty();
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
                String key = canonicalKey(e.getKey().trim(), known);
                if (key == null) {
                    warnings.add(file + ": settings: unknown setting \"" + e.getKey() + "\"");
                    continue;
                }
                Object v = e.getValue();
                if (v instanceof Map) {
                    Map<String, Object> o = Json.obj(v);
                    Object val = o.get("value");
                    s.values.put(key, new Value(val == null ? null : text(val), Json.bool(o.get("locked"), false)));
                } else if (v != null && !(v instanceof List)) {
                    s.values.put(key, new Value(text(v), false));
                } else {
                    warnings.add(file + ": settings \"" + key + "\": expected { \"value\": ..., \"locked\": true }");
                }
            }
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
        if (!values.isEmpty()) {
            Map<String, Object> m = new LinkedHashMap<>();
            for (Map.Entry<String, Value> e : values.entrySet()) {
                Map<String, Object> o = new LinkedHashMap<>();
                if (e.getValue().value != null) o.put("value", e.getValue().value);
                if (e.getValue().locked) o.put("locked", true);
                m.put(e.getKey(), o);
            }
            root.put("settings", m);
        }
        Map<String, Object> locks = new LinkedHashMap<>();
        if (!commands.isEmpty()) locks.put("commands", new ArrayList<Object>(commands));
        if (!personal.isEmpty()) locks.put("personal", new ArrayList<Object>(personal));
        if (!templates.isEmpty()) locks.put("templates", new ArrayList<Object>(templates));
        if (!locks.isEmpty()) root.put("locks", locks);
        if (!variables.isEmpty()) root.put("disabledVariables", new ArrayList<Object>(variables));
        return root;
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
