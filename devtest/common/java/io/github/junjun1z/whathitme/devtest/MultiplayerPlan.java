package io.github.junjun1z.whathitme.devtest;

import java.util.Arrays;
import java.util.function.Supplier;

import io.github.junjun1z.whathitme.core.client.ClientCore;
import io.github.junjun1z.whathitme.core.config.WhmConfig;
import io.github.junjun1z.whathitme.core.data.DamageRecord;
import io.github.junjun1z.whmdriver.VanillaCommands;

/**
 * Multiplayer test against a dedicated server (the player must be op). "mp-mod": the server has What Hit Me?,
 * "mp-nomod": it does not (client fallback, [Client Est.]).
 */
final class MultiplayerPlan {

    private final SelfTest t;
    private final DevPort p;
    private final VanillaCommands vc;

    MultiplayerPlan(SelfTest t) {
        this.t = t;
        this.p = t.port;
        this.vc = VanillaCommands.of(p.mcVersion());
    }

    private void say(String c) {
        // a few old-version commands are several commands (VanillaCommands)
        for (String one : c.split("\n")) {
            t.act(() -> p.say(one));
            t.sleep(3);
        }
    }

    private static boolean fallbackHas(String id) {
        for (DamageRecord r : ClientCore.FALLBACK.records()) if (r.damageId.equals(id)) return true;
        return false;
    }

    /** Op with the mod; a second player "Alex" (no mod, not op) is online at the same time */
    void planTwo() {
        t.waitFor("connected to the server", p::connected, 2400);
        t.waitFor("second player Alex online", () -> p.inPlayerList("Alex"), 6000);
        t.sleep(300);
        say("/kill Alex");
        t.sleep(60);
        t.clearChat();
        t.act(() -> p.command("/whm inspect Alex"));
        t.waitFor("op inspects Alex: death recap", () -> t.chatHas("Death Recap of Alex"), 100);
        t.sleep(10);
        t.check("inspect Alex: history and no [Copy ID] / [Mute]", () -> t.chatHas("Damage History of Alex") && !t.chatHas("[Copy ID]"), (Supplier<?>) t::chatText);
        t.check("tab completion of inspect lists both players", () -> ClientCore.complete(new String[] {"inspect", ""}).containsAll(Arrays.asList("Alex", p.playerName())),
            null);
        t.cmd("/whm server inspect Alex", "Death Recap of Alex", 100);
        t.sleep(20);
    }

    void plan(boolean serverMod) {
        t.waitFor("connected to the server", p::connected, 2400);
        t.sleep(80);
        t.act(() -> t.autoRespawn = true);
        if (!serverMod) t.act(() -> WhmConfig.common.set("historySize", "5"));
        t.check("server has mod = " + serverMod, () -> ClientCore.serverHasMod == serverMod, (Supplier<?>) () -> "serverHasMod=" + ClientCore.serverHasMod);
        say("/gamemode survival");
        say("/difficulty normal");
        say("/gamerule keepInventory true");
        say("/gamerule doMobSpawning false");
        say("/time set 6000");
        say(vc.killNonPlayers());
        say(vc.effectClear());
        say(vc.effect("instant_health", 1, 10));
        t.sleep(20);
        // fall
        say("/tp @p ~ ~12 ~");
        t.sleep(80);
        if (!serverMod) t.check("fallback: fall estimated", () -> fallbackHas(SelfTest.id("fall")), (Supplier<?>) t::chatText);
        // fire
        say("/setblock ~ ~ ~ fire");
        t.sleep(50);
        say("/setblock ~ ~ ~ air");
        say(vc.effect("fire_resistance", 10, 0));
        t.sleep(30);
        say(vc.effect("instant_health", 1, 10));
        // poison
        say(vc.effect("poison", 3, 1));
        t.sleep(80);
        // mob with a sword (resistance so the mobs cannot kill the player yet)
        say(vc.effect("resistance", 60, 3));
        say(vc.summonZombieWithSword("~2 ~ ~"));
        t.sleep(100);
        say(vc.killType("zombie"));
        say(vc.effect("instant_health", 1, 10));
        // arrow with owner
        say(vc.summonSkeletonWithBow("~6 ~ ~"));
        t.sleep(200);
        say(vc.killType("skeleton"));
        say(vc.effect("instant_health", 1, 10));
        // explosion
        say(vc.summonCreeperFuse0("~1 ~ ~"));
        t.sleep(40);
        say(vc.effect("instant_health", 1, 10));
        t.sleep(20);
        if (!serverMod) {
            // more separate lines than historySize (5): falls more than the merge window apart
            for (int i = 0; i < 3; i++) {
                say("/tp @p ~ ~8 ~");
                t.sleep(90);
            }
        }
        t.cmd("/whm", serverMod ? "Damage History" : "[Client Est.]", 80);
        if (serverMod) {
            t.check("history (server): fall, mob (zombie or skeleton arrow), explosion, magic", () -> t.chatHas("Fall") && (t.chatHas("Zombie") || t.chatHas("Skeleton"))
                && t.chatHas("Explosion") && t.chatHas("Magic"), (Supplier<?>) t::chatText);
        } else {
            t.check("history (fallback): entries estimated", () -> ClientCore.FALLBACK.records().size() >= 3, (Supplier<?>) t::chatText);
            t.check("fallback history respects historySize = 5", () -> ClientCore.FALLBACK.records().size() == 5,
                (Supplier<?>) () -> "records=" + ClientCore.FALLBACK.records().size());
        }
        t.cmd("/whm effects", "Active Effects", 60);
        t.cmd("/whm search fall", "Search: fall", 60);
        // totem (1.11+)
        if (vc.hasTotem()) {
            say(vc.effectClear());
            say(vc.effect("instant_health", 1, 10));
            t.sleep(10);
            t.clearChat();
            say(vc.totemOffhand());
            t.sleep(10);
            say(vc.effect("instant_damage", 1, 5));
            t.waitFor("totem alert", () -> t.chatHas("Totem of Undying saved you"), 100);
            t.sleep(20);
        }
        say(vc.effectClear());
        // death
        t.act(() -> t.autoRespawn = false);
        t.clearChat();
        say(vc.killSelf());
        t.waitFor("death screen", p::deathScreen, 100);
        t.waitFor("death recap available", () -> ClientCore.currentDeath != null && ClientCore.currentDeath.key() != null, 100);
        if (serverMod) {
            t.check("killing blow = " + SelfTest.id("outOfWorld") + " or generic_kill (accurate)", () -> {
                String id = ClientCore.currentDeath.key().damageId;
                return SelfTest.id("outOfWorld").equals(id) || "minecraft:generic_kill".equals(id);
            }, (Supplier<?>) () -> ClientCore.currentDeath.key().damageId);
        } else {
            t.check("killing blow estimated", () -> ClientCore.currentDeath.key().has(DamageRecord.ESTIMATED), null);
        }
        t.sleep(30);
        t.screenshot("whm_selftest_" + (serverMod ? "mpmod" : "mpnomod") + "_death");
        t.act(p::respawn);
        t.waitFor("respawned", () -> p.health() > 0f && p.noScreen(), 200);
        t.waitFor("respawn summary", () -> t.chatHas("Killing Blow"), 100);
        t.act(() -> t.info("summary: " + t.chatText().replace('\n', '|')));
        if (serverMod && p.v13()) {
            t.check("server protocol 3", () -> ClientCore.serverInfo != null && ClientCore.serverInfo.protocol == 4, null);
            t.check("server pack death message replaced the vanilla one (if the server pack has one)", () -> PackQ.noDeathMessages()
                || t.chatHas("WHMT-DM " + p.playerName()), (Supplier<?>) t::chatText);
            t.check("server pack summary template (if the server pack has one)", () -> !ClientCore.serverTemplates.containsKey("summary") || t.chatHas("WHMT-SUM"),
                (Supplier<?>) t::chatText);
            t.act(() -> t.info("server pack: templates " + ClientCore.serverTemplates.keySet() + ", death messages " + PackQ.names().keySet()));
        }
        t.cmd("/whm last", "Death Recap", 60);
        if (vc.hasTotem()) t.cmd("/whm snapshot 1", "Totem of Undying", 60);
        t.clearChat();
        t.then(() -> {
            p.command("/whm inspect " + p.playerName());
            return true;
        });
        t.waitFor("/whm inspect", () -> t.chatHas(serverMod ? "Death Recap of" : "needs What Hit Me? on the server"), 60);
        if (serverMod) {
            t.sleep(5);
            t.check("inspect output has no [Copy ID] / [Mute]", () -> t.chatHas("Damage History of") && !t.chatHas("[Copy ID]"), (Supplier<?>) t::chatText);
            t.cmd("/whm config chatHistoryLines 3", "Saved", 40);
            t.cmd("/whm server history", "Damage History", 60);
            t.sleep(5);
            t.check("dedicated server /whm history uses 15 lines (not the client's 3)", () -> t.countLines("[Copy ID]") >= 4,
                (Supplier<?>) () -> "lines=" + t.countLines("[Copy ID]"));
            t.cmd("/whm config chatHistoryLines 15", "Saved", 40);
        }
        if (serverMod) t.cmd("/whm server history", "Damage History", 60);
        t.cmd("/whm reload", "reloaded", 40);
        if (!serverMod) t.act(() -> WhmConfig.common.set("historySize", "50"));
        if (serverMod && p.rules13()) rules13();
        if (p.v12()) v12(serverMod);
        t.sleep(20);
    }

    /** /whm test of the void id, made when the step runs (the id mapping is installed after the plan is built) */
    private void testVoid() {
        t.clearChat();
        t.act(() -> p.command("/whm test " + SelfTest.id("outOfWorld")));
        t.waitFor("/whm test <void id>", () -> t.chatHas("Chat preview"), 60);
    }

    /** Before 1.9 (no entity tags) the server pack uses "score:whmt_mp>=1" instead of the tag */
    private String tag(boolean add, String tag) {
        if (!vc.atLeast(1, 9, 0)) return "/scoreboard players set @p " + tag + " " + (add ? 1 : 0);
        return vc.atLeast(1, 13, 0) ? "/tag @p " + (add ? "add " : "remove ") + tag : "/scoreboard players tag @p " + (add ? "add " : "remove ") + tag;
    }

    /** 1.3 rules on a dedicated server; the server pack (test script) has a rule "if tag:whmt_mp" named WHMT-MP-RULE */
    private void rules13() {
        if (!vc.atLeast(1, 9, 0)) {
            say("/scoreboard objectives add whmt_mp dummy");
            t.sleep(10);
        }
        say(tag(false, "whmt_mp"));
        t.sleep(10);
        testVoid();
        t.check("mp rules: no tag, rule not applied", () -> !t.chatHas("Name: WHMT-MP-RULE"), (Supplier<?>) t::chatText);
        say(tag(true, "whmt_mp"));
        t.sleep(10);
        testVoid();
        t.check("mp rules: tag condition of the dedicated server player", () -> t.chatHas("Name: WHMT-MP-RULE") && t.chatHas("Hidden: attacker"),
            (Supplier<?>) t::chatText);
        t.cmd("/whm last", "WHMT-MP-RULE", 60);
        t.check("mp rules: the earlier death is shown with the rule now (evaluated per output)", () -> t.chatHas("WHMT-MP-RULE"), (Supplier<?>) t::chatText);
        say(tag(false, "whmt_mp"));
        t.sleep(10);
        t.cmd("/whm last", "Death Recap", 60);
        t.check("mp rules: tag removed, rule gone", () -> !t.chatHas("WHMT-MP-RULE"), (Supplier<?>) t::chatText);
        // let the server's chat spam counter go down: the 1.2 checks de-op the player (ops are exempt from the spam kick)
        t.sleep(160);
    }

    /** 1.2 checks; with the server mod the player is de-opped at the end (the test script ops it again) */
    private void v12(boolean serverMod) {
        t.cmd("/whm copyrecap", "Death recap copied", 40);
        t.waitFor("copy recap has the equipment block", () -> p.clipboard().contains("## Equipment") && p.clipboard().contains("Max health"), 40);
        t.check("copy recap has no button labels", () -> !p.clipboard().contains("[Copy ID]") && !p.clipboard().contains("[Copy Recap]"), (Supplier<?>) p::clipboard);
        // chat buttons: the click hook runs them on the client; a click that still reaches a server with the mod comes back
        t.clearChat();
        t.act(() -> io.github.junjun1z.whathitme.core.client.ClientCore.chatClick("/whm copy whmt:clicked"));
        t.waitFor("chat click hook: [Copy ID] copies on the client", () -> "whmt:clicked".equals(p.clipboard()), 40);
        if (serverMod) {
            t.clearChat();
            t.act(() -> p.clickToServer("/whm mute minecraft:fall"));
            t.waitFor("[Mute] sent to the server comes back to the client list", () -> io.github.junjun1z.whathitme.core.config.WhmConfig.client.ignoredDamageIds
                .contains("minecraft:fall"), 60);
            t.act(() -> p.clickToServer("/whm mute minecraft:fall"));
            t.waitFor("[Mute] again removes it", () -> !io.github.junjun1z.whathitme.core.config.WhmConfig.client.ignoredDamageIds.contains("minecraft:fall"), 60);
        }
        if (!serverMod) {
            t.cmd("/whm stats", "Death Statistics", 60);
            t.check("local stats counted the death", () -> t.chatHas("Deaths: "), (Supplier<?>) t::chatText);
            return;
        }
        t.check("server protocol 2", () -> ClientCore.serverInfo != null && ClientCore.serverInfo.protocol >= 2, null);
        t.check("death recap from the server carries the equipment", () -> ClientCore.currentDeath != null && ClientCore.currentDeath.gear != null, null);
        t.cmd("/whm stats", "Death Statistics", 60);
        t.cmd("/whm test minecraft:lava", "Chat preview", 60);
        // 2.0.0: server answers reuse the cached options; a too long ignore list warns once
        final int[] builds = {0};
        final String[][] saved = {new String[0]};
        final java.util.List<String> longList = new java.util.ArrayList<>();
        for (int i = 0; i < 600; i++) longList.add(String.format("whmtfill:padding_%04d", i));
        t.act(() -> builds[0] = ClientCore.optionsBuilds);
        t.cmd("/whm history", "Damage History", 60);
        t.cmd("/whm last", "Death Recap", 60);
        t.check("mp: server answers reuse the cached options", () -> ClientCore.optionsBuilds == builds[0], (Supplier<?>) () -> builds[0] + " -> " + ClientCore.optionsBuilds);
        t.act(() -> {
            t.port.clearChat();
            saved[0] = io.github.junjun1z.whathitme.core.config.WhmConfig.client.list(io.github.junjun1z.whathitme.core.config.WhmConfig.IGNORED);
            io.github.junjun1z.whathitme.core.config.WhmConfig.client.setList(io.github.junjun1z.whathitme.core.config.WhmConfig.IGNORED, longList);
        });
        t.waitFor("mp: too long ignore list warns in chat", () -> t.chatHas("ignore list is too long"), 80);
        t.check("mp: warning names kept / all keys", () -> t.chatHas(io.github.junjun1z.whathitme.core.net.Packets.Request.ignoreKept(longList) + " of 600 keys"),
            (Supplier<?>) t::chatText);
        t.act(() -> io.github.junjun1z.whathitme.core.config.WhmConfig.client.toggleIgnore("whmtfill:padding_0001"));
        t.sleep(50);
        t.check("mp: the warning is shown once", () -> t.countLines("ignore list is too long") == 1, (Supplier<?>) t::chatText);
        t.act(() -> io.github.junjun1z.whathitme.core.config.WhmConfig.client.setList(io.github.junjun1z.whathitme.core.config.WhmConfig.IGNORED,
            new java.util.ArrayList<>(java.util.Arrays.asList(saved[0]))));
        t.sleep(30);
        t.act(() -> p.say("/deop " + p.playerName()));
        t.sleep(40);
        // 2.0.0: personal names only in personal mode; operator tools hidden from players
        t.cmd("/whm rename minecraft:fall WHMT-PERSONAL-MP", "Unknown subcommand", 40);
        t.cmd("/whm server reload", "operator permission", 60);
        t.cmd("/whm test minecraft:lava", "operator permission", 40);
        t.cmd("/whm stats", "Death Statistics", 60);
        t.cmd("/whm config showTimestamp", "showTimestamp = ", 40);
        t.cmd("/whm config historySize 20", "operator permission", 40);
        t.cmd("/whm search fall", "Search: fall", 60);
        // help and completion of a non-operator: operator commands and /whm pack hidden
        if (ClientCore.port.knowsOpLevel()) {
            t.waitFor("client knows it is no operator", () -> !ClientCore.port.hasOpPermission(), 100);
            t.check("non-op: completion hides inspect / test / reload / pack", () -> {
                java.util.List<String> c = ClientCore.complete(new String[] {""});
                return !c.contains("inspect") && !c.contains("test") && !c.contains("reload") && !c.contains("pack") && c.contains("history") && c.contains("server");
            }, (Supplier<?>) () -> ClientCore.complete(new String[] {""}));
            t.clearChat();
            t.cmd("/whm help", "What Hit Me? commands", 40);
            t.check("non-op: help hides /whm reload, inspect and pack", () -> !t.chatHas("/whm reload") && !t.chatHas("/whm inspect") && !t.chatHas("/whm pack") && t.chatHas("/whm history"),
                (Supplier<?>) t::chatText);
        }
    }
}
