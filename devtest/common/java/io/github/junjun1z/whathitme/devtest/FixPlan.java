package io.github.junjun1z.whathitme.devtest;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

import io.github.junjun1z.whathitme.core.Platform;
import io.github.junjun1z.whathitme.core.client.ClientCore;
import io.github.junjun1z.whathitme.core.config.WhmConfig;
import io.github.junjun1z.whathitme.core.data.Stats;
import io.github.junjun1z.whathitme.core.text.Fmt;
import io.github.junjun1z.whathitme.devtest.DevPort.Act;

/**
 * 2.0 pre-release fixes (flag "sp-fix"): FixCheck offline, then [Mute] / [Copy ID] sent to the integrated server as a
 * click (the server hands them to the client), the chat click hook, [Copy Recap] without button labels, keys that never
 * match ("a") refused by /whm mute and personal mode, a rule hiding the attacker shows ??? (history, /whm stats).
 */
final class FixPlan {

    private static final String DIR = "testfix";
    private static final String CACTUS = "minecraft:cactus";

    private final SelfTest t;
    private final DevPort p;

    FixPlan(SelfTest t) {
        this.t = t;
        this.p = t.port;
    }

    private static File dir() {
        return new File(Platform.whmConfigDir(), "pack/" + DIR);
    }

    private boolean has(String s) {
        return Fmt.strip(t.chatText()).contains(s);
    }

    private static void unmute(String id) {
        if (WhmConfig.client.ignoredDamageIds.contains(id)) WhmConfig.client.toggleIgnore(id);
    }

    private static String arrow() {
        return SelfTest.id("arrow");
    }

    void plan() {
        t.act(() -> {
            PackEditorPlan.deleteTree(dir());
            unmute(CACTUS);
        });
        t.act(() -> {
            int n = 0;
            for (String[] c : FixCheck.run()) {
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

        // ---- [Mute] as the game sends a click without the mod's hook: to the integrated server, which hands it back
        t.clearChat();
        t.act(() -> p.clickToServer("/whm mute " + CACTUS));
        t.waitFor("[Mute] sent to the server: Now hiding", () -> has("Now hiding " + CACTUS), 60);
        t.check("[Mute] sent to the server: in the client's own list (whathitme-client.cfg)", () -> WhmConfig.client.ignoredDamageIds.contains(CACTUS),
            (Supplier<?>) () -> WhmConfig.client.ignoredDamageIds);
        t.waitFor("[Mute]: the server has the client's list at once", () -> t.serverHistory() != null && t.serverHistory().clientIgnore.contains(CACTUS), 20);
        t.clearChat();
        t.act(() -> ClientCore.chatClick("/whm mute " + CACTUS));
        t.waitFor("chat click hook: [Mute] again shows it again", () -> has("Showing " + CACTUS + " again"), 40);
        t.check("chat click hook: removed from the client's list", () -> !WhmConfig.client.ignoredDamageIds.contains(CACTUS), null);

        // ---- [Copy ID] sent to the server
        t.clearChat();
        t.act(() -> p.clickToServer("/whm copy " + CACTUS));
        t.waitFor("[Copy ID] sent to the server: copied on the client", () -> CACTUS.equals(p.clipboard()), 60);

        // ---- keys that never match
        t.cmd("/whm mute a", "Not a usable match key", 40);
        t.check("/whm mute a: not added", () -> !WhmConfig.client.ignoredDamageIds.contains("a"), null);
        final String[] result = {null};
        t.act(() -> {
            io.github.junjun1z.whathitme.core.pack.PackPersonal pp = new io.github.junjun1z.whathitme.core.pack.PackPersonal();
            pp.listen(m -> {
                if ("result".equals(m.get("type")) || m.containsKey("ok")) result[0] = String.valueOf(m);
            });
            Map<String, Object> then = new LinkedHashMap<>();
            then.put("ignore", true);
            Map<String, Object> value = new LinkedHashMap<>();
            value.put("match", "a");
            value.put("then", then);
            Map<String, Object> op = new LinkedHashMap<>();
            op.put("op", "entry.put");
            op.put("req", "fix1");
            op.put("section", "rules");
            op.put("key", "a");
            op.put("value", value);
            pp.send(op);
        });
        t.check("personal mode refuses the key \"a\"", () -> result[0] != null && result[0].contains("badkey") && !WhmConfig.client.ignoredDamageIds.contains("a"),
            (Supplier<?>) () -> result[0]);

        // ---- a rule hiding the attacker: ??? instead of the arrow, a rule name still wins
        t.act(() -> {
            dir().mkdirs();
            String rules = "{\n \"rules\": [\n"
                + "  {\"match\": \"" + arrow() + " @minecraft:skeleton\", \"then\": {\"hide\": [\"attacker\", \"death_message\"]}},\n"
                + "  {\"match\": \"mob:minecraft:zombie\", \"then\": {\"name\": \"WHMT Boss\", \"hide\": [\"attacker\", \"damage_id\"]}}\n"
                + " ]\n}\n";
            try {
                Files.write(new File(dir(), "rules.json").toPath(), rules.getBytes(StandardCharsets.UTF_8));
            } catch (Exception ex) {
                throw new RuntimeException(ex);
            }
        });
        t.cmd("/whm reload", "reloaded", 60);
        t.check("2 rules loaded", () -> V13RulesPlan.fileRules() == 2, (Supplier<?>) V13RulesPlan::fileRules);
        t.srv(Act.HEAL);
        t.hit(Act.ARROW, 2f);
        t.hit(Act.ZOMBIE, 2f);
        t.waitFor("arrow recorded on the server", () -> t.find(arrow()) != null, 60);
        t.cmd("/whm", "Damage History", 60);
        t.sleep(3);
        t.check("hidden attacker: the arrow line shows ???", () -> has("???"), (Supplier<?>) t::chatText);
        t.check("hidden attacker: no Arrow / Skeleton in /whm", () -> !has("Arrow") && !has("Skeleton"), (Supplier<?>) t::chatText);
        t.check("rule name wins: WHMT Boss, no Zombie", () -> has("WHMT Boss") && !has("Zombie"), (Supplier<?>) t::chatText);

        // ---- death by the hidden arrow: summary, [Copy Recap] without button labels, /whm stats
        t.clearChat();
        t.srv(Act.ARROW, 1000f);
        t.waitFor("death screen open", p::deathScreen, 100);
        t.waitFor("death recap received", () -> ClientCore.currentDeath != null && ClientCore.currentDeath.key() != null, 100);
        t.sleep(20);
        t.act(p::respawn);
        t.waitFor("respawned", () -> p.health() > 0f && p.noScreen(), 200);
        t.waitFor("respawn summary in chat", () -> has("Killing Blow") && has("/whm togglechat"), 100);
        t.check("summary: killing blow ???, no Arrow / Skeleton", () -> has("Killing Blow: ???") && !has("Arrow") && !has("Skeleton"), (Supplier<?>) t::chatText);
        t.clearChat();
        t.act(() -> p.clickToServer("/whm copyrecap"));
        t.waitFor("[Copy Recap] sent to the server: copied on the client", () -> has("Death recap copied") && p.clipboard().contains("Killing Blow"), 60);
        t.check("[Copy Recap] text has no button labels", () -> !p.clipboard().contains("[Copy ID]") && !p.clipboard().contains("[Mute]")
            && !p.clipboard().contains("[Copy Recap]"), (Supplier<?>) p::clipboard);
        t.check("[Copy Recap] text keeps the arrow hidden", () -> !p.clipboard().contains("Arrow") && !p.clipboard().contains("Skeleton"), (Supplier<?>) p::clipboard);
        t.cmd("/whm stats", "Deaths: 1", 60);
        t.sleep(3);
        t.check("/whm stats: the hidden cause is ???", () -> has("1. ???") && !has("Arrow"), (Supplier<?>) t::chatText);
        t.sleep(80);

        // ---- clean up
        t.act(() -> {
            PackEditorPlan.deleteTree(dir());
            unmute(CACTUS);
        });
        t.cmd("/whm reload", "reloaded", 60);
        t.cmd("/whm stats", "Deaths: 1", 60);
        t.sleep(3);
        t.check("/whm stats names the arrow again without the rule", () -> has("Arrow"), (Supplier<?>) t::chatText);
        t.check("clean after the fix plan", () -> V13RulesPlan.fileRules() == 0 && !WhmConfig.client.ignoredDamageIds.contains(CACTUS), null);
    }
}
