package io.github.junjun1z.whathitme.devtest;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.function.Supplier;

import io.github.junjun1z.whathitme.core.Platform;
import io.github.junjun1z.whathitme.core.client.ClientCore;
import io.github.junjun1z.whathitme.core.client.ConfigEditor;
import io.github.junjun1z.whathitme.core.client.PackEditor;
import io.github.junjun1z.whathitme.core.client.TemplateEditor;
import io.github.junjun1z.whathitme.core.config.WhmConfig;
import io.github.junjun1z.whmdriver.VanillaCommands;

/**
 * 2.0 /whm config (mode "sp-config"): the loader's config button at the main menu, /whm config in a world, values
 * saved at once, reset to the modpack default, locked rows, rows with unlock conditions (read-only, value follows the
 * player's progress), number / choice controls, world file rows, Templates... (wrapping lines) and Pack editor...
 */
final class ConfigPlan {

    private final SelfTest t;
    private final DevPort p;
    private final boolean modern;
    private final boolean tags;
    private final String vet;

    ConfigPlan(SelfTest t) {
        this.t = t;
        this.p = t.port;
        VanillaCommands v = VanillaCommands.of(p.mcVersion());
        this.modern = v.atLeast(1, 13, 0);
        this.tags = v.atLeast(1, 9, 0);
        this.vet = tags ? "tag:whmt_cfg" : "score:whmt_cfg>=1";
    }

    private String tagCmd(boolean add) {
        if (!tags) return "/scoreboard players set @p whmt_cfg " + (add ? 1 : 0);
        return modern ? "/tag @p " + (add ? "add" : "remove") + " whmt_cfg" : "/scoreboard players tag @p " + (add ? "add" : "remove") + " whmt_cfg";
    }

    private static File fixture() {
        return new File(Platform.whmConfigDir(), "pack/cfg30/settings.json");
    }

    private void writeFixture() {
        try {
            File f = fixture();
            f.getParentFile().mkdirs();
            String json = "{\"settings\": {\"showTimestamp\": {\"value\": false, \"locked\": true}, \"showDamageAmount\": {\"value\": false}, \"scale\": 1.25,"
                + " \"showMitigationDetails\": {\"if\": [\"" + vet + "\"], \"value\": true, \"locked\": true, \"else\": {\"value\": false, \"locked\": true},"
                + " \"message\": \"&aWHMT armor details unlocked\"}, \"showAttackerName\": {\"if\": [\"" + vet + "\"], \"value\": true}, \"command.stats\": {\"if\": [\"" + vet + "\"], \"else\": {\"locked\": true}},"
                + " \"historySize\": {\"value\": 80, \"locked\": true}}, \"locks\": {\"personal\": [\"renames\"]}}";
            Files.write(f.toPath(), json.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static ConfigEditor c() {
        return ConfigEditor.current;
    }

    private void shot(String name) {
        t.sleep(6);
        t.screenshot("whm_cfg_" + name);
    }

    /** Clears the player's own choices of the keys this plan touches */
    private static void resetKeys() {
        for (String k : new String[] {"showDamageAmount", "scale", "anchorPoint", "showAttackerName", "maxVisibleLines"}) WhmConfig.client.reset(k);
        WhmConfig.common.reset("summarySeconds");
    }

    private void state(String key, String expect) {
        t.check("row " + key + " is " + expect, () -> expect.equals(c().rowState(key)), (Supplier<?>) () -> c() == null ? "no screen" : c().rowState(key));
    }

    private void mcheck(boolean[] menu, String name, java.util.function.BooleanSupplier cond) {
        t.act(() -> {
            if (!menu[0]) return;
            boolean r;
            try {
                r = cond.getAsBoolean();
            } catch (RuntimeException e) {
                r = false;
            }
            t.ok(name, r, null);
        });
    }

    void plan() {
        // ---- fixture, then the loader's config button at the main menu (no world: the local pack applies)
        t.act(() -> {
            fixture().delete();
            WhmConfig.reloadCommon();
            WhmConfig.settingsChanged();
            resetKeys();
            writeFixture();
            WhmConfig.reloadCommon();
            WhmConfig.settingsChanged();
        });
        t.waitFor("main menu", p::atMainMenu, 600);
        // the loading overlay may still cover the title screen
        t.sleep(100);
        // without a loader entry (Fabric without Mod Menu) the main menu part is skipped
        final boolean[] menu = {false};
        t.act(() -> {
            String how = p.openLoaderConfig();
            menu[0] = !how.startsWith("Mod Menu not installed") && !how.equals("unsupported");
            t.info("loader config entry: " + how + (menu[0] ? "" : " (main menu part skipped)"));
        });
        t.waitFor("loader config button opens the settings screen (or no entry)", () -> !menu[0] || p.configScreenOpen() && c() != null, 60);
        t.waitFor("settings screen drawn", () -> !menu[0] || c().frames() > 5, 600);
        mcheck(menu, "menu: locked row", () -> "locked".equals(c().rowState("showTimestamp")));
        mcheck(menu, "menu: row with conditions (not met without a world)", () -> "progress".equals(c().rowState("showMitigationDetails")));
        t.check("menu: unlocked pack value is the default", () -> "false".equals(WhmConfig.client.get("showDamageAmount")), (Supplier<?>) () -> WhmConfig.client.get("showDamageAmount"));
        t.sleep(6);
        t.act(() -> {
            if (menu[0]) p.screenshot("whm_cfg_menu");
        });
        t.act(() -> {
            if (!menu[0]) return;
            c().openTemplates();
            TemplateEditor te = (TemplateEditor) c().child();
            te.field(0).text = "{attacker_name} hit you for {damage} - a long template line that wraps onto more lines in the editor instead of running out of the field";
            te.field(0).cursor = te.field(0).anchor = 0;
        });
        mcheck(menu, "menu: Templates... opens the template editor inside the screen", () -> c().child() instanceof TemplateEditor);
        t.sleep(6);
        t.act(() -> {
            if (menu[0]) p.screenshot("whm_cfg_menu_templates");
        });
        t.act(() -> {
            if (menu[0]) c().child().key(TemplateEditor.K_ESCAPE, false, false);
        });
        t.sleep(3);
        mcheck(menu, "menu: Esc in the template editor comes back", () -> c() != null && c().child() == null);
        t.act(() -> {
            if (menu[0]) p.closeScreen();
        });
        t.sleep(5);

        // ---- in a world: the server sends the player's settings
        t.loadWorld("whm_selftest");
        t.waitFor("server info received (server has the mod)", () -> ClientCore.serverHasMod, 400);
        t.srv(DevPort.Act.SETUP);
        if (!tags) t.act(() -> p.say("/scoreboard objectives add whmt_cfg dummy"));
        t.act(() -> p.say(tagCmd(false)));
        t.sleep(40);
        t.act(() -> p.command("/whm config"));
        t.waitFor("/whm config opens the settings screen", () -> p.configScreenOpen() && c() != null, 60);
        state("showTimestamp", "locked");
        state("showMitigationDetails", "progress");
        state("command.stats", "progress");
        state("personal.renames", "locked");
        state("showDamageAmount", "editable");
        state("showAttackerName", "progress");
        state("common:historySize", "locked");
        state("common:summarySeconds", "editable");
        t.check("locked row has no value control", () -> c().area("val:showTimestamp") == null && c().area("reset:showTimestamp") == null, null);
        shot("ingame");
        // values: checkbox, reset to the modpack default
        t.act(() -> c().scrollTo("showDamageAmount"));
        t.sleep(2);
        t.act(() -> c().press("val:showDamageAmount"));
        t.check("checkbox saved at once", () -> "true".equals(WhmConfig.client.get("showDamageAmount")) && (WhmConfig.client.mask & WhmConfig.Flag.DAMAGE_AMOUNT.bit()) != 0
            && WhmConfig.client.userChose(WhmConfig.Flag.DAMAGE_AMOUNT.setting), (Supplier<?>) () -> WhmConfig.client.get("showDamageAmount"));
        t.check("saved in whathitme-client.cfg", () -> cfgText().contains("showDamageAmount=true"), null);
        t.sleep(2);
        shot("changed");
        t.act(() -> c().press("reset:showDamageAmount"));
        t.check("reset: the modpack default again", () -> "false".equals(WhmConfig.client.get("showDamageAmount")) && !WhmConfig.client.userChose(WhmConfig.Flag.DAMAGE_AMOUNT.setting), null);
        t.check("locked row refused", () -> !c().setValue("showTimestamp", "true") && "false".equals(WhmConfig.client.get("showTimestamp")), null);
        // number field: type and Enter
        t.act(() -> {
            c().expandAll();
            c().scrollTo("scale");
        });
        t.sleep(2);
        t.check("number field shows the modpack default", () -> c().field("scale") != null && "1.25".equals(c().field("scale").text), (Supplier<?>) () -> c().field("scale") == null ? "none" : c().field("scale").text);
        t.act(() -> {
            c().press("val:scale");
            c().field("scale").text = "1.5";
            c().field("scale").cursor = 3;
            c().key(TemplateEditor.K_ENTER, false, false);
        });
        t.check("number saved with Enter", () -> WhmConfig.client.scale == 1.5f, (Supplier<?>) () -> WhmConfig.client.scale);
        t.act(() -> {
            c().press("val:scale");
            c().field("scale").text = "99";
            c().key(TemplateEditor.K_ENTER, false, false);
        });
        t.check("out of range refused", () -> WhmConfig.client.scale == 1.5f && c().status().contains("scale"), (Supplier<?>) () -> c().status());
        t.sleep(2);
        t.act(() -> c().press("reset:scale"));
        t.check("number reset to the modpack default", () -> WhmConfig.client.scale == 1.25f, (Supplier<?>) () -> WhmConfig.client.scale);
        // choice
        t.act(() -> c().scrollTo("anchorPoint"));
        t.sleep(2);
        t.act(() -> c().press("val:anchorPoint"));
        t.sleep(2);
        t.check("choice list opens", () -> c().choiceOpen(), null);
        shot("choice");
        t.act(() -> c().press("dlg.choice:TOP_LEFT"));
        t.check("choice saved", () -> "TOP_LEFT".equals(WhmConfig.client.anchorPoint), (Supplier<?>) () -> WhmConfig.client.anchorPoint);
        t.act(() -> c().reset("anchorPoint"));
        // conditions: read-only, value follows the progress
        t.check("row with conditions refused", () -> !c().setValue("showMitigationDetails", "true") && "false".equals(WhmConfig.client.get("showMitigationDetails")), null);
        t.act(() -> {
            c().setSearch("");
            c().scrollTo("showMitigationDetails");
        });
        shot("progress");
        t.act(() -> p.say(tagCmd(true)));
        t.waitFor("unlock condition met: row unlocked, value on", () -> "unlocked".equals(c().rowState("showMitigationDetails"))
            && "true".equals(WhmConfig.client.get("showMitigationDetails")) && "unlocked".equals(c().rowState("command.stats")), 300);
        t.check("unlock message in chat", () -> t.chatHas("WHMT armor details unlocked"), null);
        shot("unlocked");
        t.act(() -> p.say(tagCmd(false)));
        t.waitFor("condition not met again: row locked by progress", () -> "progress".equals(c().rowState("showMitigationDetails"))
            && "false".equals(WhmConfig.client.get("showMitigationDetails")), 300);
        // world / server file (single player operator: through the integrated server)
        t.act(() -> c().setValue("common:summarySeconds", "12"));
        t.waitFor("world value saved by the integrated server", () -> WhmConfig.common.summarySeconds == 12, 60);
        t.act(() -> c().reset("common:summarySeconds"));
        t.waitFor("world value back to the default", () -> WhmConfig.common.summarySeconds == 10, 60);
        // search
        t.act(() -> c().setSearch("attacker"));
        shot("search");
        t.check("search shows matching rows only", () -> c().rowState("showAttackerName") != null, null);
        t.act(() -> c().setSearch(""));
        // Templates... and Pack editor... open over the screen, Esc comes back
        t.act(() -> c().openTemplates());
        t.waitFor("Templates... opens the template editor", p::templateEditorOpen, 40);
        t.act(() -> {
            TemplateEditor te = TemplateEditor.current;
            te.field(0).text = "{attacker_name} hit you for {damage} with {attacker_weapon} - a long template line that wraps and grows instead of running out of the field";
            te.field(0).cursor = te.field(0).anchor = 0;
        });
        shot("templates_wrap");
        t.act(() -> TemplateEditor.current.key(TemplateEditor.K_ESCAPE, false, false));
        t.waitFor("Esc in the template editor comes back to the settings", () -> p.configScreenOpen() && c() != null, 40);
        t.act(() -> c().openPackEditor());
        t.waitFor("Pack editor... opens the pack editor", p::packEditorOpen, 40);
        t.act(() -> {
            PackEditor pe = PackEditor.current;
            pe.key(TemplateEditor.K_ESCAPE, false, false);
            if (PackEditor.current != null) PackEditor.current.key(TemplateEditor.K_ESCAPE, false, false);
        });
        t.waitFor("Esc in the pack editor comes back to the settings", () -> p.configScreenOpen() && c() != null, 40);
        t.act(() -> c().key(TemplateEditor.K_ESCAPE, false, false));
        t.waitFor("Esc closes the settings", () -> !p.configScreenOpen(), 40);
        // chat command follows the same rules
        t.cmd("/whm config showMitigationDetails true", "set by your progress", 40);
        t.cmd("/whm config showAttackerName false", "set by your progress", 40);
        t.cmd("/whm config showTimestamp true", "locked by the modpack", 40);
        // ---- clean up
        t.act(() -> {
            fixture().delete();
            fixture().getParentFile().delete();
        });
        t.act(() -> p.say(tagCmd(false)));
        if (!tags) t.act(() -> p.say("/scoreboard objectives remove whmt_cfg"));
        t.sleep(5);
        t.cmd("/whm reload", "reloaded", 60);
        t.act(ConfigPlan::resetKeys);
        t.check("clean after the config plan", () -> WhmConfig.pack.settings.isEmpty(), (Supplier<?>) () -> WhmConfig.pack.settings.toJson());
    }

    private static String cfgText() {
        try {
            return new String(Files.readAllBytes(new File(Platform.whmConfigDir(), "whathitme-client.cfg").toPath()), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }
}
