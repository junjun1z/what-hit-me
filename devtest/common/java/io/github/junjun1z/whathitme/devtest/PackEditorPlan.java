package io.github.junjun1z.whathitme.devtest;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;

import io.github.junjun1z.whathitme.core.Platform;
import io.github.junjun1z.whathitme.core.Safe;
import io.github.junjun1z.whathitme.core.client.ClientCore;
import io.github.junjun1z.whathitme.core.client.PackEditor;
import io.github.junjun1z.whathitme.core.client.TemplateEditor;
import io.github.junjun1z.whathitme.core.client.TextField;
import io.github.junjun1z.whathitme.core.config.WhmConfig;
import io.github.junjun1z.whathitme.core.data.EditorLists;
import io.github.junjun1z.whathitme.core.pack.PackModel;
import io.github.junjun1z.whathitme.core.pack.PackStore;
import io.github.junjun1z.whmdriver.VanillaCommands;

/**
 * Single player checks of the 2.0 pack editor (/whm pack, DevPort.pack13()): categories, rules with then / else,
 * priority by list order, live list names, pickers with filters, Templates tab, Settings tab (values, locks, groups,
 * variables), 1.3 banner with convert / delete, personal mode; each change is checked in the JSON files and in game.
 */
final class PackEditorPlan {

    private final SelfTest t;
    private final DevPort p;
    private int before;

    private final boolean modern;
    /** Entity tags exist from 1.9; before that a score stands in */
    private final boolean tags;
    private final String vet;
    /** Versions whose registries list items (2.0 phase 2) */
    private final boolean itemList;

    PackEditorPlan(SelfTest t) {
        this.t = t;
        this.p = t.port;
        VanillaCommands v = VanillaCommands.of(p.mcVersion());
        this.modern = v.atLeast(1, 13, 0);
        this.tags = v.atLeast(1, 9, 0);
        this.vet = tags ? "tag:whmt_vet" : "score:whmt_vet>=1";
        String mc = p.mcVersion();
        this.itemList = mc.equals("1.12.2") || mc.startsWith("1.20") && !mc.startsWith("1.20.2") && !mc.startsWith("1.20.3") && !mc.startsWith("1.20.4")
            && !mc.startsWith("1.20.5") && !mc.startsWith("1.20.6") || mc.equals("1.21.1") || mc.equals("1.21");
    }

    private String tagCmd(boolean add) {
        if (!tags) return "/scoreboard players set @p whmt_vet " + (add ? 1 : 0);
        return modern ? "/tag @p " + (add ? "add" : "remove") + " whmt_vet" : "/scoreboard players tag @p " + (add ? "add" : "remove") + " whmt_vet";
    }

    private static File pack() {
        return new File(Platform.whmConfigDir(), "pack");
    }

    private static String read(String rel) {
        try {
            return new String(Files.readAllBytes(new File(pack(), rel).toPath()), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    private static void write(String rel, String text) {
        try {
            File f = new File(pack(), rel);
            f.getParentFile().mkdirs();
            Files.write(f.toPath(), text.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static PackEditor e() {
        return PackEditor.current;
    }

    /** Runs an editor action and waits for the server's answer (ok expected unless expectOk is false) */
    private void op(String name, Runnable action, boolean expectOk) {
        t.act(() -> {
            before = e() == null ? 0 : e().results();
            action.run();
        });
        t.waitFor(name + ": server answered", () -> e() != null && e().results() > before, 100);
        t.check(name + (expectOk ? ": ok" : ": refused"), () -> e().lastResult().startsWith(expectOk ? "ok" : "error"),
            (Supplier<?>) () -> e().lastResult() + " / " + e().status());
        t.sleep(4);
    }

    private void op(String name, Runnable action) {
        op(name, action, true);
    }

    private void shot(String name) {
        t.sleep(4);
        t.screenshot("whm_pack_" + name);
    }

    private void tab(String tab) {
        t.act(() -> e().selectTab(tab));
        t.sleep(2);
    }

    private void type(String field, String text) {
        t.act(() -> {
            e().field(field).text = text;
            e().field(field).cursor = text.length();
            e().field(field).anchor = text.length();
        });
    }

    private void newEntry() {
        tab("rules");
        t.act(() -> e().selectCategory("pe20/boss.json"));
        t.act(() -> e().newEntry());
        t.sleep(2);
    }

    private void selectRule(String match, String nameOrNull) {
        t.act(() -> {
            e().selectCategory("pe20/boss.json");
            for (PackModel.Ent en : e().entries()) {
                String s = io.github.junjun1z.whathitme.core.data.Json.write(en.value);
                String m = io.github.junjun1z.whathitme.core.data.Json.str(io.github.junjun1z.whathitme.core.data.Json.obj(en.value).get("match"), "");
                if (m.equals(match) && (nameOrNull == null || s.contains(nameOrNull))) {
                    e().selectEntry(en);
                    break;
                }
            }
        });
        t.sleep(2);
    }

    private static boolean kind(List<String[]> rows, String id, int bit) {
        for (String[] r : rows) if (r[0].equals(id)) return ((int) Double.parseDouble(r[3].isEmpty() ? "0" : r[3]) & bit) != 0;
        return false;
    }

    /** Files of an aborted pack editor / 1.2 / 1.3 test run (sp mode calls this before the world loads) */
    static void cleanFiles() {
        deleteTree(new File(pack(), "pe20"));
        deleteTree(new File(pack(), "old13"));
        new File(pack(), "settings/pack-settings.json").delete();
        new File(pack(), "templates/pack-templates.json").delete();
    }

    void plan() {
        t.killStrayMobs(); // slimes that appeared during the earlier sections
        t.act(() -> t.info("pack editor section (2.0)"));
        t.act(() -> {
            // leftovers of an aborted run; 1.3 sample files of an instance used with 1.3
            cleanFiles();
            for (io.github.junjun1z.whathitme.core.config.PackLegacy.Finding f : io.github.junjun1z.whathitme.core.config.PackLegacy.list()) {
                if (f.path.endsWith("/_example.json")) new File(pack(), f.path).delete();
            }
            WhmConfig.reloadCommon();
        });
        t.act(() -> p.say("/scoreboard objectives add whmt_vet dummy"));
        t.sleep(10);
        t.clearChat();
        t.act(() -> p.command("/whm pack"));
        t.waitFor("/whm pack opens the editor", p::packEditorOpen, 60);
        t.waitFor("editor loaded the server state", () -> e() != null && e().loaded() && e().model().hasLists, 100);
        t.check("pack mode for an operator in single player", () -> !e().personal() && e().canEditPack() && PackStore.editors() == 1, null);
        t.check("tabs rules / templates / settings", () -> Arrays.asList(e().tabs()).equals(Arrays.asList("rules", "templates", "settings")), null);
        t.check("2.0 samples are categories", () -> e().model().cat("rules/_example.json") != null && e().model().cat("settings/_example.json") != null,
            (Supplier<?>) () -> e().model().cats.size());
        t.check("no 1.3 files at start", () -> e().model().legacy.isEmpty(), (Supplier<?>) () -> e().model().legacy.size());
        t.check("helper lists: damage ids, mobs, condition prefixes", () -> !e().model().damage.isEmpty() && !e().model().mobs.isEmpty()
            && e().model().conds.containsKey("advancement") && e().model().conds.containsKey("tag"), null);
        if (itemList) {
            t.check("item list from the server", () -> e().model().items.size() > 100, (Supplier<?>) () -> e().model().items.size());
            t.check("item kinds: sword weapon, apple food, helmet armor", () -> kind(e().model().items, "minecraft:diamond_sword", EditorLists.ITEM_WEAPON)
                && kind(e().model().items, "minecraft:apple", EditorLists.ITEM_FOOD) && kind(e().model().items, "minecraft:diamond_helmet", EditorLists.ITEM_ARMOR), null);
            t.check("dimension list from the server", () -> {
                List<String> d = new java.util.ArrayList<>();
                for (String[] r : e().model().dims) d.add(r[0]);
                return d.contains("minecraft:overworld") && d.contains("minecraft:the_nether") && d.contains("minecraft:the_end");
            }, (Supplier<?>) () -> e().model().dims.size());
        }
        t.check("mob kinds: zombie hostile, wither boss, wolf neutral, pig passive", () -> kind(e().model().mobs, "minecraft:zombie", EditorLists.MOB_HOSTILE)
            && kind(e().model().mobs, "minecraft:wither", EditorLists.MOB_BOSS) && kind(e().model().mobs, "minecraft:wolf", EditorLists.MOB_NEUTRAL)
            && kind(e().model().mobs, "minecraft:pig", EditorLists.MOB_PASSIVE), null);
        t.check("damage ids carry properties (fire)", () -> {
            for (String[] r : e().model().damage) if (kind(e().model().damage, r[0], 1 << 3)) return true;
            return false;
        }, null);
        t.check("score values from the server", () -> e().model().conds.get("score").contains("whmt_vet"), (Supplier<?>) () -> e().model().conds.get("score"));
        shot("rules_start");
        // ---- folder and category through the tree buttons and dialogs
        t.act(() -> e().openTreeAction("dir.new"));
        t.sleep(2);
        op("create folder pe20", () -> {
            e().dialogType("pe20");
            e().dialogOk();
        });
        t.act(() -> e().selectNode("dir:pe20"));
        t.act(() -> e().openTreeAction("cat.new"));
        op("create category pe20/boss", () -> {
            e().dialogType("boss");
            e().dialogOk();
        });
        t.check("category file written", () -> new File(pack(), "pe20/boss.json").isFile() && e().model().cat("pe20/boss.json") != null, null);
        op("create category pe20/second", () -> e().createCategory("pe20", "second"));
        // ---- rule 1: name, tip, memo; the list shows the name while typing
        newEntry();
        type("key", "minecraft:lava");
        type("name", "&cWHMT-PE Lava");
        t.check("list name follows the typed key and name", () -> e().draftLabel().contains("minecraft:lava") && e().draftLabel().contains("WHMT-PE Lava"),
            (Supplier<?>) () -> e().draftLabel());
        type("hint", "WHMT-HINT swim up, a long tip that wraps to more than one line in the rule form so the field grows");
        type("memo", "memo of the lava rule");
        shot("rule_form");
        op("rule 1 saved (Done)", () -> e().done());
        t.check("rule 1 in the JSON file (then branch, memo)", () -> read("pe20/boss.json").contains("WHMT-PE Lava") && read("pe20/boss.json").contains("\"then\"")
            && read("pe20/boss.json").contains("memo of the lava rule"), (Supplier<?>) () -> read("pe20/boss.json"));
        t.check("pack reloaded at once", () -> "&cWHMT-PE Lava".equals(PackQ.name("minecraft:lava")), (Supplier<?>) () -> PackQ.names());
        t.waitFor("client got the new server info", () -> ClientCore.serverInfo != null && ClientCore.serverInfo.protocol >= 4, 60);
        t.cmd("/whm test minecraft:lava", "WHMT-PE Lava", 60);
        t.cmd("/whm test minecraft:lava", "WHMT-HINT swim up", 60);
        // ---- rule 2 with a condition: "met" hides, "not met" sets a death message
        newEntry();
        type("key", "minecraft:lava");
        t.act(() -> e().addCondition("unless", vet));
        type("name", "&kWHMT???");
        type("else.dm", "WHMT-DMPE {player} melted");
        t.act(() -> {
            e().setHide("then", "damage_id", true);
            e().addCommand("then", "say WHMT-TRIG {player}");
            e().setOnce(true);
        });
        t.check("rule with a condition shows two columns", () -> e().draftHasConditions(), null);
        shot("rule_then_else");
        t.act(() -> e().openConditionPicker());
        shot("dialog_condition");
        t.act(() -> e().dialogCancel());
        op("rule 2 saved", () -> e().done());
        t.check("rule 2 in the file (unless, then, else, triggers)", () -> read("pe20/boss.json").contains("\"unless\"") && read("pe20/boss.json").contains("\"else\"")
            && read("pe20/boss.json").contains("oncePerPlayer"), (Supplier<?>) () -> read("pe20/boss.json"));
        t.cmd("/whm test minecraft:lava", "WHMT-PE Lava", 60);
        t.check("rule 1 is first: its name wins", () -> !t.chatHas("WHMT???"), (Supplier<?>) t::chatText);
        t.check("triggers of rule 2 (rule 1 has none)", () -> t.chatHas("WHMT-TRIG"), (Supplier<?>) t::chatText);
        // ---- priority = list order: move rule 2 up
        selectRule("minecraft:lava", "WHMT???");
        op("rule 2 moved up", () -> e().moveEntry(-1));
        t.check("rule 2 first in the file", () -> read("pe20/boss.json").indexOf("WHMT???") < read("pe20/boss.json").indexOf("WHMT-PE Lava"), null);
        t.clearChat();
        t.cmd("/whm test minecraft:lava", "WHMT???", 60);
        t.check("name from rule 2, tip from rule 1 (fields from different rules)", () -> t.chatHas("WHMT-HINT") && t.chatHas("pe20/boss.json #1")
            && t.chatHas("pe20/boss.json #2"), (Supplier<?>) t::chatText);
        // preview: --assume the tag = "not met" branch
        selectRule("minecraft:lava", "WHMT???");
        t.act(() -> {
            e().setPreviewAs(p.playerName(), vet);
            e().runPreview();
        });
        t.waitFor("preview assuming the tag: name of rule 1, death message of rule 2", () -> String.join("\n", e().previewLines()).contains("WHMT-PE Lava")
            && String.join("\n", e().previewLines()).contains("WHMT-DMPE"), 60);
        t.check("preview names the rule of each field", () -> String.join("\n", e().previewLines()).contains("pe20/boss.json #"), (Supplier<?>) () -> e().previewLines());
        t.act(() -> e().scrollForm(10000));
        shot("rule_preview");
        t.act(() -> e().scrollForm(0));
        t.act(() -> {
            e().setPreviewAs(p.playerName(), "");
            e().runPreview();
        });
        t.waitFor("preview without the tag shows the rule 2 name", () -> String.join("\n", e().previewLines()).contains("WHMT???"), 60);
        t.act(() -> p.say(tagCmd(true)));
        t.sleep(10);
        t.clearChat();
        t.cmd("/whm test minecraft:lava", "WHMT-DMPE", 60);
        t.check("with the tag: rule 1 name", () -> t.chatHas("WHMT-PE Lava"), (Supplier<?>) t::chatText);
        t.act(() -> p.say(tagCmd(false)));
        t.sleep(5);
        // ---- ignore
        newEntry();
        type("key", "minecraft:cactus");
        t.act(() -> e().setIgnore("then", 1));
        op("ignore rule saved", () -> e().done());
        t.check("ignore in the file and the pack", () -> read("pe20/boss.json").contains("\"ignore\": true") && PackQ.ignored("minecraft:cactus"),
            (Supplier<?>) () -> read("pe20/boss.json"));
        t.cmd("/whm test minecraft:cactus", "Ignored by a rule", 60);
        // ---- pickers with filters
        newEntry();
        t.act(() -> e().openKeyBuilder());
        t.act(() -> e().keyBuilderShow(1, "", 0));
        t.check("mob picker, boss filter: wither, no pig", () -> e().keyBuilderRows().contains("minecraft:wither") && !e().keyBuilderRows().contains("minecraft:pig"),
            (Supplier<?>) () -> e().keyBuilderRows());
        shot("picker_mobs_boss");
        t.act(() -> e().keyBuilderShow(0, "", 0));
        t.check("damage picker, fire filter", () -> !e().keyBuilderRows().isEmpty() && !e().keyBuilderRows().contains("minecraft:fall"), (Supplier<?>) () -> e().keyBuilderRows());
        shot("picker_damage_fire");
        // "*" after a long pick: the field's cursor was left past the end (StringIndexOutOfBounds in fitScroll)
        final int[] errs = new int[1];
        t.act(() -> {
            errs[0] = Safe.count("pack editor");
            e().keyBuilderShow(1, "", -1);
            e().keyBuilderPick("minecraft:wither_skeleton");
        });
        t.sleep(3);
        t.act(() -> e().press("kb.any"));
        t.sleep(3);
        t.check("'*' after a long mob pick draws without errors", () -> "*".equals(e().keyBuilderPart().text) && Safe.count("pack editor") == errs[0],
            (Supplier<?>) () -> e().keyBuilderPart().text + " errors " + (Safe.count("pack editor") - errs[0]));
        // text assigned directly (shorter, cursor and selection at the old end): drawing clamps them
        t.act(() -> {
            TextField f = e().keyBuilderPart();
            f.setText("minecraft:a_very_long_mob_id_that_scrolls_the_field_far_to_the_right");
            f.anchor = 0;
            f.text = "x";
        });
        t.sleep(3);
        t.check("short text over a long one draws without errors", () -> Safe.count("pack editor") == errs[0] && e().keyBuilderPart().cursor <= 1,
            (Supplier<?>) () -> "errors " + (Safe.count("pack editor") - errs[0]));
        t.act(() -> e().keyBuilderPart().setText(""));
        if (itemList) {
            t.act(() -> e().keyBuilderShow(2, "", 0));
            t.check("item picker, weapon filter: sword, no apple", () -> e().keyBuilderRows().contains("minecraft:diamond_sword") && !e().keyBuilderRows().contains("minecraft:apple"),
                (Supplier<?>) () -> e().keyBuilderRows().size());
            shot("picker_items_weapon");
            t.act(() -> e().keyBuilderShow(2, "Minecraft", 3));
            t.check("item picker, mod Minecraft + food: apple", () -> e().keyBuilderRows().contains("minecraft:apple") && !e().keyBuilderRows().contains("minecraft:diamond_sword"),
                (Supplier<?>) () -> e().keyBuilderRows().size());
            t.act(() -> e().keyBuilderShow(3, "", -1));
            t.check("dimension picker lists the nether", () -> e().keyBuilderRows().contains("minecraft:the_nether"), (Supplier<?>) () -> e().keyBuilderRows());
            shot("picker_dims");
            t.act(() -> {
                e().keyBuilderShow(2, "", -1);
                e().keyBuilderPick("minecraft:diamond_sword");
                e().keyBuilderShow(3, "", -1);
                e().keyBuilderPick("minecraft:the_nether");
                e().keyBuilderShow(1, "", -1);
                e().keyBuilderPick("minecraft:zombie");
                e().dialogOk();
            });
            t.check("picked key in the form and in the list name", () -> e().field("key").text.equals("*@minecraft:zombie @item:minecraft:diamond_sword @dim:minecraft:the_nether")
                && e().draftLabel().contains("@item:minecraft:diamond_sword"), (Supplier<?>) () -> e().field("key").text + " / " + e().draftLabel());
        } else {
            t.act(() -> e().dialogCancel());
        }
        t.act(() -> e().revert());
        // ---- Templates tab
        tab("templates");
        shot("templates_tab");
        t.act(() -> e().editTemplate("summary"));
        t.sleep(3);
        t.check("template editor opened for the pack default", () -> e().child() != null, null);
        t.act(() -> e().child().field(0).text = "&6WHMT-TPL {killing_blow}");
        shot("template_child");
        op("template editor Done saves the pack default", () -> e().child().done());
        t.check("template in the pack file", () -> read("templates/pack-templates.json").contains("WHMT-TPL") && WhmConfig.pack.templates.containsKey("summary"),
            (Supplier<?>) () -> read("templates/pack-templates.json"));
        op("summary output locked", () -> e().setLock("templates", "summary", true));
        t.check("output lock in the pack", () -> WhmConfig.pack.settings.templateLocked("summary"), null);
        t.waitFor("client knows the output lock", () -> ClientCore.locked("templates.summary"), 60);
        shot("templates_locked");
        op("summary output unlocked", () -> e().setLock("templates", "summary", false));
        op("summary pack default reset", () -> e().setPackTemplate("summary", null));
        t.check("pack default removed", () -> !WhmConfig.pack.templates.containsKey("summary") && !read("templates/pack-templates.json").contains("WHMT-TPL"), null);
        // ---- Settings tab
        tab("settings");
        shot("settings_tab");
        op("historySize pack value 61", () -> e().setSettingValue("historySize", "61"));
        t.check("pack value stored", () -> WhmConfig.pack.settings.value("historySize") != null && "61".equals(WhmConfig.pack.settings.value("historySize").value)
            && read("settings/pack-settings.json").contains("historySize"), (Supplier<?>) () -> read("settings/pack-settings.json"));
        op("historySize locked", () -> e().setSettingLock("historySize", true));
        t.check("locked value in effect on the server", () -> WhmConfig.pack.settings.settingLocked("historySize") && WhmConfig.common.historySize == 61,
            (Supplier<?>) () -> WhmConfig.common.historySize);
        op("invalid value refused", () -> e().setSettingValue("historySize", "abc"), false);
        op("showTimestamp off and locked", () -> e().sendSettings(Arrays.asList(
            mapOf("kind", "setting", "key", "showTimestamp", "value", "false"), mapOf("kind", "setting", "key", "showTimestamp", "locked", true))));
        t.waitFor("client knows the setting lock", () -> ClientCore.locked("showTimestamp"), 60);
        // ---- spec 8: unlock conditions (display switch + command lock), decided per player by the server
        op("showMitigationDetails with an unlock condition", () -> e().setSettingCondition("showMitigationDetails", mapOf("if", Arrays.asList(vet), "value", true,
            "locked", true, "else", mapOf("value", false, "locked", true), "message", "&aWHMT-UNLOCK armor details")));
        op("stats locked until the condition", () -> e().setSettingCondition("command.stats", mapOf("if", Arrays.asList(vet), "value", "all", "else", mapOf("value", "none"))));
        t.check("conditions in the pack file", () -> read("settings/pack-settings.json").contains("WHMT-UNLOCK") && read("settings/pack-settings.json").contains("command.stats")
            && WhmConfig.pack.settings.condition("command.stats") != null, (Supplier<?>) () -> read("settings/pack-settings.json"));
        t.waitFor("not met: the client gets the switch off and locked", () -> ClientCore.locked("showMitigationDetails")
            && WhmConfig.settings().value("showMitigationDetails") != null && "false".equals(WhmConfig.settings().value("showMitigationDetails").value), 60);
        t.waitFor("not met: stats locked for the client", () -> WhmConfig.settings().commandLocked("stats"), 60);
        t.act(() -> e().openSettingCondition("showMitigationDetails"));
        shot("settings_condition_dialog");
        t.act(() -> e().dialogCancel());
        t.act(() -> {
            if (!e().groupOpen("commands")) e().toggleGroup("commands");
        });
        shot("settings_conditional_rows");
        t.act(p::closeScreen);
        t.sleep(5);
        t.clearChat();
        t.cmd("/whm stats", "turned off by the modpack", 60);
        t.act(() -> p.say(tagCmd(true)));
        t.waitFor("met: unlock message in chat", () -> t.chatHas("WHMT-UNLOCK armor details"), 300);
        t.waitFor("met: the client gets the switch on", () -> "true".equals(WhmConfig.settings().value("showMitigationDetails").value)
            && !WhmConfig.settings().commandLocked("stats"), 300);
        t.clearChat();
        t.act(() -> p.command("/whm stats"));
        t.sleep(40);
        t.check("met: /whm stats works", () -> !t.chatHas("turned off by the modpack"), (Supplier<?>) t::chatText);
        t.act(() -> p.say(tagCmd(false)));
        t.waitFor("not met again: locked again", () -> WhmConfig.settings().commandLocked("stats")
            && "false".equals(WhmConfig.settings().value("showMitigationDetails").value), 300);
        t.act(() -> p.command("/whm pack"));
        t.waitFor("editor open again (conditions)", () -> p.packEditorOpen() && e() != null && e().loaded(), 60);
        tab("settings");
        op("conditions removed (stats)", () -> e().setSettingCondition("command.stats", null));
        op("conditions removed (showMitigationDetails)", () -> e().setSettingCondition("showMitigationDetails", null));
        t.check("no conditions left", () -> WhmConfig.pack.settings.condition("command.stats") == null
            && WhmConfig.pack.settings.condition("showMitigationDetails") == null, (Supplier<?>) () -> read("settings/pack-settings.json"));
        // a number typed in the row and confirmed with Enter
        t.act(() -> {
            if (e().groupOpen("display")) e().toggleGroup("display");
            if (!e().groupOpen("tracking")) e().toggleGroup("tracking");
            e().scrollSettingsTo("maxSnapshots");
        });
        t.sleep(3);
        op("maxSnapshots typed in its row", () -> {
            e().press("sval:maxSnapshots");
            e().settingField("maxSnapshots").text = "7";
            e().key(TemplateEditor.K_ENTER, false, false);
        });
        t.check("typed value stored", () -> WhmConfig.pack.settings.value("maxSnapshots") != null && "7".equals(WhmConfig.pack.settings.value("maxSnapshots").value),
            (Supplier<?>) () -> read("settings/pack-settings.json"));
        shot("settings_tracking");
        op("stats command: nobody", () -> e().setCommandAccess("stats", "none"));
        t.check("command access in the pack", () -> WhmConfig.pack.settings.commandLocked("stats")
            && read("settings/pack-settings.json").contains("\"command.stats\": \"none\""), (Supplier<?>) () -> read("settings/pack-settings.json"));
        t.sleep(10);
        t.act(p::closeScreen);
        t.sleep(5);
        t.cmd("/whm stats", "turned off by the modpack", 60);
        t.act(() -> p.command("/whm pack"));
        t.waitFor("editor open again", () -> p.packEditorOpen() && e() != null && e().loaded(), 60);
        tab("settings");
        op("search command: operators only", () -> e().setCommandAccess("search", "op"));
        t.check("search op only", () -> "op".equals(WhmConfig.pack.settings.access("search")), (Supplier<?>) () -> read("settings/pack-settings.json"));
        t.check("pack and reload stay operator only", () -> "op".equals(WhmConfig.pack.settings.access("pack")) && "op".equals(WhmConfig.pack.settings.access("reload")), null);
        t.act(() -> {
            if (e().groupOpen("tracking")) e().toggleGroup("tracking");
            if (!e().groupOpen("commands")) e().toggleGroup("commands");
        });
        shot("settings_commands");
        op("stats back to the default", () -> e().setCommandAccess("stats", null));
        op("search back to everyone", () -> e().setCommandAccess("search", "all"));
        t.check("no command access set", () -> WhmConfig.pack.settings.commandAccess().isEmpty() && !read("settings/pack-settings.json").contains("command."),
            (Supplier<?>) () -> read("settings/pack-settings.json"));
        op("variable attacker_distance off", () -> e().setVariableOff("attacker_distance", true));
        t.check("variable off in the pack", () -> WhmConfig.pack.settings.variableOff("attacker_distance"), null);
        t.waitFor("client knows the variable is off", () -> WhmConfig.variableOff("attacker_distance"), 60);
        t.act(() -> {
            if (e().groupOpen("commands")) e().toggleGroup("commands");
            if (!e().groupOpen("templates")) e().toggleGroup("templates");
        });
        shot("settings_templates");
        op("variable on again", () -> e().setVariableOff("attacker_distance", false));
        op("undo the last change", () -> e().undo());
        t.check("undo switched the variable off again", () -> WhmConfig.pack.settings.variableOff("attacker_distance"), null);
        op("personal renames locked", () -> e().setLock("personal", "renames", true));
        t.waitFor("client knows the personal lock", () -> ClientCore.personalLocked("renames"), 60);
        // ---- personal mode (renames locked)
        t.act(() -> e().switchMode(true));
        t.waitFor("personal mode loaded", () -> e().personal() && e().loaded(), 40);
        t.check("personal mode has one tab", () -> e().tabs().length == 1, null);
        t.act(() -> e().newEntry());
        type("key", "minecraft:cactus");
        type("hint", "WHMT-PERSONAL tip");
        t.sleep(3);
        t.check("locked personal name field is read-only", () -> !e().field("name").editable, null);
        shot("personal_locked");
        t.act(() -> e().setIgnore("then", 1));
        op("personal entry saved", () -> e().done());
        t.check("personal tip and ignore in whathitme-client.cfg", () -> WhmConfig.client.hintMap.containsKey("minecraft:cactus")
            && WhmConfig.client.ignoredDamageIds.contains("minecraft:cactus"), (Supplier<?>) () -> WhmConfig.client.hintMap + " " + WhmConfig.client.ignoredDamageIds);
        op("personal undo", () -> e().undo());
        t.check("personal entry removed by undo", () -> !WhmConfig.client.hintMap.containsKey("minecraft:cactus"), null);
        t.act(() -> e().switchMode(false));
        t.waitFor("pack mode again", () -> !e().personal() && e().loaded(), 40);
        op("personal renames unlocked", () -> e().setLock("personal", "renames", false));
        t.act(() -> e().switchMode(true));
        t.waitFor("personal mode loaded again", () -> e().personal() && e().loaded(), 40);
        t.act(() -> e().newEntry());
        type("key", "minecraft:cactus");
        type("name", "WHMT-PERSONAL Cactus");
        op("personal name saved", () -> e().done());
        t.check("personal name in whathitme-client.cfg", () -> WhmConfig.client.renameMap.containsKey("minecraft:cactus"), (Supplier<?>) () -> WhmConfig.client.renameMap);
        shot("personal");
        op("personal entry deleted", () -> e().deleteEntry());
        t.check("personal name removed", () -> !WhmConfig.client.renameMap.containsKey("minecraft:cactus"), null);
        t.act(() -> e().switchMode(false));
        t.waitFor("pack mode again", () -> !e().personal() && e().loaded(), 40);
        // ---- 1.3 files: banner, convert, delete
        t.act(() -> {
            write("old13/old.json", "{ \"renameMap\": { \"minecraft:anvil\": \"WHMT-OLD Anvil\" }, \"hintMap\": { \"minecraft:anvil\": \"WHMT-OLD tip\" },"
                + " \"deathTriggers\": [ { \"match\": \"minecraft:anvil\", \"command\": \"say old\" } ] }");
            write("old13/mixed.json", "{ \"rules\": [ { \"match\": \"minecraft:drown\", \"then\": { \"name\": \"WHMT-NEW Drown\" } } ], \"hintMap\": { \"minecraft:drown\": \"old\" } }");
        });
        t.cmd("/whm reload", "reloaded", 60);
        t.waitFor("banner lists the two 1.3 files", () -> e() != null && e().model().legacy.size() == 2, 60);
        t.check("1.3 keys are not read", () -> PackQ.name("minecraft:anvil") == null && "WHMT-NEW Drown".equals(PackQ.name("minecraft:drown")), (Supplier<?>) () -> PackQ.names());
        tab("rules");
        shot("legacy_banner");
        t.act(() -> e().openLegacyDelete());
        shot("legacy_delete_confirm");
        t.act(() -> e().dialogCancel());
        t.act(() -> e().openLegacyConvert());
        shot("legacy_convert_confirm");
        op("convert to 2.0", () -> e().dialogOk());
        t.waitFor("no 1.3 files after the conversion", () -> e().model().legacy.isEmpty(), 60);
        t.check("converted keys are read", () -> "WHMT-OLD Anvil".equals(PackQ.name("minecraft:anvil")) && read("old13/old.json").contains("\"rules\"")
            && !read("old13/old.json").contains("renameMap"), (Supplier<?>) () -> read("old13/old.json"));
        t.check("backup of the converted files", () -> backupHas("old13/old.json"), null);
        t.act(() -> {
            write("old13/old.json", "{ \"renameMap\": { \"minecraft:anvil\": \"WHMT-OLD Anvil\" } }");
            write("old13/mixed.json", "{ \"rules\": [ { \"match\": \"minecraft:drown\", \"then\": { \"name\": \"WHMT-NEW Drown\" } } ], \"hintMap\": { \"minecraft:drown\": \"old\" } }");
        });
        t.cmd("/whm reload", "reloaded", 60);
        t.waitFor("banner back", () -> e().model().legacy.size() == 2, 60);
        t.act(() -> e().openLegacyDelete());
        op("delete 1.3 entries", () -> e().dialogOk());
        t.waitFor("no 1.3 files after the deletion", () -> e().model().legacy.isEmpty(), 60);
        t.check("file with only 1.3 keys deleted, mixed file keeps its rules", () -> !new File(pack(), "old13/old.json").exists()
            && read("old13/mixed.json").contains("WHMT-NEW Drown") && !read("old13/mixed.json").contains("hintMap"), (Supplier<?>) () -> read("old13/mixed.json"));
        shot("legacy_done");
        // ---- move a rule to another category, category order, on / off, memo + undo
        selectRule("minecraft:cactus", null);
        op("ignore rule moved to pe20/second", () -> e().transferEntry("pe20/second.json"));
        t.check("rule moved in the files", () -> read("pe20/second.json").contains("minecraft:cactus") && !read("pe20/boss.json").contains("minecraft:cactus"), null);
        t.act(() -> e().selectCategory("pe20/second.json"));
        op("second moved up", () -> e().moveSelected(-1));
        t.check("load order: second before boss", () -> WhmConfig.pack.files.indexOf("pe20/second.json") >= 0
            && WhmConfig.pack.files.indexOf("pe20/second.json") < WhmConfig.pack.files.indexOf("pe20/boss.json"), (Supplier<?>) () -> WhmConfig.pack.files);
        op("boss switched off", () -> e().setEnabled("pe20/boss.json", false));
        t.check("disabled category not loaded", () -> PackQ.name("minecraft:lava") == null && read("pe20/boss.json").contains("\"enabled\": false"), null);
        op("boss switched on", () -> e().setEnabled("pe20/boss.json", true));
        op("category memo", () -> e().setCategoryMemo("pe20/boss.json", "Boss category memo"));
        op("undo", () -> e().undo());
        t.check("undo removed the memo", () -> !read("pe20/boss.json").contains("Boss category memo"), null);
        op("path traversal refused", () -> e().createCategory("", "../evil"), false);
        t.check("nothing written outside", () -> !new File(Platform.whmConfigDir(), "evil.json").exists(), null);
        selectRule("minecraft:lava", "WHMT???");
        shot("rules_tab");
        t.act(() -> e().openTreeAction("node.delete"));
        shot("dialog_confirm");
        t.act(() -> e().dialogCancel());
        t.act(() -> {
            e().key(TemplateEditor.K_ESCAPE, false, false);
            if (e() != null) e().key(TemplateEditor.K_ESCAPE, false, false);
        });
        t.waitFor("Escape closes the editor", () -> !p.packEditorOpen(), 40);
        t.act(p::pressConfigPackButton);
        t.waitFor("config screen button opens the pack editor", p::packEditorOpen, 40);
        t.act(p::closeScreen);
        t.sleep(5);
        t.check("editor session closed on the server", () -> PackStore.editors() == 0, null);
        // ---- clean up
        t.act(() -> cleanFiles());
        t.act(() -> p.say("/scoreboard objectives remove whmt_vet"));
        t.sleep(5);
        t.cmd("/whm reload", "reloaded", 60);
        t.check("clean after the pack editor plan", () -> PackQ.name("minecraft:lava") == null && V13RulesPlan.fileRules() == 0 && WhmConfig.pack.settings.isEmpty(),
            (Supplier<?>) () -> WhmConfig.pack.settings.toJson());
    }

    private static java.util.Map<String, Object> mapOf(Object... kv) {
        java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    private static boolean backupHas(String rel) {
        File[] dirs = new File(Platform.whmConfigDir(), ".backup").listFiles();
        if (dirs == null) return false;
        for (File d : dirs) if (d.getName().startsWith("legacy-") && new File(d, "pack/" + rel).isFile()) return true;
        return false;
    }

    static void deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        f.delete();
    }
}
