package io.github.junjun1z.whathitme.devtest;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;

import io.github.junjun1z.whathitme.core.Platform;
import io.github.junjun1z.whathitme.core.client.ClientCore;
import io.github.junjun1z.whathitme.core.client.PackEditor;
import io.github.junjun1z.whathitme.core.config.WhmConfig;
import io.github.junjun1z.whathitme.core.config.WhmConfig.Flag;
import io.github.junjun1z.whathitme.core.data.Stats;
import io.github.junjun1z.whathitme.core.net.Packets;
import io.github.junjun1z.whathitme.core.text.Fmt;
import io.github.junjun1z.whathitme.devtest.DevPort.Act;

/**
 * 2.0.0 release additions (flag "sp-rel"): RelCheck offline, the cached display options (built again only when the
 * config / lists / server info change), /whm stats by attacker with ignore and hide rules, the editor's key reasons while
 * typing (pack mode, personal mode, key builder), the too long ignore list (whole keys on the server, one chat warning,
 * log line).
 */
final class RelPlan {

    private static final String DIR = "testrel";
    private static final String CACTUS = "minecraft:cactus";

    private final SelfTest t;
    private final DevPort p;
    /** The ignore list before the plan (restored at the end) */
    private String[] savedIgnore = new String[0];

    RelPlan(SelfTest t) {
        this.t = t;
        this.p = t.port;
    }

    private static File dir() {
        return new File(Platform.whmConfigDir(), "pack/" + DIR);
    }

    private static PackEditor e() {
        return PackEditor.current;
    }

    private boolean has(String s) {
        return Fmt.strip(t.chatText()).contains(s);
    }

    private static String labels() {
        return e() == null ? "" : String.join(" ", e().shownLabels());
    }

    private void typeKey(String text) {
        t.act(() -> {
            e().field("key").setText("");
            for (char c : text.toCharArray()) e().typed(c);
        });
        t.sleep(4);
    }

    private void die(Act a) {
        t.srv(Act.HEAL);
        t.clearChat();
        t.srv(a, 1000f);
        t.waitFor("death screen open (" + a + ")", p::deathScreen, 100);
        t.waitFor("death recap received (" + a + ")", () -> ClientCore.currentDeath != null && ClientCore.currentDeath.key() != null, 100);
        t.sleep(20);
        t.act(p::respawn);
        t.waitFor("respawned", () -> p.health() > 0f && p.noScreen(), 200);
        t.sleep(80); // respawn invulnerability
        t.srv(Act.SETUP);
        t.srv(Act.SPAWN_MOBS);
        t.sleep(20);
    }

    private static File gameDir;

    private static String latestLog() {
        try {
            File f = new File(gameDir, "logs/latest.log");
            return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        } catch (Exception ex) {
            return "";
        }
    }

    void plan() {
        t.act(() -> {
            gameDir = p.gameDir();
            PackEditorPlan.deleteTree(dir());
            savedIgnore = WhmConfig.client.list(WhmConfig.IGNORED);
            WhmConfig.client.setList(WhmConfig.IGNORED, new ArrayList<String>());
        });
        t.act(() -> {
            int n = 0;
            for (String[] c : RelCheck.run()) {
                if (!c[1].isEmpty()) t.ok("offline: " + c[0], false, c[1]);
                else n++;
            }
            t.ok("offline: " + n + " checks passed", true, null);
        });
        t.loadWorld("whm_selftest");
        t.waitFor("server info received (server has the mod)", () -> ClientCore.serverHasMod, 400);
        t.srv(Act.SETUP);
        t.srv(Act.SPAWN_MOBS);
        t.sleep(60);
        t.act(() -> {
            Stats.forget(p.playerId());
            Stats.file(p.playerId()).delete();
        });

        // ---- display options: cached, built again only when something they read changes
        final int[] builds = {0};
        final Object[] first = {null};
        t.act(() -> {
            first[0] = ClientCore.options();
            builds[0] = ClientCore.optionsBuilds;
            for (int i = 0; i < 300; i++) ClientCore.formatter().o.on(Flag.ACTION_BUTTONS);
        });
        t.check("options: 300 calls build nothing new, same instance", () -> ClientCore.optionsBuilds == builds[0] && ClientCore.options() == first[0]
            && ClientCore.formatter() == ClientCore.formatter(), (Supplier<?>) () -> builds[0] + " -> " + ClientCore.optionsBuilds);
        t.cmd("/whm history", "Damage History", 60);
        t.cmd("/whm effects", "", 20);
        t.cmd("/whm help", "/whm", 40);
        t.sleep(5);
        t.check("options: chat commands and server answers reuse them", () -> ClientCore.optionsBuilds == builds[0],
            (Supplier<?>) () -> builds[0] + " -> " + ClientCore.optionsBuilds);
        t.act(() -> WhmConfig.client.toggleIgnore(CACTUS));
        t.check("options: a new ignore key is used at once", () -> ClientCore.options().ignored(CACTUS) && ClientCore.optionsBuilds == builds[0] + 1,
            (Supplier<?>) () -> builds[0] + " -> " + ClientCore.optionsBuilds);
        t.act(() -> WhmConfig.client.toggleIgnore(CACTUS));
        t.check("options: removing it is used at once", () -> !ClientCore.options().ignored(CACTUS), null);
        t.act(() -> builds[0] = ClientCore.optionsBuilds);
        t.cmd("/whm togglechat", "summary", 40);
        t.check("options: /whm togglechat changes the flag at once", () -> !ClientCore.on(Flag.RESPAWN_CHAT_SUMMARY) && ClientCore.optionsBuilds > builds[0],
            (Supplier<?>) () -> ClientCore.on(Flag.RESPAWN_CHAT_SUMMARY));
        t.cmd("/whm togglechat", "summary", 40);
        t.check("options: and back", () -> ClientCore.on(Flag.RESPAWN_CHAT_SUMMARY), null);
        t.act(() -> builds[0] = ClientCore.optionsBuilds);
        t.cmd("/whm reload", "reloaded", 60);
        t.sleep(10);
        t.check("options: /whm reload builds them again", () -> ClientCore.options() != null && ClientCore.optionsBuilds > builds[0], (Supplier<?>) () -> builds[0] + " -> " + ClientCore.optionsBuilds);
        t.act(() -> {
            first[0] = ClientCore.options();
            builds[0] = ClientCore.optionsBuilds;
            ClientCore.onPacket(ClientCore.serverInfo);
        });
        t.check("options: new server info builds them again", () -> ClientCore.options() != first[0] && ClientCore.optionsBuilds == builds[0] + 1,
            (Supplier<?>) () -> builds[0] + " -> " + ClientCore.optionsBuilds);

        // ---- /whm stats by attacker: arrow (skeleton), explosion (creeper), melee (zombie)
        die(Act.ARROW);
        die(Act.CREEPER);
        die(Act.ZOMBIE);
        t.cmd("/whm stats", "Deaths: 3", 60);
        t.sleep(3);
        t.check("/whm stats: the arrow by the skeleton", () -> has("Arrow - 1") && has("by Skeleton - 1"), (Supplier<?>) t::chatText);
        t.check("/whm stats: the explosion by the creeper", () -> has("by Creeper - 1"), (Supplier<?>) t::chatText);
        t.check("/whm stats: melee has no attacker line", () -> has("Zombie - 1") && !has("by Zombie"), (Supplier<?>) t::chatText);
        t.screenshot("whm_pack_rel_stats");
        t.check("stats file keeps the attackers", () -> {
            Stats.of(p.playerId()).save();
            try {
                return new String(Files.readAllBytes(Stats.file(p.playerId()).toPath()), StandardCharsets.UTF_8).contains("\"attackers\"");
            } catch (Exception ex) {
                return false;
            }
        }, null);
        t.act(() -> {
            dir().mkdirs();
            String rules = "{\n \"rules\": [\n"
                + "  {\"match\": \"" + SelfTest.id("arrow") + " @minecraft:skeleton\", \"then\": {\"hide\": [\"attacker\"]}},\n"
                + "  {\"match\": \"*@minecraft:creeper\", \"then\": {\"ignore\": true}}\n"
                + " ]\n}\n";
            try {
                Files.write(new File(dir(), "rules.json").toPath(), rules.getBytes(StandardCharsets.UTF_8));
            } catch (Exception ex) {
                throw new RuntimeException(ex);
            }
        });
        t.cmd("/whm reload", "reloaded", 60);
        t.check("2 rules loaded", () -> V13RulesPlan.fileRules() == 2, (Supplier<?>) V13RulesPlan::fileRules);
        t.cmd("/whm stats", "Deaths: 3", 60);
        t.sleep(3);
        t.check("/whm stats: hidden attacker -> by ???, no Skeleton", () -> has("by ??? - 1") && !has("Skeleton"), (Supplier<?>) t::chatText);
        t.check("/whm stats: ignored creeper -> no explosion line", () -> !has("Creeper") && !has("xplosion"), (Supplier<?>) t::chatText);
        t.act(() -> {
            PackEditorPlan.deleteTree(dir());
            WhmConfig.client.toggleIgnore("*@minecraft:zombie");
        });
        t.waitFor("the server got the personal list", () -> t.serverHistory() != null && t.serverHistory().clientIgnore.contains("*@minecraft:zombie"), 60);
        t.cmd("/whm reload", "reloaded", 60);
        t.cmd("/whm stats", "Deaths: 3", 60);
        t.sleep(3);
        t.check("/whm stats: personally ignored zombie gone, creeper back", () -> !has("Zombie") && has("by Creeper - 1") && has("by Skeleton - 1"),
            (Supplier<?>) t::chatText);
        t.act(() -> WhmConfig.client.toggleIgnore("*@minecraft:zombie"));

        // ---- editor: why a key never matches, while typing
        t.act(() -> {
            dir().mkdirs();
            try {
                Files.write(new File(dir(), "rules.json").toPath(), "{ \"rules\": [] }".getBytes(StandardCharsets.UTF_8));
            } catch (Exception ex) {
                throw new RuntimeException(ex);
            }
        });
        t.cmd("/whm reload", "reloaded", 60);
        t.act(() -> p.command("/whm pack"));
        t.waitFor("editor open", () -> p.packEditorOpen() && e() != null && e().loaded(), 100);
        t.act(() -> {
            e().selectTab("rules");
            e().selectCategory(DIR + "/rules.json");
        });
        t.sleep(2);
        t.act(() -> e().newEntry());
        t.sleep(2);
        typeKey("a");
        t.check("pack mode: \"a\" shows why while typing", () -> labels().contains("has no namespace") && labels().contains("minecraft:a"), (Supplier<?>) RelPlan::labels);
        t.check("pack mode: no second save error under it", () -> !labels().contains("Not a usable match key"), (Supplier<?>) RelPlan::labels);
        t.screenshot("whm_pack_rel_key_a");
        typeKey("minecraft:arrow @zombie");
        t.check("pack mode: \"@zombie\" suggests @minecraft:zombie", () -> labels().contains("@minecraft:zombie"), (Supplier<?>) RelPlan::labels);
        typeKey("mob:minecraft:zombie @item:");
        t.check("pack mode: \"@item:\" has no value", () -> labels().contains("@item: has no value"), (Supplier<?>) RelPlan::labels);
        typeKey("minecraft:cactus");
        t.check("pack mode: a usable key shows no reason", () -> !labels().contains("has no namespace") && !labels().contains("has no value"),
            (Supplier<?>) RelPlan::labels);
        typeKey("@zombie");
        t.act(() -> e().openKeyBuilder());
        t.sleep(4);
        t.check("key builder: shows why its result never matches", () -> String.valueOf(e().keyBuilderProblem()).contains("@minecraft:zombie"),
            (Supplier<?>) () -> e().keyBuilderProblem());
        t.screenshot("whm_pack_rel_builder");
        t.act(() -> e().press("kb.clear"));
        t.act(() -> e().dialogType("x"));
        t.sleep(3);
        t.act(() -> {
            e().keyBuilderShow(1, "", -1);
            e().keyBuilderPick("minecraft:zombie");
        });
        t.sleep(3);
        t.check("key builder: a picked mob is fine", () -> e().keyBuilderProblem() == null, (Supplier<?>) () -> e().keyBuilderProblem());
        t.act(p::closeScreen);
        t.sleep(10);
        t.check("nothing saved from the half-typed keys", () -> V13RulesPlan.fileRules() == 0, (Supplier<?>) V13RulesPlan::fileRules);
        t.act(() -> p.command("/whm pack"));
        t.waitFor("editor open again", () -> p.packEditorOpen() && e() != null && e().loaded(), 100);
        t.act(() -> e().switchMode(true));
        t.waitFor("personal mode loaded", () -> e().personal() && e().loaded(), 60);
        t.act(() -> e().newEntry());
        t.sleep(2);
        typeKey("zombie");
        t.check("personal mode: \"zombie\" shows why while typing", () -> labels().contains("has no namespace") && labels().contains("minecraft:zombie"),
            (Supplier<?>) RelPlan::labels);
        t.screenshot("whm_pack_rel_personal");
        t.act(() -> e().field("key").setText(""));
        t.act(p::closeScreen);
        t.sleep(10);
        t.check("personal lists unchanged", () -> WhmConfig.client.ignoredDamageIds.isEmpty() && !WhmConfig.client.renameMap.containsKey("zombie"),
            (Supplier<?>) () -> WhmConfig.client.ignoredDamageIds);

        // ---- too long ignore list: whole keys on the server, one warning, a log line
        final List<String> keys = new ArrayList<>();
        t.act(() -> {
            keys.add(CACTUS);
            StringBuilder sb = new StringBuilder(CACTUS);
            int i = 0;
            while (sb.length() < Packets.Request.MAX_IGNORE - 60) {
                String k = String.format("whmtfill:padding_%04d", i++);
                keys.add(k);
                sb.append('\n').append(k);
            }
            StringBuilder last = new StringBuilder("whmtfill:p");
            while (last.length() < Packets.Request.MAX_IGNORE - 3 - sb.length()) last.append('x');
            keys.add(last.toString());
            // starts at the last character the old cut kept: "*" alone would hide everything
            keys.add("*@whmtboss:boss");
            keys.add("minecraft:lava");
            t.clearChat();
            WhmConfig.client.setList(WhmConfig.IGNORED, keys);
        });
        t.waitFor("warning in chat: ignore list too long", () -> has("ignore list is too long"), 80);
        t.check("warning names kept / all keys", () -> has(Packets.Request.ignoreKept(keys) + " of " + keys.size() + " keys"), (Supplier<?>) t::chatText);
        t.waitFor("the server has the cut list", () -> t.serverHistory() != null && t.serverHistory().clientIgnore.size() == Packets.Request.ignoreKept(keys), 60);
        t.check("server list: whole keys only, no stray *", () -> {
            List<String> got = t.serverHistory().clientIgnore;
            for (String k : got) if (!keys.contains(k)) return false;
            return got.contains(CACTUS) && !got.contains("*") && !got.contains("*@whmtboss:boss") && !got.contains("minecraft:lava");
        }, (Supplier<?>) () -> t.serverHistory().clientIgnore.subList(Math.max(0, t.serverHistory().clientIgnore.size() - 3), t.serverHistory().clientIgnore.size()));
        t.check("lava still ignored on this client (only the server copy is cut)", () -> ClientCore.options().ignored("minecraft:lava"), null);
        t.waitFor("log line for the cut list", () -> latestLog().contains("personal ignore list is too long"), 100);
        t.act(() -> WhmConfig.client.toggleIgnore("whmtfill:padding_0001"));
        t.waitFor("the server got the changed (still cut) list", () -> !t.serverHistory().clientIgnore.contains("whmtfill:padding_0001"), 60);
        t.sleep(5);
        t.check("the warning is shown once", () -> t.countLines("ignore list is too long") == 1, (Supplier<?>) t::chatText);
        t.act(() -> WhmConfig.client.setList(WhmConfig.IGNORED, new ArrayList<>(Arrays.asList(CACTUS))));
        t.waitFor("short list sent whole", () -> t.serverHistory().clientIgnore.equals(Arrays.asList(CACTUS)), 60);
        t.screenshot("whm_pack_rel_toolong");

        // ---- clean up
        t.act(() -> {
            PackEditorPlan.deleteTree(dir());
            WhmConfig.client.setList(WhmConfig.IGNORED, new ArrayList<>(Arrays.asList(savedIgnore)));
        });
        t.cmd("/whm reload", "reloaded", 60);
        t.check("clean after the release plan", () -> V13RulesPlan.fileRules() == 0 && !WhmConfig.client.ignoredDamageIds.contains(CACTUS)
            && !WhmConfig.client.ignoredDamageIds.contains("*@minecraft:zombie"), (Supplier<?>) () -> WhmConfig.client.ignoredDamageIds);
    }
}
