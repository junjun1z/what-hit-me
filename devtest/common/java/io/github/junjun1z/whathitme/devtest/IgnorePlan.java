package io.github.junjun1z.whathitme.devtest;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.function.Supplier;

import io.github.junjun1z.whathitme.core.Platform;
import io.github.junjun1z.whathitme.core.client.ClientCore;
import io.github.junjun1z.whathitme.core.config.WhmConfig;
import io.github.junjun1z.whathitme.core.data.DamageRecord;
import io.github.junjun1z.whathitme.core.data.Snapshot;
import io.github.junjun1z.whathitme.core.data.Stats;
import io.github.junjun1z.whathitme.core.text.Fmt;
import io.github.junjun1z.whathitme.core.text.RecapFormatter;
import io.github.junjun1z.whathitme.devtest.DevPort.Act;

/**
 * Ignored damage counts nowhere (flag "sp-ignore"): IgnoreCheck offline, then real hits with the personal list ([Mute])
 * and a pack rule: /whm count and total, a death whose killing blow is ignored (summary, /whm last, [Copy Recap],
 * template preview), no heavy-hit alert for an ignored hit, /whm stats (damage taken, causes).
 */
final class IgnorePlan {

    private static final String DIR = "testignore";

    private final SelfTest t;
    private final DevPort p;

    IgnorePlan(SelfTest t) {
        this.t = t;
        this.p = t.port;
    }

    private static File dir() {
        return new File(Platform.whmConfigDir(), "pack/" + DIR);
    }

    private boolean has(String s) {
        return Fmt.strip(t.chatText()).contains(s);
    }

    private static String magic() {
        return SelfTest.id("magic");
    }

    private static String voidId() {
        return SelfTest.id("outOfWorld");
    }

    private static boolean ignoredId(String id) {
        return id.equals(magic()) || id.equals(voidId());
    }

    /** "Total: X ❤ taken (N hits)" of the records not ignored, within summarySeconds before end */
    private static String expectedTotal(java.util.List<DamageRecord> records, long end, boolean skipIgnored) {
        long window = ClientCore.options().summarySeconds * 1000L;
        float sum = 0;
        int hits = 0;
        for (DamageRecord r : records) {
            if (r.has(DamageRecord.ARMOR_BREAK) || (skipIgnored && ignoredId(r.damageId))) continue;
            if (end - r.time <= window && end >= r.time - 50) {
                sum += r.taken();
                hits += Math.max(1, r.hits);
            }
        }
        return "Total: " + RecapFormatter.hearts(sum) + " ❤ taken (" + hits + " hits)";
    }

    private int shownCount() {
        int n = 0;
        for (DamageRecord r : t.serverHistory().records()) if (!ignoredId(r.damageId) && !r.has(DamageRecord.ARMOR_BREAK)) n++;
        return n;
    }

    private final long[] histEnd = {0};

    /** /whm: count and total leave out the ignored ids, no magic line */
    private void history(String what) {
        t.cmd("/whm", "Damage History", 60);
        t.act(() -> histEnd[0] = System.currentTimeMillis());
        t.sleep(3);
        t.check(what + ": /whm count = records without the ignored ones", () -> has("Damage History (" + shownCount() + ")"),
            (Supplier<?>) () -> shownCount() + " / " + t.chatText());
        t.check(what + ": /whm total leaves out the ignored hits", () -> {
            java.util.List<DamageRecord> recs = t.serverHistory().records();
            String exp = expectedTotal(recs, histEnd[0], true);
            // the hits happened within the last seconds: the ignored ones would change the total
            return has(exp) && !exp.equals(expectedTotal(recs, histEnd[0], false));
        }, (Supplier<?>) () -> expectedTotal(t.serverHistory().records(), histEnd[0], true) + " / " + t.chatText());
        t.check(what + ": no magic line in /whm", () -> !has("Magic / Poison"), (Supplier<?>) t::chatText);
    }

    /** Removes the test ids from the personal list (both void spellings) */
    private static void unmute() {
        for (String id : new String[] {magic(), voidId(), "minecraft:outOfWorld", "minecraft:out_of_world"}) {
            if (WhmConfig.client.ignoredDamageIds.contains(id)) WhmConfig.client.toggleIgnore(id);
        }
    }

    void plan() {
        t.act(() -> {
            PackEditorPlan.deleteTree(dir());
            unmute();
        });
        // ---- offline
        t.act(() -> {
            int n = 0;
            for (String[] c : IgnoreCheck.run()) {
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

        // ---- personal list ([Mute]): magic
        t.cmd("/whm mute " + magic(), "Now hiding " + magic(), 40);
        t.waitFor("the server got the personal list", () -> t.serverHistory() != null && t.serverHistory().clientIgnore.contains(magic()), 60);
        final double[] before = {0};
        t.srv(Act.HEAL);
        t.hit(Act.ZOMBIE, 2f);
        t.act(() -> before[0] = Stats.of(p.playerId()).damageTaken);
        t.hit(Act.MAGIC, 3f);
        t.check("/whm stats damage taken: a personally ignored hit adds nothing", () -> Math.abs(Stats.of(p.playerId()).damageTaken - before[0]) < 0.01,
            (Supplier<?>) () -> before[0] + " -> " + Stats.of(p.playerId()).damageTaken);
        t.hit(Act.GENERIC, 2f);
        t.waitFor("magic recorded on the server", () -> t.find(magic()) != null, 60);
        history("personal ignore");

        // ---- heavy hit alert: none for an ignored hit, one for a shown hit
        t.srv(Act.HEAL);
        t.clearChat();
        t.hit(Act.MAGIC, 17f);
        t.sleep(20);
        t.check("no heavy-hit alert for the ignored magic hit", () -> !has("Heavy hit"), (Supplier<?>) t::chatText);
        t.check("the snapshot itself is still saved", () -> {
            for (Snapshot s : t.serverHistory().snapshots()) if (s.kind == Snapshot.HEAVY && s.key() != null && magic().equals(s.key().damageId)) return true;
            return false;
        }, null);
        t.srv(Act.HEAL);
        t.clearChat();
        t.hit(Act.GENERIC, 17f);
        t.waitFor("heavy-hit alert for a shown hit", () -> has("Heavy hit"), 60);

        // ---- death whose killing blow is ignored
        // ids are read when the step runs (the version's id table is installed with the world)
        t.clearChat();
        t.act(() -> p.command("/whm mute " + voidId()));
        t.waitFor("/whm mute <void id>", () -> has("Now hiding " + voidId()), 40);
        t.srv(Act.HEAL);
        t.hit(Act.ZOMBIE, 2f);
        t.clearChat();
        t.srv(Act.VOID, 1000f);
        t.waitFor("death screen open", p::deathScreen, 100);
        t.waitFor("death recap received", () -> ClientCore.currentDeath != null && ClientCore.currentDeath.key() != null
            && voidId().equals(ClientCore.currentDeath.key().damageId), 100);
        t.check("death panel data: the ignored killing blow is no key", () -> ClientCore.formatter().shown(ClientCore.currentDeath).key() == null, null);
        t.sleep(30);
        t.screenshot("whm_ignore_deathscreen");
        t.act(p::respawn);
        t.waitFor("respawned", () -> p.health() > 0f && p.noScreen(), 200);
        t.waitFor("respawn summary in chat", () -> has("Killing Blow") && has("/whm togglechat"), 100);
        t.check("summary: killing blow from the death message, not Void", () -> !has("Void") && !has("Killing Blow: Unknown"), (Supplier<?>) t::chatText);
        t.check("summary total leaves out the void and magic", () -> has(expectedTotal(ClientCore.currentDeath.records, ClientCore.currentDeath.time, true)),
            (Supplier<?>) () -> expectedTotal(ClientCore.currentDeath.records, ClientCore.currentDeath.time, true) + " / " + t.chatText());
        t.cmd("/whm last", "Death Recap", 60);
        t.sleep(3);
        t.check("/whm last: no Void line, total without it", () -> !has("Void") && !has("Magic / Poison")
            && has(expectedTotal(ClientCore.currentDeath.records, ClientCore.currentDeath.time, true)), (Supplier<?>) t::chatText);
        t.cmd("/whm copyrecap", "Death recap copied", 40);
        t.waitFor("[Copy Recap] text without Void, with the shown total", () -> p.clipboard().contains("Killing Blow") && !p.clipboard().contains("Void")
            && p.clipboard().contains(expectedTotal(ClientCore.currentDeath.records, ClientCore.currentDeath.time, true)), 40);
        t.cmd("/whm template preview summary", "Template preview", 60);
        t.sleep(3);
        t.check("template preview: an ignored killing blow shows the sample", () -> has("showing a sample death") && !has("Void"), (Supplier<?>) t::chatText);
        t.cmd("/whm stats", "Deaths: 1", 60);
        t.sleep(3);
        t.check("/whm stats: the personally ignored cause is not listed", () -> !has("Void") && !has("Top causes") && !has("No deaths recorded yet."),
            (Supplier<?>) t::chatText);
        t.sleep(80); // respawn invulnerability

        // ---- pack rule ignore (server): magic and void, personal list empty
        t.act(() -> {
            unmute();
            dir().mkdirs();
            String rules = "{\n \"rules\": [\n"
                + "  {\"match\": \"" + magic() + "\", \"then\": {\"ignore\": true}},\n"
                + "  {\"match\": \"" + voidId() + "\", \"then\": {\"ignore\": true}}\n"
                + " ]\n}\n";
            try {
                Files.write(new File(dir(), "rules.json").toPath(), rules.getBytes(StandardCharsets.UTF_8));
            } catch (Exception ex) {
                throw new RuntimeException(ex);
            }
        });
        t.cmd("/whm reload", "reloaded", 60);
        t.check("2 rules loaded, personal list empty", () -> V13RulesPlan.fileRules() == 2 && !WhmConfig.client.ignoredDamageIds.contains(magic()),
            (Supplier<?>) () -> V13RulesPlan.fileRules());
        final double[] taken = {0};
        t.srv(Act.HEAL);
        t.act(() -> taken[0] = Stats.of(p.playerId()).damageTaken);
        t.hit(Act.MAGIC, 3f);
        t.check("/whm stats damage taken: the ignored magic hit adds nothing", () -> Math.abs(Stats.of(p.playerId()).damageTaken - taken[0]) < 0.01,
            (Supplier<?>) () -> taken[0] + " -> " + Stats.of(p.playerId()).damageTaken);
        t.hit(Act.ZOMBIE, 2f);
        t.check("/whm stats damage taken: a shown hit adds", () -> Stats.of(p.playerId()).damageTaken > taken[0] + 0.5,
            (Supplier<?>) () -> taken[0] + " -> " + Stats.of(p.playerId()).damageTaken);
        t.hit(Act.GENERIC, 2f);
        history("rule ignore");
        t.cmd("/whm stats", "Deaths: 1", 60);
        t.sleep(3);
        t.check("/whm stats: the death counts, the ignored cause is not listed", () -> !has("Void") && !has("Top causes") && !has("No deaths recorded yet."),
            (Supplier<?>) t::chatText);

        // ---- clean up
        t.act(() -> {
            PackEditorPlan.deleteTree(dir());
            unmute();
        });
        t.cmd("/whm reload", "reloaded", 60);
        t.check("clean after the ignore plan", () -> V13RulesPlan.fileRules() == 0 && !WhmConfig.client.ignoredDamageIds.contains(magic())
            && !WhmConfig.client.ignoredDamageIds.contains(voidId()), null);
        t.cmd("/whm stats", "Deaths: 1", 60);
        t.sleep(3);
        t.check("/whm stats lists Void again without the rule", () -> has("Top causes") && has("Void"), (Supplier<?>) t::chatText);
    }
}
