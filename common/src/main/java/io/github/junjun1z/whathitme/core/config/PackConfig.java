package io.github.junjun1z.whathitme.core.config;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.junjun1z.whathitme.core.Platform;
import io.github.junjun1z.whathitme.core.data.Json;
import io.github.junjun1z.whathitme.core.rules.Rule;

/**
 * Modpack definitions in config/whathitme/pack/ (What Hit Me? 2.0 format). Every .json file (recursively, by its "order"
 * number, then in alphabetical path order; "enabled": false skips a file) is read and merged. Top-level keys:
 *
 * <pre>
 * {
 *   "order": 0, "enabled": true, "memo": "note about this file",
 *   "rules": [
 *     { "match": "*@twilightforest:lich",                       // match key (damage id, @entity, @item:, @dim:, wildcards)
 *       "if": ["advancement:..."], "any": [...], "unless": [...], // optional conditions of the player
 *       "then": { "name": "...", "hint": "...", "deathMessage": "...", "ignore": true,
 *                 "hide": ["damage_id", "attacker"],
 *                 "triggers": { "commands": ["say {player}"], "oncePerPlayer": false, "cooldownSeconds": 0 } },
 *       "else": { ... },                                         // only with conditions: used when they are not met
 *       "memo": "note", "enabled": true }
 *   ],
 *   "templates": { "hover": ["line", ...], ... },
 *   "settings": { "showDamageAmount": { "value": false, "locked": true } },
 *   "locks": { "commands": [...], "personal": [...], "templates": [...] },
 *   "disabledVariables": ["attacker_distance"]
 * }
 * </pre>
 *
 * Rules of all files form one list in load order. Priority is the list order only: per field the first rule from the top
 * whose key matches and whose active branch sets the field wins (fields can come from different rules); an empty field
 * falls through. Templates and settings of later files replace those of earlier files; lock lists add up.
 * The 1.3 keys (renameMap, hintMap, deathMessages, deathTriggers, defaultIgnoredDamageIds, lockedFeatures, rules with
 * actions at the top level) are not read: {@link PackLegacy} reports, converts or deletes them.
 */
public final class PackConfig {

    public static final PackConfig EMPTY = new PackConfig();

    public final List<String> files = new ArrayList<>();
    /** Files switched off with "enabled": false */
    public final List<String> disabled = new ArrayList<>();
    public final List<String> errors = new ArrayList<>();
    /** Templates of the outputs (later files override whole templates) */
    public final Map<String, io.github.junjun1z.whathitme.core.text.Template> templates = new LinkedHashMap<>();
    /** Rules of every file in load order (priority = list order) */
    public final List<Rule> rules = new ArrayList<>();
    /** Unknown template variables, settings and other problems ("file: ...") */
    public final List<String> warnings = new ArrayList<>();
    /** 1.3 keys found in the files (not read) */
    public final List<PackLegacy.Finding> legacy = new ArrayList<>();
    /** Settings, locks and switched-off variables */
    public PackSettings settings = PackSettings.EMPTY;
    private PackSettings.Builder settingsBuilder = new PackSettings.Builder();
    /** Parsed files {name, root}, kept to merge the script entries again without reading the files */
    private final List<Object[]> roots = new ArrayList<>();

    public boolean isLocked(String key) {
        return settings.isLocked(key);
    }

    /** Loads config/whathitme/pack/ (creating it with inert examples when missing). Never throws. */
    public static PackConfig load(File whmDir) {
        PackConfig c = new PackConfig();
        try {
            File dir = new File(whmDir, "pack");
            if (!dir.isDirectory()) createSamples(dir);
            else addNewSamples(dir);
            for (io.github.junjun1z.whathitme.core.pack.PackFiles.Cat cat : io.github.junjun1z.whathitme.core.pack.PackFiles.scan(dir)) {
                String name = cat.key();
                if (cat.root == null) {
                    c.errors.add(name + ": " + cat.error);
                    Platform.log.warn("What Hit Me? pack file " + name + " skipped: " + cat.error, null);
                    continue;
                }
                PackLegacy.Finding f = PackLegacy.inspect(cat.path, cat.root);
                if (f != null) c.legacy.add(f);
                if (!cat.enabled) {
                    c.disabled.add(name);
                    continue;
                }
                try {
                    c.merge(cat.root, name);
                    c.roots.add(new Object[] {name, cat.root});
                    c.files.add(name);
                } catch (Exception e) {
                    c.errors.add(name + ": " + e.getMessage());
                    Platform.log.warn("What Hit Me? pack file " + name + " skipped: " + e.getMessage(), null);
                }
            }
        } catch (Throwable t) {
            Platform.log.warn("Could not read the What Hit Me? pack folder", t);
        }
        c.mergeRuntime();
        return c;
    }

    /** The pack files merged again with the current script entries (an extra source after the files) */
    public PackConfig withRuntime() {
        PackConfig c = new PackConfig();
        for (Object[] r : roots) {
            try {
                c.merge(r[1], (String) r[0]);
            } catch (Exception e) {
                c.errors.add(r[0] + ": " + e.getMessage());
            }
        }
        c.roots.addAll(roots);
        c.files.addAll(files);
        c.disabled.addAll(disabled);
        c.errors.addAll(errors);
        c.legacy.addAll(legacy);
        c.mergeRuntime();
        return c;
    }

    /** Entries scripts added through the API ("script:&lt;owner&gt;"); never part of {@link #files} */
    private void mergeRuntime() {
        try {
            for (Object[] r : io.github.junjun1z.whathitme.core.script.ScriptRegistry.packRoots()) {
                try {
                    merge(r[1], (String) r[0]);
                } catch (Exception e) {
                    errors.add(r[0] + ": " + e.getMessage());
                }
            }
        } catch (Throwable t) {
            Platform.log.warn("Could not merge the What Hit Me? script entries", t);
        }
        settings = settingsBuilder.build();
        offVariableWarnings();
    }

    /** Templates and rule texts that use a variable the pack switched off (it renders empty) */
    private void offVariableWarnings() {
        if (settings.disabledVariables().isEmpty()) return;
        java.util.Set<String> used = new java.util.LinkedHashSet<>();
        List<String> texts = new ArrayList<>();
        for (io.github.junjun1z.whathitme.core.text.Template t : templates.values()) texts.addAll(t.lines);
        for (Rule r : rules) {
            for (Rule.Branch b : new Rule.Branch[] {r.then, r.otherwise}) {
                if (b.name != null) texts.add(b.name);
                if (b.hint != null) texts.add(b.hint);
                if (b.deathMessage != null) texts.add(b.deathMessage);
                if (b.triggers != null) texts.addAll(b.triggers.commands);
            }
        }
        for (String l : texts) {
            for (io.github.junjun1z.whathitme.core.text.Template.Placeholder p : io.github.junjun1z.whathitme.core.text.Template.placeholders(l)) {
                if (settings.variableOff(p.name)) used.add(p.name);
            }
        }
        for (String u : used) warnings.add("the switched-off variable {" + u + "} is used in templates or rules (it renders empty)");
    }

    /** Sections and the JSON type they need ("list", "object") */
    private static final String[][] SECTION_TYPES = {{"rules", "list"}, {"templates", "object"}, {"settings", "object"}, {"locks", "object"},
        {"disabledVariables", "list"}};

    /** Wrong section types are skipped with a warning; a single object becomes a one-element list */
    private static Map<String, Object> checkTypes(Map<String, Object> in, String file, List<String> warnings) {
        Map<String, Object> o = new LinkedHashMap<>(in);
        Object ord = o.get("order");
        if (ord != null && !(ord instanceof Number)) warnings.add(file + ": \"order\" must be a number (read as 0)");
        for (String[] st : SECTION_TYPES) {
            Object v = o.get(st[0]);
            if (v == null) continue;
            boolean list = "list".equals(st[1]);
            if (list ? v instanceof List : v instanceof Map) continue;
            if (list && (v instanceof String || v instanceof Map && st[0].equals("rules"))) {
                warnings.add(file + ": " + st[0] + " should be a list [ ... ] (read as one entry)");
                o.put(st[0], new ArrayList<Object>(java.util.Collections.singletonList(v)));
                continue;
            }
            warnings.add(file + ": " + st[0] + " is ignored: expected " + (list ? "a list [ ... ]" : "an object { ... }"));
            o.remove(st[0]);
        }
        return o;
    }

    void merge(Object root, String file) {
        Map<String, Object> o = checkTypes(Json.obj(root), file, warnings);
        int n = 0;
        for (Object v : Json.list(o.get("rules"))) {
            n++;
            if (!(v instanceof Map)) {
                warnings.add(file + ": rules #" + n + " is not an object");
                continue;
            }
            // 1.3 shape (actions at the top level): not read, reported by PackLegacy
            if (Rule.isOldShape(v)) continue;
            Rule r = Rule.read(Json.obj(v), file + " #" + n, rules.size(), warnings);
            if (r == null) continue;
            rules.add(r);
            List<String> texts = new ArrayList<>();
            for (Rule.Branch b : new Rule.Branch[] {r.then, r.otherwise}) {
                if (b.name != null) texts.add(b.name);
                if (b.hint != null) texts.add(b.hint);
                if (b.deathMessage != null) texts.add(b.deathMessage);
            }
            for (String u : io.github.junjun1z.whathitme.core.text.Template.unknown(texts)) warnings.add(file + " #" + n + ": rule \"" + r.match + "\": unknown variable {" + u + "}");
        }
        Templates.readSection(o.get("templates"), file, templates, warnings);
        settingsBuilder.read(o, file, WhmConfig.packSettingKeys(), warnings);
    }

    private static final String[][] SAMPLES = {
        {"rules/_example.json", "{\n"
            + "  // Rules: one list, read from the top. For every field (name, hint, deathMessage, triggers, ignore, hide) the FIRST rule\n"
            + "  // whose match key fits and whose branch sets that field wins; an empty field falls through to the next rule.\n"
            + "  // match: damage id, @entity_id, @item:modid:item_id, @dim:dimension_id (any order, * wildcards).\n"
            + "  // Conditions (optional): if = all of these, any = at least one, unless = none of these.\n"
            + "  //   advancement:<id>  tag:<scoreboard tag>  score:<objective>>=<n>  stage:<Game Stages stage>  ftbquests:<id>  bq:<id>\n"
            + "  //   heracles:<id>  script:<name>   (\"!\" in front negates)\n"
            + "  // then: the actions (with conditions: used when they are met). else: used when they are not met.\n"
            + "  //   name / hint / deathMessage: text, template variables, & colors, lang:keys\n"
            + "  //   ignore: true (not shown, not counted)   hide: damage_id, attacker, mod, weapon, death_message, tip, properties,\n"
            + "  //   environment, owner, distance, position (shown as ???)\n"
            + "  //   triggers: { \"commands\": [\"say {player} died\"], \"oncePerPlayer\": false, \"cooldownSeconds\": 0 }\n"
            + "  // memo: a note. Check with /whm test <damage_id> [entity] --as <player> --assume <condition>. In game: /whm pack.\n"
            + "  \"rules\": [\n"
            + "    // { \"match\": \"minecraft:lava @dim:minecraft:the_nether\", \"then\": { \"hint\": \"Carry Fire Resistance potions in the Nether.\" } },\n"
            + "    // { \"match\": \"*@twilightforest:lich\", \"unless\": [\"advancement:twilightforest:progress_lich\"],\n"
            + "    //   \"then\": { \"name\": \"&k???\", \"hide\": [\"attacker\", \"mod\", \"weapon\", \"death_message\"] },\n"
            + "    //   \"else\": { \"deathMessage\": \"{player} was outsmarted by the Lich\" } }\n"
            + "  ]\n"
            + "}\n"},
        {"settings/_example.json", "{\n"
            + "  // Settings of the modpack. Per setting: \"value\" (the default for players) and \"locked\": true (forced, players cannot change it).\n"
            + "  // Keys: every key of whathitme-common.cfg and whathitme-client.cfg (e.g. showDamageAmount, historySize, anchorPoint).\n"
            + "  // \"command.<name>\": who may use a command: \"all\", \"op\" (operators only) or \"none\" (nobody). Commands: history, last,\n"
            + "  //   snapshot, effects, stats, search, togglechat, template, config (all by default), inspect, test (op or none, op by default).\n"
            + "  //   /whm pack and /whm reload are always operators only.\n"
            + "  // locks.personal: renames, hints, ignore, templates (personal entries of players are not used).\n"
            + "  // locks.templates: hover, line, summary, alert, copy (players cannot change these outputs).\n"
            + "  // disabledVariables: template variables that render empty everywhere, e.g. \"attacker_distance\".\n"
            + "  // Unlock conditions (display switches and \"command.<name>\" rows; same conditions as rules, checked per player):\n"
            + "  //   \"if\" / \"any\" / \"unless\", the value / lock when met, \"else\" when not met, \"message\" in chat when they become met.\n"
            + "  \"settings\": {\n"
            + "    // \"showInternalDamageId\": { \"value\": false, \"locked\": true },\n"
            + "    // \"showMitigationDetails\": { \"if\": [\"stage:armor\"], \"value\": true, \"locked\": true, \"else\": { \"value\": false, \"locked\": true },\n"
            + "    //   \"message\": \"&aArmor details unlocked\" },\n"
            + "    // \"command.search\": \"op\",\n"
            + "    // \"command.stats\": { \"if\": [\"advancement:minecraft:story/mine_diamond\"], \"value\": \"all\", \"else\": { \"value\": \"none\" } }\n"
            + "  },\n"
            + "  \"locks\": { \"personal\": [], \"templates\": [] },\n"
            + "  \"disabledVariables\": []\n"
            + "}\n"},
        {"templates/_example.json", Templates.packSample()},
        {"custom/_example.json", "{\n"
            + "  // Any file may contain any of the keys rules, templates, settings, locks, disabledVariables.\n"
            + "  // Files are read by \"order\" (lower first, default 0), then in alphabetical path order. Rules of earlier files come first.\n"
            + "  // Optional: \"enabled\": false (skip this file), \"memo\": \"...\" (a note).\n"
            + "  // In game: /whm pack opens the pack editor (operators).\n"
            + "}\n"},
    };

    /** Samples added in 2.0 for pack folders created earlier (only when their folder does not exist yet) */
    private static void addNewSamples(File dir) {
        for (String[] s : SAMPLES) {
            if (!s[0].startsWith("settings/")) continue;
            File f = new File(dir, s[0]);
            File p = f.getParentFile();
            if (p == null || p.exists()) continue;
            try {
                p.mkdirs();
                Files.write(f.toPath(), s[1].getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) {
                Platform.log.warn("Could not write " + f, e);
            }
        }
    }

    private static void createSamples(File dir) throws IOException {
        for (String[] s : SAMPLES) {
            File f = new File(dir, s[0]);
            File p = f.getParentFile();
            if (p != null && !p.isDirectory()) p.mkdirs();
            if (!f.exists()) Files.write(f.toPath(), s[1].getBytes(StandardCharsets.UTF_8));
        }
    }
}
