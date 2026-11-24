package io.github.junjun1z.whathitme.core.config;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import io.github.junjun1z.whathitme.core.Platform;
import io.github.junjun1z.whathitme.core.data.Json;
import io.github.junjun1z.whathitme.core.data.MatchKey;
import io.github.junjun1z.whathitme.core.pack.PackFiles;
import io.github.junjun1z.whathitme.core.rules.Rule;
import io.github.junjun1z.whathitme.core.text.Template;

/**
 * Pack files in the What Hit Me? 1.3 format: detection (log / chat / pack editor banner), the one-shot conversion to the
 * 2.0 format (the only place where 1.3 keys are read) and the removal of the 1.3 entries. The pack editor (phase 2)
 * calls {@link #list}, {@link #convert} and {@link #delete}; both changes back the files up in .backup/ first.
 */
public final class PackLegacy {

    /** Top-level keys of 1.3 that 2.0 does not read */
    public static final List<String> OLD_KEYS = Collections.unmodifiableList(Arrays.asList("renameMap", "hintMap", "deathMessages", "deathTriggers",
        "defaultIgnoredDamageIds", "lockedFeatures"));
    /** Name used for rules of the 1.3 shape in a finding */
    public static final String OLD_RULES = "rules (1.3 shape)";
    /** Keys that describe the file, not its content */
    private static final List<String> META = Arrays.asList(PackFiles.ORDER, PackFiles.ENABLED, PackFiles.MEMO, PackFiles.ENTRY_MEMOS);

    /** One pack file with 1.3 entries */
    public static final class Finding {
        /** Path inside the pack folder ('/' separated) */
        public final String path;
        /** 1.3 keys found ({@link #OLD_RULES} for rules of the old shape) */
        public final List<String> keys;
        /** The file has nothing but 1.3 entries (and file metadata): deleting the 1.3 entries deletes the file */
        public final boolean onlyOld;

        Finding(String path, List<String> keys, boolean onlyOld) {
            this.path = path;
            this.keys = Collections.unmodifiableList(new ArrayList<>(keys));
            this.onlyOld = onlyOld;
        }

        @Override
        public String toString() {
            return path + ": " + String.join(", ", keys);
        }
    }

    /** Result of a conversion / deletion */
    public static final class Result {
        public final List<String> changed = new ArrayList<>();
        public final List<String> deleted = new ArrayList<>();
        public final List<String> errors = new ArrayList<>();
        /** Folder of the backup ("" = nothing written) */
        public String backup = "";
    }

    private PackLegacy() {}

    /** The 1.3 entries of one parsed file, null when it has none */
    public static Finding inspect(String path, Map<String, Object> root) {
        if (root == null) return null;
        List<String> keys = new ArrayList<>();
        for (String k : OLD_KEYS) if (root.containsKey(k)) keys.add(k);
        boolean oldRules = false;
        boolean newRules = false;
        for (Object r : rulesOf(root)) {
            if (Rule.isOldShape(r)) oldRules = true;
            else newRules = true;
        }
        if (oldRules) keys.add(OLD_RULES);
        if (keys.isEmpty()) return null;
        boolean only = !newRules;
        for (String k : root.keySet()) {
            if (OLD_KEYS.contains(k) || META.contains(k) || k.equals("rules")) continue;
            only = false;
        }
        return new Finding(path, keys, only);
    }

    private static List<Object> rulesOf(Map<String, Object> root) {
        Object v = root.get("rules");
        return v instanceof List ? Json.list(v) : v instanceof Map ? Collections.singletonList(v) : Collections.emptyList();
    }

    /** Every pack file with 1.3 entries (the confirmation screen and the banner list these) */
    public static List<Finding> list() {
        return list(PackFiles.dir());
    }

    public static List<Finding> list(File dir) {
        List<Finding> out = new ArrayList<>();
        for (PackFiles.Cat c : PackFiles.scan(dir)) {
            Finding f = inspect(c.path, c.root);
            if (f != null) out.add(f);
        }
        return out;
    }

    /** One English line per file for logs and chat: "rules/old.json: renameMap, hintMap" */
    public static List<String> describe(List<Finding> list) {
        List<String> out = new ArrayList<>();
        for (Finding f : list) out.add(f.toString());
        return out;
    }

    // ---------------------------------------------------------------- conversion

    /** Converts every file with 1.3 entries to the 2.0 format (rules / settings) */
    public static Result convert() {
        return convert(PackFiles.dir());
    }

    public static Result convert(File dir) {
        Result res = new Result();
        String stamp = stamp();
        for (PackFiles.Cat c : PackFiles.scan(dir)) {
            if (inspect(c.path, c.root) == null) continue;
            try {
                backup(dir, c, stamp, res);
                Map<String, Object> out = convertRoot(c.root);
                write(c.file, "// Converted from the What Hit Me? 1.3 format.\n" + Json.write(out));
                res.changed.add(c.path);
            } catch (Exception e) {
                res.errors.add(c.path + ": " + e.getMessage());
            }
        }
        return res;
    }

    /**
     * The 2.0 form of one 1.3 file. Order of the new rules: the 1.3 rules first (they won over the maps), then one rule per
     * match key of renameMap / hintMap / deathMessages / defaultIgnoredDamageIds (most specific key first, as 1.3 picked
     * the most specific key), then one rule per death trigger.
     */
    public static Map<String, Object> convertRoot(Map<String, Object> in) {
        Map<String, Object> out = new LinkedHashMap<>();
        List<Object> rules = new ArrayList<>();
        for (Map.Entry<String, Object> e : in.entrySet()) {
            if (OLD_KEYS.contains(e.getKey()) || e.getKey().equals("rules") || e.getKey().equals(PackFiles.ENTRY_MEMOS)) continue;
            out.put(e.getKey(), e.getValue());
        }
        for (Object r : rulesOf(in)) rules.add(Rule.isOldShape(r) ? convertRule(Json.obj(r)) : r);
        // one rule per key of the maps
        Map<String, Map<String, Object>> byKey = new LinkedHashMap<>();
        mapInto(in.get("renameMap"), byKey, Rule.NAME);
        mapInto(in.get("hintMap"), byKey, Rule.HINT);
        mapInto(in.get("deathMessages"), byKey, Rule.DEATH_MESSAGE);
        for (Object v : Json.list(in.get("defaultIgnoredDamageIds"))) {
            String k = Json.str(v, "").trim();
            if (!k.isEmpty()) then(byKey, k).put(Rule.IGNORE, true);
        }
        List<String> keys = new ArrayList<>(byKey.keySet());
        Collections.sort(keys, (a, b) -> {
            MatchKey ka = MatchKey.parse(a);
            MatchKey kb = MatchKey.parse(b);
            int c = Integer.compare(kb.specificity(), ka.specificity());
            return c != 0 ? c : Integer.compare(ka.wildcards(), kb.wildcards());
        });
        Map<String, Object> memos = Json.obj(in.get(PackFiles.ENTRY_MEMOS));
        for (String k : keys) {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("match", k);
            r.put("then", byKey.get(k));
            String memo = entryMemo(memos, k);
            if (!memo.isEmpty()) r.put("memo", memo);
            rules.add(r);
        }
        for (Object v : Json.list(in.get("deathTriggers"))) {
            Map<String, Object> t = Json.obj(v);
            String match = Json.str(t.get("match"), "").trim();
            String cmd = Json.str(t.get("command"), "").trim();
            if (match.isEmpty() || cmd.isEmpty()) continue;
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("match", match);
            copyConds(t, r);
            Map<String, Object> tr = new LinkedHashMap<>();
            tr.put("commands", new ArrayList<Object>(Collections.singletonList(cmd)));
            if (Json.bool(t.get("oncePerPlayer"), false)) tr.put("oncePerPlayer", true);
            if (Json.num(t.get("cooldownSeconds"), 0) > 0) tr.put("cooldownSeconds", t.get("cooldownSeconds"));
            Map<String, Object> th = new LinkedHashMap<>();
            th.put(Rule.TRIGGERS, tr);
            r.put("then", th);
            if (t.get("memo") != null) r.put("memo", t.get("memo"));
            rules.add(r);
        }
        if (!rules.isEmpty()) out.put("rules", rules);
        // lockedFeatures -> settings / locks
        List<Object> locked = Json.list(in.get("lockedFeatures"));
        if (!locked.isEmpty()) {
            Map<String, Object> settings = new LinkedHashMap<>(Json.obj(out.get("settings")));
            Map<String, Object> locks = new LinkedHashMap<>(Json.obj(out.get("locks")));
            List<Object> tpl = new ArrayList<>(Json.list(locks.get("templates")));
            for (Object o : locked) {
                String k = Json.str(o, "").trim();
                String low = k.toLowerCase(Locale.ROOT);
                if (low.equals("templates")) {
                    for (String t : Template.OUTPUTS) if (!tpl.contains(t)) tpl.add(t);
                } else if (low.startsWith("templates.")) {
                    if (!tpl.contains(low.substring(10))) tpl.add(low.substring(10));
                } else if (!k.isEmpty()) {
                    Map<String, Object> s = new LinkedHashMap<>(Json.obj(settings.get(k)));
                    s.put("locked", true);
                    settings.put(k, s);
                }
            }
            if (!tpl.isEmpty()) locks.put("templates", tpl);
            if (!settings.isEmpty()) out.put("settings", settings);
            if (!locks.isEmpty()) out.put("locks", locks);
        }
        return out;
    }

    private static String entryMemo(Map<String, Object> memos, String key) {
        for (String sec : new String[] {"renameMap", "hintMap", "deathMessages", "defaultIgnoredDamageIds"}) {
            String m = Json.str(Json.obj(memos.get(sec)).get(key), "");
            if (!m.isEmpty()) return m;
        }
        return "";
    }

    private static Map<String, Object> then(Map<String, Map<String, Object>> byKey, String key) {
        return byKey.computeIfAbsent(key, k -> new LinkedHashMap<String, Object>());
    }

    /** A 1.3 map (object, or list of "key = value") into one "then" per key; an empty hint becomes hide tip */
    private static void mapInto(Object v, Map<String, Map<String, Object>> byKey, String field) {
        Map<String, String> m = new LinkedHashMap<>();
        if (v instanceof Map) {
            for (Map.Entry<String, Object> e : Json.obj(v).entrySet()) {
                if (e.getValue() instanceof Map || e.getValue() instanceof List) continue;
                m.put(e.getKey().trim(), Json.str(e.getValue(), "").trim());
            }
        } else {
            for (Object o : Json.list(v)) {
                String s = Json.str(o, "");
                int eq = s.indexOf('=');
                if (eq > 0) m.put(s.substring(0, eq).trim(), s.substring(eq + 1).trim());
            }
        }
        for (Map.Entry<String, String> e : m.entrySet()) {
            if (e.getKey().isEmpty()) continue;
            if (e.getValue().isEmpty()) {
                if (field.equals(Rule.HINT)) addHide(then(byKey, e.getKey()), "tip");
                continue;
            }
            then(byKey, e.getKey()).put(field, e.getValue());
        }
    }

    @SuppressWarnings("unchecked")
    private static void addHide(Map<String, Object> branch, String name) {
        Object h = branch.get(Rule.HIDE);
        List<Object> l = h instanceof List ? (List<Object>) h : new ArrayList<>();
        if (!l.contains(name)) l.add(name);
        branch.put(Rule.HIDE, l);
    }

    private static void copyConds(Map<String, Object> from, Map<String, Object> to) {
        for (String k : new String[] {"if", "any", "unless"}) if (from.get(k) != null) to.put(k, from.get(k));
    }

    /** A 1.3 rule object in the 2.0 shape ("enforce" is dropped: hiding fields enforces in 2.0) */
    static Map<String, Object> convertRule(Map<String, Object> o) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("match", Json.str(o.get("match"), "*"));
        copyConds(o, r);
        Map<String, Object> th = new LinkedHashMap<>();
        if (o.containsKey("name") && !Json.str(o.get("name"), "").trim().isEmpty()) th.put(Rule.NAME, o.get("name"));
        if (o.containsKey("hint")) {
            String h = Json.str(o.get("hint"), "");
            if (h.trim().isEmpty()) addHide(th, "tip");
            else th.put(Rule.HINT, h);
        }
        Object hv = o.get("hide");
        for (Object x : hv instanceof String ? Collections.singletonList(hv) : Json.list(hv)) addHide(th, Json.str(x, ""));
        Object cv = o.containsKey("commands") ? o.get("commands") : o.get("command");
        List<Object> cmds = new ArrayList<>();
        for (Object c : cv instanceof String ? Collections.singletonList(cv) : Json.list(cv)) {
            String s = Json.str(c, "").trim();
            if (!s.isEmpty()) cmds.add(s);
        }
        if (!cmds.isEmpty()) {
            Map<String, Object> tr = new LinkedHashMap<>();
            tr.put("commands", cmds);
            if (Json.bool(o.get("oncePerPlayer"), false)) tr.put("oncePerPlayer", true);
            if (Json.num(o.get("cooldownSeconds"), 0) > 0) tr.put("cooldownSeconds", o.get("cooldownSeconds"));
            th.put(Rule.TRIGGERS, tr);
        }
        r.put("then", th);
        if (o.get("memo") != null) r.put("memo", o.get("memo"));
        if (o.get("enabled") != null) r.put("enabled", o.get("enabled"));
        return r;
    }

    // ---------------------------------------------------------------- deletion

    /** Deletes the 1.3 entries: files with nothing else are deleted, other files lose only the 1.3 keys / old rules */
    public static Result delete() {
        return delete(PackFiles.dir());
    }

    public static Result delete(File dir) {
        Result res = new Result();
        String stamp = stamp();
        for (PackFiles.Cat c : PackFiles.scan(dir)) {
            Finding f = inspect(c.path, c.root);
            if (f == null) continue;
            try {
                backup(dir, c, stamp, res);
                if (f.onlyOld) {
                    if (!c.file.delete()) throw new IOException("could not delete the file");
                    res.deleted.add(c.path);
                    continue;
                }
                Map<String, Object> out = new LinkedHashMap<>();
                for (Map.Entry<String, Object> e : c.root.entrySet()) {
                    if (OLD_KEYS.contains(e.getKey())) continue;
                    if (e.getKey().equals("rules")) {
                        List<Object> keep = new ArrayList<>();
                        for (Object r : rulesOf(c.root)) if (!Rule.isOldShape(r)) keep.add(r);
                        if (!keep.isEmpty()) out.put("rules", keep);
                        continue;
                    }
                    if (e.getKey().equals(PackFiles.ENTRY_MEMOS)) {
                        Map<String, Object> memos = new LinkedHashMap<>(Json.obj(e.getValue()));
                        for (String k : OLD_KEYS) memos.remove(k);
                        if (!memos.isEmpty()) out.put(e.getKey(), memos);
                        continue;
                    }
                    out.put(e.getKey(), e.getValue());
                }
                write(c.file, Json.write(out));
                res.changed.add(c.path);
            } catch (Exception e) {
                res.errors.add(c.path + ": " + e.getMessage());
            }
        }
        return res;
    }

    // ---------------------------------------------------------------- files

    private static String stamp() {
        return "legacy-" + new SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.ROOT).format(new Date());
    }

    private static void backup(File dir, PackFiles.Cat c, String stamp, Result res) throws IOException {
        File root = new File(new File(dir.getParentFile(), ".backup"), stamp);
        File bk = new File(root, "pack/" + c.path);
        File p = bk.getParentFile();
        if (p != null && !p.isDirectory()) p.mkdirs();
        Files.copy(c.file.toPath(), bk.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        res.backup = root.getAbsolutePath();
    }

    private static void write(File f, String text) throws IOException {
        Files.write(f.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    /** Log lines on load: one warning per file */
    public static void warnLog(List<Finding> list) {
        for (Finding f : list) {
            Platform.log.warn("What Hit Me? pack file " + f.path + " has What Hit Me? 1.3 entries that are not read in 2.0: " + String.join(", ", f.keys)
                + " (use /whm pack to convert or delete them)", null);
        }
    }
}
