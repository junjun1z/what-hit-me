package io.github.junjun1z.whathitme.integration.minetweaker;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import io.github.junjun1z.whathitme.api.AlertEvent;
import io.github.junjun1z.whathitme.api.DamageRecordedEvent;
import io.github.junjun1z.whathitme.api.DeathEvent;
import io.github.junjun1z.whathitme.api.RespawnEvent;
import io.github.junjun1z.whathitme.api.WhatHitMeApi;
import io.github.junjun1z.whathitme.api.WhmPlayer;
import io.github.junjun1z.whathitme.api.WhmStats;
import io.github.junjun1z.whathitme.api.WhmTestResult;

import minetweaker.api.player.IPlayer;
import stanhebben.zenscript.annotations.ZenClass;
import stanhebben.zenscript.annotations.ZenMethod;

/**
 * MineTweaker 3 / CraftTweaker 3.x (Minecraft 1.7.10 - 1.11.2, ZenScript 1): mods.whathitme.WhatHitMe. Registered by
 * WhatHitMeMT only when MineTweaker is loaded. The scripts run at server start and on /minetweaker reload; everything they
 * registered is removed before each run.
 */
@ZenClass("mods.whathitme.WhatHitMe")
public class WhatHitMeZS {

    public static final String OWNER = "minetweaker";

    private static final List<IRegisterHandler> HOOKS = new ArrayList<>();

    private WhatHitMeZS() {}

    /** MineTweaker is about to run the scripts again */
    static void reloading() {
        synchronized (HOOKS) {
            HOOKS.clear();
        }
        WhatHitMeApi.clear(OWNER);
    }

    @ZenMethod
    public static void condition(String name, IPlayerCondition fn) {
        condition(name, "", fn);
    }

    @ZenMethod
    public static void condition(String name, String description, IPlayerCondition fn) {
        WhatHitMeApi.registerCondition(OWNER, name, description, p -> fn.test(ZenPlayer.of(p)));
    }

    @ZenMethod
    public static void variable(String name, IPlayerVariable fn) {
        variable(name, "", fn);
    }

    @ZenMethod
    public static void variable(String name, String description, IPlayerVariable fn) {
        WhatHitMeApi.registerVariable(OWNER, name, description, (p, d) -> fn.value(ZenPlayer.of(p), ZenDamage.of(d)));
    }

    /** A pack setting: value ("" = keep) and whether players may change it */
    @ZenMethod
    public static void setSetting(String key, String value, boolean locked) {
        WhatHitMeApi.setSetting(OWNER, key, value, locked);
    }

    /** A setting with unlock conditions: key and its JSON object (if / any / unless, value, locked, else, message) */
    @ZenMethod
    public static void setSettingRule(String key, String json) {
        WhatHitMeApi.setSettingRule(OWNER, key, json);
    }

    /** Locks a command, a personal feature or a template output (group: commands, personal, templates) */
    @ZenMethod
    public static void addLock(String group, String name) {
        WhatHitMeApi.lock(OWNER, group, name);
    }

    /** Switches a template variable off (renders empty everywhere) */
    @ZenMethod
    public static void disableVariable(String name) {
        WhatHitMeApi.disableVariable(OWNER, name);
    }

    @ZenMethod
    public static void addTemplate(String output, String[] lines) {
        WhatHitMeApi.addTemplate(OWNER, output, Arrays.asList(lines));
    }

    /** A rule as JSON text */
    @ZenMethod
    public static void addRule(String json) {
        WhatHitMeApi.addRule(OWNER, json);
    }

    /** function() { ... } run on every rebuild; what it registers is removed before the next one */
    @ZenMethod
    public static void onRegister(IRegisterHandler fn) {
        synchronized (HOOKS) {
            HOOKS.add(fn);
        }
        WhatHitMeApi.onRegister(OWNER, () -> {
            List<IRegisterHandler> l;
            synchronized (HOOKS) {
                l = new ArrayList<>(HOOKS);
            }
            for (IRegisterHandler h : l) h.register(ZenApi.INSTANCE);
        });
    }

    @ZenMethod
    public static void onDamageRecorded(IDamageRecordedHandler fn) {
        WhatHitMeApi.listen(OWNER, DamageRecordedEvent.class, e -> fn.handle(new ZenDamageRecordedEvent(e)));
    }

    @ZenMethod
    public static void onDeath(IDeathHandler fn) {
        WhatHitMeApi.listen(OWNER, DeathEvent.class, e -> fn.handle(new ZenDeathEvent(e)));
    }

    @ZenMethod
    public static void onRespawn(IRespawnHandler fn) {
        WhatHitMeApi.listen(OWNER, RespawnEvent.class, e -> fn.handle(new ZenRespawnEvent(e)));
    }

    @ZenMethod
    public static void onAlert(IAlertHandler fn) {
        WhatHitMeApi.listen(OWNER, AlertEvent.class, e -> fn.handle(new ZenAlertEvent(e)));
    }

    @ZenMethod
    public static ZenDeath lastDeath(IPlayer player) {
        return ZenDeath.of(WhatHitMeApi.lastDeath(ZenEvents.nativePlayer(player)));
    }

    @ZenMethod
    public static ZenDamage[] history(IPlayer player, int n) {
        return ZenDamage.all(WhatHitMeApi.history(ZenEvents.nativePlayer(player), n));
    }

    @ZenMethod
    public static ZenResults.Stats stats(IPlayer player) {
        WhmStats s = WhatHitMeApi.stats(ZenEvents.nativePlayer(player));
        return s == null ? null : new ZenResults.Stats(s);
    }

    @ZenMethod
    public static ZenResults.TestResult test(IPlayer player, String damageId) {
        WhmTestResult r = WhatHitMeApi.test(ZenEvents.nativePlayer(player), damageId, null);
        return r == null ? null : new ZenResults.TestResult(r);
    }

    @ZenMethod
    public static ZenResults.TestResult test(IPlayer player, String damageId, String entityId) {
        WhmTestResult r = WhatHitMeApi.test(ZenEvents.nativePlayer(player), damageId, entityId);
        return r == null ? null : new ZenResults.TestResult(r);
    }

    /** Any rule condition for the player, e.g. "tag:boss_ready" or "!script:veteran" */
    @ZenMethod
    public static boolean check(IPlayer player, String condition) {
        WhmPlayer p = WhatHitMeApi.player(ZenEvents.nativePlayer(player));
        return p != null && p.check(condition);
    }
}
