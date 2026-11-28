package io.github.junjun1z.whathitme.api;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import io.github.junjun1z.whathitme.core.script.ScriptRegistry;
import io.github.junjun1z.whathitme.core.script.ScriptReads;

/**
 * Entry point of the What Hit Me? API (server side). Thread: call from the server thread or while scripts load.
 *
 * <p>Players can be given as the version's player object, a {@link java.util.UUID}, a name or a {@link WhmPlayer}.
 */
public final class WhatHitMeApi {

    /** 1 = What Hit Me? 1.3.0, 2 = 2.0.0 (rules with then / else, settings and locks; the map functions are gone) */
    public static final int API_VERSION = 2;

    /** Event names for {@link #listen(String, String, WhmListener)} */
    public static final String DAMAGE_RECORDED = "damageRecorded";
    public static final String DEATH = "death";
    public static final String RESPAWN = "respawn";
    public static final String ALERT = "alert";

    private WhatHitMeApi() {}

    // registration

    /** A condition for rules: {@code script:<name>} ("!" negates). Names are case-insensitive. */
    public static void registerCondition(String owner, String name, String description, ScriptCondition condition) {
        ScriptRegistry.condition(owner, name, description, condition);
    }

    /** A template variable {@code {script:<name>}}. Names are case-insensitive (letters, digits, _ . -). */
    public static void registerVariable(String owner, String name, String description, ScriptVariable variable) {
        ScriptRegistry.variable(owner, name, description, variable);
    }

    /** Listens to {@link DamageRecordedEvent}, {@link DeathEvent}, {@link RespawnEvent} or {@link AlertEvent} */
    public static <E extends WhmEvent> void listen(String owner, Class<E> type, WhmListener<? super E> listener) {
        ScriptRegistry.listen(owner, ScriptRegistry.eventName(type), listener);
    }

    /** Like {@link #listen(String, Class, WhmListener)} with the event name ("damageRecorded", "death", "respawn", "alert") */
    public static void listen(String owner, String event, WhmListener<? extends WhmEvent> listener) {
        ScriptRegistry.listen(owner, event, listener);
    }

    /** Lock groups for {@link #lock(String, String, String)} */
    public static final String LOCK_COMMANDS = "commands";
    public static final String LOCK_PERSONAL = "personal";
    public static final String LOCK_TEMPLATES = "templates";

    /** A template of an output (hover, line, summary, alert, copy); replaces the pack files' template of that output */
    public static void addTemplate(String owner, String output, List<String> lines) {
        ScriptRegistry.entry(owner, "template", output, lines == null ? "" : String.join("\n", lines));
    }

    /**
     * A rule (an object of the pack "rules" list: match, if / any / unless, then, else, memo), added after the rules of the
     * pack files: the pack files' rules come first (priority = list order)
     */
    public static void addRule(String owner, Map<String, Object> rule) {
        ScriptRegistry.rule(owner, rule);
    }

    /** A rule as JSON text */
    public static void addRule(String owner, String json) {
        ScriptRegistry.rule(owner, json);
    }

    /**
     * A pack setting: the value (null = keep the current one) and whether players may change it. Replaces the pack files'
     * entry of that key.
     */
    public static void setSetting(String owner, String key, Object value, boolean locked) {
        Map<String, Object> v = new java.util.LinkedHashMap<>();
        if (value != null && !String.valueOf(value).trim().isEmpty()) v.put("value", ScriptRegistry.plain(value));
        if (locked) v.put("locked", true);
        ScriptRegistry.entry(owner, "setting", key, v);
    }

    /**
     * A setting with unlock conditions (2.0): a display switch key or "command.&lt;name&gt;" and its object, e.g.
     * {"if": ["stage:armor"], "value": true, "locked": true, "else": {"value": false, "locked": true}, "message": "..."}
     * or for a command {"if": ["stage:stats"], "value": "all", "else": {"value": "none"}} ("all", "op", "none").
     * The server decides it per player. Replaces the pack files' entry of that key.
     */
    public static void setSettingRule(String owner, String key, Map<String, Object> rule) {
        if (rule == null) return;
        ScriptRegistry.entry(owner, "setting", key, ScriptRegistry.plain(rule));
    }

    /** {@link #setSettingRule(String, String, Map)} with the object as JSON text */
    public static void setSettingRule(String owner, String key, String json) {
        Object o;
        try {
            o = io.github.junjun1z.whathitme.core.data.Json.parse(json == null ? "" : json);
        } catch (RuntimeException e) {
            io.github.junjun1z.whathitme.core.Platform.log.warn("What Hit Me? script " + owner + ": setSettingRule " + key + ": " + e.getMessage(), null);
            return;
        }
        if (o instanceof Map) ScriptRegistry.entry(owner, "setting", key, o);
    }

    /**
     * Turns a command off for everyone ({@link #LOCK_COMMANDS}: history, last, snapshot, effects, stats, search, togglechat,
     * template, config, inspect, test; same as setSetting("command.&lt;name&gt;", "none", false)), locks a personal feature
     * ({@link #LOCK_PERSONAL}: renames, hints, ignore, templates) or a template output ({@link #LOCK_TEMPLATES}: hover, line,
     * summary, alert, copy)
     */
    public static void lock(String owner, String group, String name) {
        if (group == null || name == null) return;
        ScriptRegistry.entry(owner, "lock", group.trim().toLowerCase(java.util.Locale.ROOT) + ":" + name.trim().toLowerCase(java.util.Locale.ROOT), "");
    }

    /** Switches a template variable off: it renders empty everywhere */
    public static void disableVariable(String owner, String name) {
        ScriptRegistry.entry(owner, "variableOff", name, "");
    }

    /**
     * A hook run on every rebuild (server start, /whm reload, the script mod's reload); what it registers is removed
     * before the next rebuild. A hook of the same owner and name replaces the old one.
     */
    public static void onRegister(String owner, Runnable hook) {
        ScriptRegistry.hook(owner, hook);
    }

    /** Removes everything the owner registered (hooks stay; see {@link #removeHooks}) */
    public static void clear(String owner) {
        ScriptRegistry.clear(owner);
    }

    public static void removeHooks(String owner) {
        ScriptRegistry.removeHooks(owner);
    }

    /** Removes the registrations made by hooks and runs every hook again */
    public static void rebuild() {
        ScriptRegistry.rebuild();
    }

    /**
     * {@link #rebuild()} on the next server tick, for script mods that only announce a reload before their scripts run.
     * Nothing happens while no server runs (the server start rebuilds anyway).
     */
    public static void rebuildLater() {
        ScriptRegistry.rebuildLater();
    }

    // reading

    /** The player, null when not online or no server runs */
    public static WhmPlayer player(Object player) {
        return ScriptReads.player(player);
    }

    /** The last death of an online player, null = none */
    public static WhmDeath lastDeath(Object player) {
        return ScriptReads.lastDeath(player);
    }

    /** The newest n records of an online player, oldest first */
    public static List<WhmDamage> history(Object player, int n) {
        return ScriptReads.history(player, n);
    }

    /** Statistics of an online player, null when unknown */
    public static WhmStats stats(Object player) {
        return ScriptReads.stats(player);
    }

    /** What a death from this damage id (and attacker entity id, may be null) would show for the player (may be null) */
    public static WhmTestResult test(Object player, String damageId, String entityId) {
        return ScriptReads.test(player, damageId, entityId, Collections.<String>emptyList());
    }

    /** Like {@link #test(Object, String, String)}, treating these conditions as fulfilled ("!x" = not fulfilled) */
    public static WhmTestResult test(Object player, String damageId, String entityId, Collection<String> assume) {
        return ScriptReads.test(player, damageId, entityId, assume);
    }

    /** Every registration (conditions, variables, listeners, runtime pack entries, hooks) */
    public static List<WhmRegistration> registrations() {
        return ScriptRegistry.registrations();
    }
}
