package io.github.junjun1z.whathitme.core.pack;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import io.github.junjun1z.whathitme.core.config.PackSettings;
import io.github.junjun1z.whathitme.core.config.Setting;
import io.github.junjun1z.whathitme.core.config.WhmConfig;
import io.github.junjun1z.whathitme.core.data.Json;
import io.github.junjun1z.whathitme.core.text.Template;
import io.github.junjun1z.whathitme.core.text.TemplateVars;

/**
 * Pack editor edits of the Settings and Templates tabs. A setting / template is changed in the last loaded file that
 * has it (the one in effect), otherwise in {@link #SETTINGS_FILE} / {@link #TEMPLATES_FILE}. A lock or switched-off
 * variable is added to {@link #SETTINGS_FILE} and removed from every file that has it. Only the touched top-level key
 * is rewritten, so comments elsewhere in a file stay.
 */
final class PackSettingsEdit {

    static final String SETTINGS_FILE = "settings/pack-settings.json";
    static final String TEMPLATES_FILE = "templates/pack-templates.json";

    private PackSettingsEdit() {}

    /** Texts being changed in this edit: path -&gt; text */
    private static final class Work {
        final Map<String, String> texts = new LinkedHashMap<>();
        final List<PackFiles.Cat> loaded = new ArrayList<>();

        Work() {
            for (PackFiles.Cat c : PackFiles.scan(PackFiles.dir())) if (c.root != null && c.enabled && c.text != null) loaded.add(c);
        }

        String text(String path) {
            String t = texts.get(path);
            if (t != null) return t;
            for (PackFiles.Cat c : loaded) if (c.path.equals(path)) return c.text;
            File f = new File(PackFiles.dir(), path);
            if (f.isFile()) {
                PackFiles.Cat c = PackFiles.read(PackFiles.dir(), f);
                if (c.root == null || c.text == null) throw new PackStore.Fail("whathitme.pack.err.parse", path, String.valueOf(c.error));
                return c.text;
            }
            return "{\n}\n";
        }

        Map<String, Object> root(String path) {
            return Json.obj(Json.parse(text(path)));
        }

        void set(String path, String key, Object value) {
            texts.put(path, JsonPatch.set(text(path), key, value));
        }

        /** Does this file's object section have the key (case ignored)? */
        boolean lastWithIn(String path, String section, String key) {
            for (String k : Json.obj(root(path).get(section)).keySet()) if (k.equalsIgnoreCase(key)) return true;
            return false;
        }

        /** Last loaded file whose object section has this key (case ignored), null = none */
        String lastWith(String section, String key) {
            String found = null;
            for (PackFiles.Cat c : loaded) {
                Map<String, Object> sec = Json.obj(root(c.path).get(section));
                for (String k : sec.keySet()) if (k.equalsIgnoreCase(key)) found = c.path;
            }
            return found;
        }

        void writeAll(PackStore.Batch b) throws IOException {
            for (Map.Entry<String, String> e : texts.entrySet()) PackStore.write(b, e.getKey(), e.getValue());
        }
    }

    private static Object typed(Setting s, String v) {
        switch (s.type) {
            case BOOLEAN:
                return Boolean.valueOf(v);
            case INT:
            case FLOAT:
                return Double.valueOf(v);
            default:
                return v;
        }
    }

    /** {"changes": [{kind: setting|command|lock|variable|condition, ...}]} */
    static String apply(Map<String, Object> op, PackStore.Batch b) throws IOException {
        List<Object> changes = Json.list(op.get("changes"));
        if (changes.isEmpty() || changes.size() > 300) throw new PackStore.Fail("whathitme.pack.err.bad", "changes");
        Work w = new Work();
        for (Object co : changes) {
            Map<String, Object> c = Json.obj(co);
            String kind = Json.str(c.get("kind"), "");
            switch (kind) {
                case "setting":
                    setting(w, c);
                    break;
                case "command":
                    command(w, c);
                    break;
                case "lock":
                    lock(w, c);
                    break;
                case "variable":
                    variable(w, c);
                    break;
                case "condition":
                    condition(w, c);
                    break;
                default:
                    throw new PackStore.Fail("whathitme.pack.err.bad", kind);
            }
        }
        w.writeAll(b);
        if (b.touched.isEmpty()) throw new PackStore.Fail("whathitme.pack.err.nochange");
        return "whathitme.pack.settingsaved";
    }

    private static void setting(Work w, Map<String, Object> c) {
        String key = PackStore.text(c.get("key"), 100, false);
        Setting s = WhmConfig.setting(key);
        if (s == null || s.isList()) throw new PackStore.Fail("whathitme.config.unknown", key);
        String path = w.lastWith("settings", s.key);
        if (path == null) path = SETTINGS_FILE;
        Map<String, Object> root = w.root(path);
        Map<String, Object> settings = new LinkedHashMap<>(Json.obj(root.get("settings")));
        String existing = null;
        for (String k : settings.keySet()) if (k.equalsIgnoreCase(s.key)) existing = k;
        Map<String, Object> entry = new LinkedHashMap<>();
        if (existing != null) {
            Object v = settings.get(existing);
            if (v instanceof Map) entry.putAll(Json.obj(v));
            else if (v != null && !(v instanceof List)) entry.put("value", v);
        }
        if (c.containsKey("value")) {
            Object v = c.get("value");
            if (v == null) entry.remove("value");
            else {
                String n = WhmConfig.normalize(s, Json.str(v, ""));
                if (n == null) throw new PackStore.Fail("whathitme.pack.err.setting", s.key, Json.str(v, ""));
                entry.put("value", typed(s, n));
            }
        }
        if (c.containsKey("locked")) {
            if (Json.bool(c.get("locked"), false)) entry.put("locked", true);
            else entry.remove("locked");
        }
        // keep the place of the key in the file
        Map<String, Object> out = new LinkedHashMap<>();
        boolean placed = false;
        for (Map.Entry<String, Object> e : settings.entrySet()) {
            if (e.getKey().equals(existing)) {
                if (!entry.isEmpty()) out.put(s.key, entry);
                placed = true;
            } else out.put(e.getKey(), e.getValue());
        }
        if (!placed && !entry.isEmpty()) out.put(s.key, entry);
        w.set(path, "settings", out.isEmpty() && !root.containsKey("settings") ? null : out);
    }

    /** Who may use a command: {"name": ..., "value": "all" | "op" | "none" | null (the default)} */
    private static void command(Work w, Map<String, Object> c) {
        String name = Json.str(c.get("name"), "").trim().toLowerCase(Locale.ROOT);
        if (!PackSettings.COMMANDS.contains(name)) throw new PackStore.Fail("whathitme.pack.err.bad", name);
        Object v = c.get("value");
        String level = v == null ? null : PackSettings.level(name, Json.str(v, ""));
        if (v != null && level == null) throw new PackStore.Fail("whathitme.pack.err.bad", Json.str(v, ""));
        if (level != null && level.equals(PackSettings.defaultAccess(name))) level = null;
        String key = "command." + name;
        String path = w.lastWith("settings", key);
        if (path == null) path = SETTINGS_FILE;
        putCommand(w, path, key, level);
        // the same command in other files and in "locks": {"commands": [...]} would still apply
        for (PackFiles.Cat cat : w.loaded) {
            if (!cat.path.equals(path) && w.lastWithIn(cat.path, "settings", key)) putCommand(w, cat.path, key, null);
        }
        dropCommandLocks(w, name);
    }

    private static void putCommand(Work w, String path, String key, Object value) {
        Map<String, Object> root = w.root(path);
        Map<String, Object> settings = new LinkedHashMap<>(Json.obj(root.get("settings")));
        String existing = null;
        for (String k : settings.keySet()) if (k.equalsIgnoreCase(key)) existing = k;
        if (existing == null && value == null) return;
        Map<String, Object> out = new LinkedHashMap<>();
        boolean placed = false;
        for (Map.Entry<String, Object> e : settings.entrySet()) {
            if (e.getKey().equals(existing)) {
                if (value != null) out.put(key, value);
                placed = true;
            } else out.put(e.getKey(), e.getValue());
        }
        if (!placed && value != null) out.put(key, value);
        w.set(path, "settings", out.isEmpty() ? null : out);
    }

    private static void dropCommandLocks(Work w, String name) {
        for (PackFiles.Cat cat : w.loaded) {
            Map<String, Object> locks = new LinkedHashMap<>(Json.obj(w.root(cat.path).get("locks")));
            List<Object> l = locks.get("commands") instanceof String ? new ArrayList<Object>(java.util.Collections.singletonList(locks.get("commands")))
                : new ArrayList<>(Json.list(locks.get("commands")));
            if (l.removeIf(o -> Json.str(o, "").trim().equalsIgnoreCase(name))) {
                if (l.isEmpty()) locks.remove("commands");
                else locks.put("commands", l);
                w.set(cat.path, "locks", locks.isEmpty() ? null : locks);
            }
        }
    }

    /** Unlock conditions of a display switch or "command.&lt;name&gt;" (rule null = back to a plain value / lock) */
    private static void condition(Work w, Map<String, Object> c) {
        String raw = PackStore.text(c.get("key"), 100, false).trim();
        boolean command = raw.toLowerCase(Locale.ROOT).startsWith("command.");
        String key;
        String cmd = null;
        if (command) {
            String name = raw.substring(8).trim().toLowerCase(Locale.ROOT);
            if (!PackSettings.COMMANDS.contains(name)) throw new PackStore.Fail("whathitme.pack.err.bad", raw);
            key = "command." + name;
            cmd = name;
        } else {
            Setting s = WhmConfig.setting(raw);
            if (s == null || !PackSettings.conditional(s.key)) throw new PackStore.Fail("whathitme.pack.err.bad", raw);
            key = s.key;
        }
        Object rv = c.get("rule");
        Map<String, Object> rule = null;
        if (rv != null) {
            rule = new LinkedHashMap<>();
            for (Map.Entry<String, Object> e : Json.obj(rv).entrySet()) {
                String k = e.getKey();
                Object v = e.getValue();
                if (Arrays.asList("if", "any", "unless").contains(k)) {
                    List<Object> l = new ArrayList<>();
                    for (Object x : Json.list(v)) {
                        String t = PackStore.text(x, 600, false).trim();
                        if (io.github.junjun1z.whathitme.core.rules.Condition.parse(t).prefix.isEmpty()) throw new PackStore.Fail("whathitme.pack.err.condprefix", t);
                        l.add(t);
                    }
                    if (!l.isEmpty()) rule.put(k, l);
                } else if (k.equals("value")) {
                    if (command) rule.put(k, commandLevel(cmd, v));
                    else rule.put(k, Json.bool(v, false));
                } else if (k.equals("locked")) {
                    if (!command && Json.bool(v, false)) rule.put(k, true);
                } else if (k.equals("else")) {
                    Map<String, Object> els = new LinkedHashMap<>();
                    Map<String, Object> in = Json.obj(v);
                    if (in.containsKey("value")) els.put("value", command ? commandLevel(cmd, in.get("value")) : Json.bool(in.get("value"), false));
                    if (!command && Json.bool(in.get("locked"), false)) els.put("locked", true);
                    if (!els.isEmpty()) rule.put("else", els);
                } else if (k.equals("message")) {
                    String m = PackStore.text(v, 1000, true);
                    if (!m.trim().isEmpty()) rule.put(k, m);
                }
            }
            if (!rule.containsKey("if") && !rule.containsKey("any") && !rule.containsKey("unless")) throw new PackStore.Fail("whathitme.pack.err.condempty", key);
        }
        // the file that has the key (case ignored), else the editor's settings file
        String path = null;
        for (PackFiles.Cat cat : w.loaded) {
            for (String k : Json.obj(w.root(cat.path).get("settings")).keySet()) if (k.equalsIgnoreCase(key)) path = cat.path;
        }
        if (path == null) path = SETTINGS_FILE;
        Map<String, Object> settings = new LinkedHashMap<>(Json.obj(w.root(path).get("settings")));
        String existing = null;
        for (String k : settings.keySet()) if (k.equalsIgnoreCase(key)) existing = k;
        Object put;
        if (rule != null) put = rule;
        else {
            // without conditions: keep what applied when they were met as a plain value / lock
            Map<String, Object> old = existing == null ? new LinkedHashMap<String, Object>() : Json.obj(settings.get(existing));
            Map<String, Object> plain = new LinkedHashMap<>();
            if (command) {
                String lv = old.get("value") == null ? null : PackSettings.level(cmd, Json.str(old.get("value"), ""));
                put = lv == null || lv.equals(PackSettings.defaultAccess(cmd)) ? null : lv;
            } else {
                if (old.containsKey("value")) plain.put("value", old.get("value"));
                if (Json.bool(old.get("locked"), false)) plain.put("locked", true);
                put = plain.isEmpty() ? null : plain;
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        boolean placed = false;
        for (Map.Entry<String, Object> e : settings.entrySet()) {
            if (e.getKey().equals(existing)) {
                if (put != null) out.put(key, put);
                placed = true;
            } else out.put(e.getKey(), e.getValue());
        }
        if (!placed && put != null) out.put(key, put);
        w.set(path, "settings", out.isEmpty() ? null : out);
        // "locks": {"commands": [...]} of the same command would still apply
        if (command) dropCommandLocks(w, cmd);
    }

    private static String commandLevel(String cmd, Object v) {
        String l = PackSettings.level(cmd, Json.str(v, ""));
        if (l == null) throw new PackStore.Fail("whathitme.pack.err.bad", Json.str(v, ""));
        return l;
    }

    private static List<String> allowed(String group) {
        switch (group) {
            case "commands":
                return PackSettings.COMMANDS;
            case "personal":
                return PackSettings.PERSONAL;
            case "templates":
                return Arrays.asList(Template.OUTPUTS);
            default:
                throw new PackStore.Fail("whathitme.pack.err.bad", group);
        }
    }

    private static boolean containsIgnoreCase(List<Object> l, String n) {
        for (Object o : l) if (Json.str(o, "").trim().equalsIgnoreCase(n)) return true;
        return false;
    }

    private static void lock(Work w, Map<String, Object> c) {
        String group = Json.str(c.get("group"), "");
        String name = Json.str(c.get("name"), "").trim().toLowerCase(Locale.ROOT);
        if (!allowed(group).contains(name)) throw new PackStore.Fail("whathitme.pack.err.bad", name);
        boolean on = Json.bool(c.get("on"), true);
        boolean anywhere = false;
        for (PackFiles.Cat cat : w.loaded) {
            Map<String, Object> root = w.root(cat.path);
            Map<String, Object> locks = new LinkedHashMap<>(Json.obj(root.get("locks")));
            List<Object> l = locks.get(group) instanceof String ? new ArrayList<Object>(java.util.Collections.singletonList(locks.get(group)))
                : new ArrayList<>(Json.list(locks.get(group)));
            if (!containsIgnoreCase(l, name)) continue;
            anywhere = true;
            if (on) continue;
            l.removeIf(o -> Json.str(o, "").trim().equalsIgnoreCase(name));
            locks.put(group, l);
            w.set(cat.path, "locks", locks);
        }
        if (on && !anywhere) {
            Map<String, Object> root = w.root(SETTINGS_FILE);
            Map<String, Object> locks = new LinkedHashMap<>(Json.obj(root.get("locks")));
            List<Object> l = new ArrayList<>(Json.list(locks.get(group)));
            l.add(name);
            locks.put(group, l);
            w.set(SETTINGS_FILE, "locks", locks);
        }
    }

    private static void variable(Work w, Map<String, Object> c) {
        String name = Template.canonical(Json.str(c.get("name"), "").trim());
        if (name.isEmpty() || !TemplateVars.isKnown(name)) throw new PackStore.Fail("whathitme.pack.err.bad", name);
        boolean off = Json.bool(c.get("off"), true);
        boolean anywhere = false;
        for (PackFiles.Cat cat : w.loaded) {
            List<Object> l = new ArrayList<>(Json.list(w.root(cat.path).get("disabledVariables")));
            boolean has = false;
            for (Object o : l) if (Template.canonical(Json.str(o, "").trim()).equals(name)) has = true;
            if (!has) continue;
            anywhere = true;
            if (off) continue;
            l.removeIf(o -> Template.canonical(Json.str(o, "").trim()).equals(name));
            w.set(cat.path, "disabledVariables", l);
        }
        if (off && !anywhere) {
            List<Object> l = new ArrayList<>(Json.list(w.root(SETTINGS_FILE).get("disabledVariables")));
            l.add(name);
            w.set(SETTINGS_FILE, "disabledVariables", l);
        }
    }

    /** {"output": "hover", "lines": [...]} (lines null = remove the pack default) */
    static String template(Map<String, Object> op, PackStore.Batch b) throws IOException {
        String out = Json.str(op.get("output"), "").trim().toLowerCase(Locale.ROOT);
        if (!Template.isOutput(out)) throw new PackStore.Fail("whathitme.pack.err.output", out);
        Object lv = op.get("lines");
        List<Object> lines = null;
        if (lv != null) {
            lines = new ArrayList<>();
            List<Object> src = Json.list(lv);
            if (src.size() > 100) throw new PackStore.Fail("whathitme.pack.err.toolong", "100");
            for (Object o : src) lines.add(PackStore.text(o, PackStore.MAX_STRING, true));
        }
        Work w = new Work();
        String path = w.lastWith("templates", out);
        if (lines == null) {
            // remove from every loaded file so no earlier file takes over
            for (PackFiles.Cat c : w.loaded) {
                Map<String, Object> t = new LinkedHashMap<>(Json.obj(w.root(c.path).get("templates")));
                boolean hit = t.keySet().removeIf(k -> k.equalsIgnoreCase(out));
                if (hit) w.set(c.path, "templates", t.isEmpty() ? null : t);
            }
        } else {
            if (path == null) path = TEMPLATES_FILE;
            Map<String, Object> t = new LinkedHashMap<>(Json.obj(w.root(path).get("templates")));
            String existing = null;
            for (String k : t.keySet()) if (k.equalsIgnoreCase(out)) existing = k;
            Map<String, Object> rebuilt = new LinkedHashMap<>();
            for (Map.Entry<String, Object> e : t.entrySet()) rebuilt.put(e.getKey().equals(existing) ? out : e.getKey(), e.getKey().equals(existing) ? lines : e.getValue());
            if (existing == null) rebuilt.put(out, lines);
            w.set(path, "templates", rebuilt);
        }
        w.writeAll(b);
        if (b.touched.isEmpty()) throw new PackStore.Fail("whathitme.pack.err.nochange");
        return "whathitme.pack.templatesaved";
    }
}
