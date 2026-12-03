package io.github.junjun1z.whathitme.core.server;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import io.github.junjun1z.whathitme.core.Platform;
import io.github.junjun1z.whathitme.core.Safe;
import io.github.junjun1z.whathitme.core.cmd.CommandText;
import io.github.junjun1z.whathitme.core.cmd.Completion;
import io.github.junjun1z.whathitme.core.cmd.TestPreview;
import io.github.junjun1z.whathitme.core.config.PackConfig;
import io.github.junjun1z.whathitme.core.config.WhmConfig;
import io.github.junjun1z.whathitme.core.config.WhmConfig.Flag;
import io.github.junjun1z.whathitme.core.data.CatalogCache;
import io.github.junjun1z.whathitme.core.data.Context;
import io.github.junjun1z.whathitme.core.data.DamageRecord;
import io.github.junjun1z.whathitme.core.data.DamageTracker;
import io.github.junjun1z.whathitme.core.data.Entry;
import io.github.junjun1z.whathitme.core.data.Gear;
import io.github.junjun1z.whathitme.core.data.HitFacts;
import io.github.junjun1z.whathitme.core.data.PlayerHistory;
import io.github.junjun1z.whathitme.core.data.SearchEngine;
import io.github.junjun1z.whathitme.core.data.Snapshot;
import io.github.junjun1z.whathitme.core.data.Stats;
import io.github.junjun1z.whathitme.core.data.MatchKey;
import io.github.junjun1z.whathitme.core.data.RuleMark;
import io.github.junjun1z.whathitme.core.net.Packets;
import io.github.junjun1z.whathitme.core.rules.Conditions;
import io.github.junjun1z.whathitme.core.rules.Rule;
import io.github.junjun1z.whathitme.core.rules.RuleEval;
import io.github.junjun1z.whathitme.core.script.ScriptRegistry;
import io.github.junjun1z.whathitme.core.script.Scripts;
import io.github.junjun1z.whathitme.core.text.DeathMessages;
import io.github.junjun1z.whathitme.core.text.DisplayOptions;
import io.github.junjun1z.whathitme.core.text.Fmt;
import io.github.junjun1z.whathitme.core.text.Msg;
import io.github.junjun1z.whathitme.core.text.RecapFormatter;
import io.github.junjun1z.whathitme.core.text.Txt;

/**
 * Everything the logical server does, independent of the loader: recording damage taken by players, death recaps,
 * totem / heavy-hit snapshots, death triggers, statistics, the network protocol and the server-side /whm command. The
 * loader calls the on* methods from its events (players only: every event handler returns on its first line for other
 * entities) on the server thread. No packet is sent for normal hits, and nothing runs per tick: the outcome of a lethal
 * or heavy hit is checked by a one-off task ({@link ServerPort#schedule}). Every entry point is guarded ({@link Safe}).
 */
public final class ServerCore {

    /** Lethal / heavy hits whose outcome (death, totem) is known after the current tick */
    private static final class Pending {
        final UUID id;
        final DamageRecord record;
        final boolean lethal;
        final boolean heavy;
        final int totems;
        /** Another mod cancelled the death event of this hit (Forge / NeoForge) */
        boolean cancelled;

        Pending(UUID id, DamageRecord record, boolean lethal, boolean heavy, int totems) {
            this.id = id;
            this.record = record;
            this.lethal = lethal;
            this.heavy = heavy;
            this.totems = totems;
        }
    }

    /** Damage from an entity the player hit at most this long ago counts as reflected */
    public static final long REFLECT_MS = 50;

    private static final List<Pending> PENDING = new ArrayList<>();
    /** "uuid|trigger" -> time it last ran */
    private static final Map<String, Long> TRIGGER_TIMES = new HashMap<>();
    /** The running server (null while none runs) */
    public static volatile ServerPort port;

    private ServerCore() {}

    public static DamageTracker tracker() {
        return DamageTracker.SERVER;
    }

    private static long mergeMs() {
        return (long) (WhmConfig.common.mergeWindowSeconds * 1000f);
    }

    /** A display switch for one player (unlock conditions decided); null = the server-wide value */
    private static boolean commonOn(PlayerHandle p, Flag f) {
        return (maskFor(p) & f.bit()) != 0;
    }

    private static HitFacts facts(Supplier<HitFacts> s) {
        return Safe.get("reading a damage source", s, HitFacts.unknown());
    }

    // ================================================================== combat

    /** Like {@link #onHurt(PlayerHandle, long, Object, float, float, float, boolean, boolean, int)} without armor tracking */
    public static void onHurt(UUID id, long tick, Object source, float amount, float absorption, float health, boolean blocking, boolean freshHit, int maxInvul) {
        Safe.run("hurt event", () -> hurt(id, null, tick, source, amount, absorption, health, blocking, freshHit, maxInvul));
    }

    /**
     * Damage is about to be applied, before armor (Forge LivingHurtEvent at the highest priority, Fabric ALLOW_DAMAGE).
     *
     * @param tick server game time
     * @param source the damage source object (only its identity is used, to match the following onDamage)
     * @param amount damage before armor
     * @param absorption current absorption amount
     * @param health current health
     * @param blocking the player is blocking with a shield
     * @param freshHit this hit starts new invulnerability frames (not a partial hit during i-frames)
     * @param maxInvul invulnerability ticks of a fresh hit (20 in vanilla)
     */
    public static void onHurt(PlayerHandle p, long tick, Object source, float amount, float absorption, float health, boolean blocking, boolean freshHit,
                              int maxInvul) {
        Safe.run("hurt event", () -> hurt(p.uuid(), p, tick, source, amount, absorption, health, blocking, freshHit, maxInvul));
    }

    private static void hurt(UUID id, PlayerHandle p, long tick, Object source, float amount, float absorption, float health, boolean blocking,
                             boolean freshHit, int maxInvul) {
        if (amount <= 0) return;
        PlayerHistory h = tracker().get(id);
        h.pendingRaw = amount;
        h.pendingAbsorption = absorption;
        h.pendingHealth = health;
        h.pendingSourceHash = System.identityHashCode(source);
        h.pendingTick = tick;
        h.pendingBlocking = blocking;
        h.pendingArmor = p != null && commonOn(p, Flag.ARMOR_BREAK) ? Safe.get("reading armor", p::armor, null) : null;
        // a fresh hit shortly after the previous one: i-frames were bypassed
        long since = tick - h.lastHurtTick;
        h.pendingIFrameBypass = freshHit && since >= 1 && since < maxInvul / 2;
        h.lastHurtTick = tick;
    }

    /** The player attacked an entity (reflected damage detection) */
    public static void onPlayerAttack(UUID player, String targetUuid) {
        Safe.run("attack event", () -> {
            PlayerHistory h = tracker().get(player);
            h.lastAttackUuid = targetUuid == null ? "" : targetUuid;
            h.lastAttackTime = System.currentTimeMillis();
        });
    }

    /**
     * Some mods cancel the hurt event and apply the damage their own way, so no damage event follows. Record those hits
     * with the amount they took over (Forge: LivingHurtEvent, lowest priority, receiveCanceled).
     */
    public static void onHurtCancelled(PlayerHandle p, long tick, Object source, float amount, Supplier<HitFacts> facts) {
        Safe.run("cancelled hurt event", () -> {
            PlayerHistory h = tracker().peek(p.uuid());
            if (h == null || h.pendingTick != tick || h.pendingSourceHash != System.identityHashCode(source)) return;
            h.pendingTick = Long.MIN_VALUE;
            float a = Math.max(0f, amount);
            if (a < WhmConfig.common.minDamageThreshold || a <= 0f) return;
            DamageRecord r = facts(facts).build(System.currentTimeMillis(), h.pendingRaw, a, 0f, 0, p.health(), p.maxHealth(),
                Safe.get("dimension", p::dimension, ""), "");
            h.add(r, mergeMs());
            tracker().catalog.register(r);
        });
    }

    /**
     * Health was (or is about to be) reduced (Forge LivingDamageEvent at the lowest priority, Fabric AFTER_DAMAGE /
     * ALLOW_DEATH).
     *
     * @param actual health lost (after armor, potions and absorption)
     * @param absorptionAfter absorption left after this hit
     * @param healthBefore health before this hit
     * @param facts reads the damage source; only called when the hit is recorded
     */
    public static void onDamage(PlayerHandle p, long tick, Object source, float actual, float absorptionAfter, float healthBefore, Supplier<HitFacts> facts) {
        Safe.run("damage event", () -> damage(p, tick, source, actual, absorptionAfter, healthBefore, facts));
    }

    private static void damage(PlayerHandle p, long tick, Object source, float actualIn, float absorptionAfter, float healthBefore, Supplier<HitFacts> facts) {
        PlayerHistory h = tracker().get(p.uuid());
        boolean match = h.pendingTick == tick && h.pendingSourceHash == System.identityHashCode(source);
        h.pendingTick = Long.MIN_VALUE;
        Gear.Item[] armorBefore = match ? h.pendingArmor : null;
        h.pendingArmor = null;
        float actual = Math.max(0f, actualIn);
        float absorbed = match ? Math.max(0f, h.pendingAbsorption - absorptionAfter) : 0f;
        float taken = actual + absorbed;
        WhmConfig.Common c = WhmConfig.common;
        long now = System.currentTimeMillis();
        if (armorBefore != null) armorBreaks(p, h, armorBefore, now);
        if (taken < c.minDamageThreshold || taken <= 0) return;
        float raw = match ? h.pendingRaw : -1f;
        int extra = 0;
        if (match && h.pendingBlocking) extra |= DamageRecord.THROUGH_SHIELD;
        if (match && h.pendingIFrameBypass) extra |= DamageRecord.IGNORES_IFRAMES;
        float max = p.maxHealth();
        HitFacts hf = facts(facts);
        if ("thorns".equals(hf.damageType)) extra |= DamageRecord.REFLECTED;
        if (hf.attacker != null && !h.lastAttackUuid.isEmpty() && h.lastAttackUuid.equals(hf.attacker.uuid) && now - h.lastAttackTime <= REFLECT_MS) {
            extra |= DamageRecord.REFLECTED;
        }
        String ctx = hf.attacker == null && commonOn(p, Flag.ENVIRONMENT) ? environment(p, h, hf, now) : "";
        DamageRecord r = hf.build(now, raw, actual, absorbed, extra, Math.max(0f, healthBefore - actual), max, Safe.get("dimension", p::dimension, ""), ctx);
        r = Scripts.recorded(p, r);
        if (r == null) return; // a script cancelled the recording
        DamageRecord stored = h.add(r, mergeMs());
        tracker().catalog.register(r);
        final DamageRecord rec = r;
        // ignored damage (pack rule, server-side personal list) stays out of the damage total of /whm stats
        if (!Safe.get("ignore check", () -> options(p, false).ignored(rec), false)) {
            Stats.of(p.uuid()).addDamage(Math.min(taken, Math.max(0f, healthBefore) + absorbed)); // /kill deals Float.MAX_VALUE
        }
        boolean lethal = healthBefore - actual <= 0f;
        boolean heavy = max > 0 && taken >= c.heavyHitThreshold * max;
        if (lethal || heavy) pending(new Pending(p.uuid(), stored, lethal, heavy, p.totems()));
    }

    /** Merged repeated damage reads the world only on its first hit */
    private static String environment(PlayerHandle p, PlayerHistory h, HitFacts hf, long now) {
        DamageRecord last = h.lastDamage();
        if (last != null && last.damageId.equals(hf.damageId()) && !last.context.isEmpty() && now - last.time <= Math.max(mergeMs(), 1000L)) return last.context;
        return Safe.get("reading the environment", p::environment, "");
    }

    private static void armorBreaks(PlayerHandle p, PlayerHistory h, Gear.Item[] before, long now) {
        Gear.Item[] after = Safe.get("reading armor", p::armor, null);
        if (after == null) return;
        for (int i = 0; i < Math.min(4, Math.min(before.length, after.length)); i++) {
            if (before[i] != null && (after[i] == null || !after[i].id.equals(before[i].id))) addArmorBreak(p, h, before[i], i, now);
        }
    }

    private static void addArmorBreak(PlayerHandle p, PlayerHistory h, Gear.Item it, int slot, long now) {
        if (!commonOn(p, Flag.ARMOR_BREAK)) return;
        String type = "armorBroken." + Gear.SLOTS[Math.max(0, Math.min(3, slot))];
        for (DamageRecord r : h.recent(now, 500, 10)) if (r.has(DamageRecord.ARMOR_BREAK) && r.damageType.equals(type)) return;
        String ctx = new Context().add(Context.ARMOR, it.key, it.name, it.modId).toString();
        h.add(new DamageRecord(now, DamageRecord.ARMOR_BREAK_ID, type, "", "", "", "", it.modId, Platform.modName(it.modId), -1f, 0f, 0f,
            DamageRecord.ARMOR_BREAK, -1f, "", "", it.enchants, "", 1, p.health(), p.maxHealth(), "armor" + slot, it.id,
            Safe.get("dimension", p::dimension, ""), ctx), 0);
    }

    /**
     * An item of the player broke (Forge PlayerDestroyItemEvent). Only armor is recorded.
     *
     * @param slot 0 head, 1 chest, 2 legs, 3 feet
     */
    public static void onArmorBroken(PlayerHandle p, Gear.Item item, int slot) {
        Safe.run("item break event", () -> {
            if (item == null) return;
            addArmorBreak(p, tracker().get(p.uuid()), item, slot, System.currentTimeMillis());
        });
    }

    /**
     * Like {@link #onDamage}, for loaders that only see health and absorption after the hit (Fabric AFTER_DAMAGE, and
     * ALLOW_DEATH for lethal hits): the health lost is computed from the health saved by {@link #onHurt}. Does nothing
     * when the hit does not match the pending one (already recorded, or no onHurt).
     */
    public static void onDamageAfter(PlayerHandle p, long tick, Object source, float healthNow, float absorptionNow, Supplier<HitFacts> facts) {
        Safe.run("damage event", () -> {
            PlayerHistory h = tracker().peek(p.uuid());
            if (h == null || h.pendingTick != tick || h.pendingSourceHash != System.identityHashCode(source)) return;
            float before = h.pendingHealth;
            damage(p, tick, source, Math.max(0f, before - Math.max(0f, healthNow)), absorptionNow, before, facts);
        });
    }

    private static void pending(Pending q) {
        ServerPort srv = port;
        if (srv != null && Safe.get("schedule", () -> srv.schedule(() -> Safe.run("hit outcome", () -> resolve(Collections.singletonList(q)))), false)) return;
        PENDING.add(q);
    }

    /**
     * The player died (Forge LivingDeathEvent at the lowest priority, Fabric AFTER_DEATH).
     *
     * @param facts reads the killing damage source (used when no hit was recorded just before)
     * @param deathMessageJson the vanilla death message as JSON ("" = none)
     */
    public static void onDeath(PlayerHandle p, Supplier<HitFacts> facts, String deathMessageJson) {
        Safe.run("death event", () -> death(p, facts, deathMessageJson));
    }

    private static void death(PlayerHandle p, Supplier<HitFacts> facts, String deathMessageJson) {
        UUID uid = p.uuid();
        PlayerHistory h = tracker().get(uid);
        long now = System.currentTimeMillis();
        DamageRecord last = h.lastDamage();
        final float healthAtDeath = Safe.get("health", p::health, 0f);
        float hpLeft = healthAtDeath;
        boolean recent = last != null && now - last.time <= 1500 && !last.has(DamageRecord.KILLING);
        // health-overhaul mods (First Aid) kill through a body part: health left at death, or the last hit was not lethal
        if (hpLeft <= 0.01f && recent && last.healthAfter > 0.01f && last.taken() > 0f) hpLeft = last.healthAfter;
        int vital = hpLeft > 0.01f ? DamageRecord.VITAL : 0;
        DamageRecord killing;
        if (recent) {
            killing = last.withFlags(DamageRecord.KILLING | vital);
            if (vital != 0) killing = killing.withHealthAfter(hpLeft);
            h.replace(last, killing);
        } else {
            // killed without a recorded hit (setHealth, a cancelled damage event, ...)
            HitFacts hf = facts(facts);
            String ctx = hf.attacker == null && commonOn(p, Flag.ENVIRONMENT) ? Safe.get("reading the environment", p::environment, "") : "";
            killing = hf.build(now, -1f, 0f, 0f, DamageRecord.KILLING | vital, vital != 0 ? hpLeft : 0f, p.maxHealth(), Safe.get("dimension", p::dimension, ""), ctx);
            h.add(killing, 0);
            tracker().catalog.register(killing);
        }
        WhmConfig.Common c = WhmConfig.common;
        List<DamageRecord> recs = h.recent(now, c.recapSeconds * 1000L, 30);
        int key = recs.indexOf(killing);
        if (key < 0) {
            recs.add(killing);
            key = recs.size() - 1;
        }
        Gear gear = Safe.get("reading equipment", () -> gear(p), null);
        Snapshot s = new Snapshot(Snapshot.DEATH, now, recs, key, deathMessageJson == null ? "" : deathMessageJson, gear);
        final Snapshot before = s;
        DamageRecord scripted = Safe.get("script death event", () -> Scripts.death(p, before), killing);
        if (scripted != killing) {
            h.replace(killing, scripted);
            recs.set(key, scripted);
            killing = scripted;
            s = new Snapshot(Snapshot.DEATH, now, recs, key, s.deathMessage, gear);
        }
        h.setLastDeath(s);
        h.summaryPending = true;
        h.lastHurtTick = Long.MIN_VALUE; // the respawned player starts without invulnerability frames
        for (int i = PENDING.size() - 1; i >= 0; i--) if (PENDING.get(i).id.equals(uid)) PENDING.remove(i);
        Stats st = Stats.of(uid);
        st.addDeath(killing);
        final DamageRecord kb = killing;
        Safe.run("death triggers", () -> runTriggers(p, kb, st, now));
        st.save();
        if (tracker().isModded(uid)) send(p, p, Packets.Recap.DEATH, "", 0, 0, s);
        final Snapshot dead = s;
        Safe.run("death message", () -> customDeathMessageToClients(p, kb, dead));
        ServerPort srv = port;
        if (srv != null && healthAtDeath <= 0.01f) Safe.get("schedule", () -> srv.schedule(() -> Safe.run("revive check", () -> reviveCheck(uid, dead))), false);
    }


    /** The pack's death message template for a killing blow (rules without conditions), null = vanilla message */
    public static String deathMessageTemplate(DamageRecord killing) {
        if (killing == null || WhmConfig.pack.rules.isEmpty()) return null;
        return RuleEval.of(null).resolve(killing).deathMessage;
    }

    private static RecapFormatter english() {
        return new RecapFormatter(Msg.ENGLISH, options(null, false));
    }

    /**
     * Forge / NeoForge: no event can change the vanilla death message, so players with the mod get the custom message
     * (they replace the vanilla chat line); the console gets a log line. Fabric replaces it itself (see
     * {@link #customDeathMessage}). The rules of the dead player decide (a hidden death message has a built-in text).
     */
    private static void customDeathMessageToClients(PlayerHandle p, DamageRecord killing, Snapshot s) {
        ServerPort srv = port;
        if (srv == null || srv.replacesDeathMessages()) return;
        RuleEval e = RuleEval.of(p);
        DamageRecord ruled = e.apply(killing);
        String choice = DeathMessages.choose(e, killing, ruled);
        if (choice == null) return;
        Txt msg = DeathMessages.render(english(), choice, ruled, p.name(), s.deathMessage);
        Platform.log.info("[What Hit Me?] Death message: " + Fmt.strip(msg.toPlain(Msg.ENGLISH_LANG)));
        List<DamageRecord> one = new ArrayList<>();
        one.add(killing);
        // the vanilla message stays in the packet: the client looks for that chat line
        Snapshot k = prepare(new Snapshot(Snapshot.DEATH, s.time, one, 0, s.deathMessage), e).withDeathMessage(s.deathMessage);
        String who = p.name() + "\n" + choice;
        for (UUID id : tracker().modded()) {
            PlayerHandle t = srv.player(id);
            if (t != null) Safe.run("death message packet", () -> deliver(t, new Packets.Recap(Packets.Recap.DEATH_MESSAGE, who, 0, 0, k, 3)));
        }
    }

    /**
     * Fabric: the custom death message (English, server side) used instead of the vanilla one for everyone, or null for
     * the vanilla message. Call where the vanilla message is built, after the lethal hit was recorded.
     */
    public static Txt customDeathMessage(PlayerHandle p, Supplier<HitFacts> facts) {
        return Safe.get("custom death message", () -> {
            PackConfig pack = WhmConfig.pack;
            if (pack.rules.isEmpty()) return null;
            PlayerHistory h = tracker().get(p.uuid());
            long now = System.currentTimeMillis();
            DamageRecord last = h.lastDamage();
            DamageRecord k;
            if (last != null && now - last.time <= 1500 && !last.has(DamageRecord.KILLING)) k = last.withFlags(DamageRecord.KILLING);
            else k = facts(facts).build(now, -1f, 0f, 0f, DamageRecord.KILLING, 0f, p.maxHealth(), Safe.get("dimension", p::dimension, ""), "");
            RuleEval e = RuleEval.of(p);
            DamageRecord ruled = e.apply(k);
            String choice = DeathMessages.choose(e, k, ruled);
            if (choice == null) return null;
            ServerPort srv = port;
            return DeathMessages.render(english(), choice, ruled, p.name(), "", srv != null && srv.translationFallback());
        }, null);
    }

    /** A snapshot as the player it belongs to may see it (rules of that player; a hidden death message gets its built-in text) */
    static Snapshot ruled(Snapshot s, RuleEval e, String victim) {
        if (s == null || e == null || !e.needed(s.records)) return s;
        DamageRecord raw = s.key();
        DamageRecord k = raw == null ? null : e.apply(raw);
        String json = "";
        if (k != null && k.hidden(RuleMark.H_DEATH_MESSAGE) && !s.deathMessage.isEmpty()) {
            String choice = DeathMessages.choose(e, raw, k);
            Txt t = DeathMessages.render(english(), choice, k, victim, s.deathMessage);
            json = DeathMessages.literalJson(Fmt.strip(t.toPlain(Msg.ENGLISH_LANG)));
        }
        return e.apply(s, json);
    }

    /** Health restored right after a death that was not cancelled: another mod revived the player */
    private static void reviveCheck(UUID uid, Snapshot dead) {
        ServerPort srv = port;
        PlayerHistory h = tracker().peek(uid);
        if (srv == null || h == null || h.lastDeath() != dead || !h.summaryPending) return;
        PlayerHandle p = srv.player(uid);
        if (p == null || !p.isAlive() || p.health() <= 0f) return;
        h.summaryPending = false;
        DamageRecord k = dead.key();
        if (k != null) prevented(p, h, k, Snapshot.PREVENTED, System.currentTimeMillis());
    }

    /**
     * LivingDeathEvent was cancelled by another mod (lowest priority, receiveCanceled): the player lives on. A lethal hit
     * just before becomes a "death prevented" snapshot when its outcome is checked; without one, the death source does.
     */
    public static void onDeathCancelled(PlayerHandle p, Supplier<HitFacts> facts) {
        Safe.run("cancelled death event", () -> {
            UUID uid = p.uuid();
            for (Pending q : PENDING) {
                if (q.id.equals(uid) && q.lethal) {
                    q.cancelled = true;
                    return;
                }
            }
            PlayerHistory h = tracker().get(uid);
            long now = System.currentTimeMillis();
            DamageRecord last = h.lastDamage();
            if (last != null && now - last.time <= 1500 && (last.has(DamageRecord.TOTEM) || last.healthAfter <= 0f)) return;
            DamageRecord r = facts(facts).build(now, -1f, 0f, 0f, 0, p.health(), p.maxHealth(), Safe.get("dimension", p::dimension, ""), "");
            h.add(r, 0);
            tracker().catalog.register(r);
            prevented(p, h, r, Snapshot.PREVENTED, now);
        });
    }

    private static Gear gear(PlayerHandle p) {
        double[] pos = p.position();
        boolean hasPos = pos != null && pos.length >= 3;
        return new Gear(p.dimension(), hasPos ? pos[0] : Double.NaN, hasPos ? pos[1] : Double.NaN, hasPos ? pos[2] : Double.NaN, p.maxHealth(), p.armor(),
            p.effects());
    }

    private static void runTriggers(PlayerHandle p, DamageRecord k, Stats st, long now) {
        ServerPort srv = port;
        if (srv == null) return;
        RuleEval.Resolved res = RuleEval.of(p).resolve(k);
        Rule.Triggers t = res.triggers;
        if (t == null) return;
        // {script:<name>} in the commands
        DamageRecord kv = Scripts.withVars(p, k);
        runCommands(srv, p, kv, st, now, res.triggerId(), t.commands, t.oncePerPlayer, t.cooldownSeconds);
    }

    private static void runCommands(ServerPort srv, PlayerHandle p, DamageRecord k, Stats st, long now, String id, List<String> commands, boolean once,
                                    int cooldown) {
        if (once && st.triggersRun.contains(id)) return;
        String ck = p.uuid() + "|" + id;
        Long prev = TRIGGER_TIMES.get(ck);
        if (cooldown > 0 && prev != null && now - prev < cooldown * 1000L) return;
        boolean ran = false;
        for (String c : commands) {
            String cmd = TestPreview.fill(c, p.name(), Safe.get("position", p::position, null), k);
            if (srv.runCommand(cmd)) ran = true;
        }
        if (ran) {
            TRIGGER_TIMES.put(ck, now);
            if (once) {
                st.triggersRun.add(id);
                st.markDirty();
            }
        }
    }

    /** The player respawned after a death (not after leaving the End) */
    public static void onRespawn(PlayerHandle p) {
        Safe.run("respawn event", () -> {
            PlayerHistory h = tracker().peek(p.uuid());
            if (h == null || !h.summaryPending || h.lastDeath() == null) return;
            h.summaryPending = false;
            final Snapshot dead = h.lastDeath();
            Safe.run("script respawn event", () -> Scripts.respawn(p, dead));
            if (tracker().isModded(p.uuid())) return; // that client shows its own (translated) summary
            if (!commonOn(p, Flag.RESPAWN_CHAT_SUMMARY) || p.chatOff()) return;
            RecapFormatter f = new RecapFormatter(Msg.ENGLISH, options(p, false));
            for (Txt line : f.respawnSummary(ruled(h.lastDeath(), RuleEval.of(p), p.name()))) p.chat(line);
        });
    }

    /**
     * End of a server tick, only for loaders whose {@link ServerPort#schedule} is not implemented: an empty-list check
     * unless a lethal / heavy hit happened this tick.
     */
    public static void onTickEnd() {
        if (settingsCheckDue) Safe.run("unlock conditions", ServerCore::checkSettings);
        if (PENDING.isEmpty()) return;
        List<Pending> list = new ArrayList<>(PENDING);
        PENDING.clear();
        Safe.run("hit outcome", () -> resolve(list));
    }

    private static void resolve(List<Pending> list) {
        ServerPort srv = port;
        if (srv == null) return;
        long now = System.currentTimeMillis();
        for (Pending q : list) {
            PlayerHandle p = srv.player(q.id);
            if (p == null || !p.isAlive() || p.health() <= 0f) continue;
            PlayerHistory h = tracker().get(q.id);
            if (h.lastDeath() != null && h.lastDeath().time >= q.record.time) continue;
            int kind;
            if (q.lethal && p.totems() < q.totems) kind = Snapshot.TOTEM;
            else if (q.lethal && (q.cancelled || !estimatedLethal(srv))) kind = Snapshot.PREVENTED;
            else if ((q.heavy || q.lethal) && commonOn(p, Flag.HEAVY_HIT_SNAPSHOT)) kind = Snapshot.HEAVY;
            else continue;
            prevented(p, h, q.record, kind, now);
        }
    }

    /**
     * Forge / NeoForge 1.13+ read a hit from the damage event: a later reduction by another mod (First Aid body parts,
     * damage caps) makes "lethal" a guess there, so only a cancelled death event or a used totem counts as prevented.
     * Fabric (ALLOW_DEATH) and the deferred health read of Forge 1.7.10 - 1.12.2 see real lethal hits.
     */
    static boolean estimatedLethal(ServerPort srv) {
        String n = Safe.get("platform name", srv::platformName, "");
        if (!n.startsWith("Forge ") && !n.startsWith("NeoForge ")) return false;
        String v = n.substring(n.indexOf(' ') + 1);
        for (String old : new String[] {"1.7", "1.8", "1.9", "1.10", "1.11", "1.12"}) if (v.equals(old) || v.startsWith(old + ".")) return false;
        return true;
    }

    /** Marks the trigger record and saves / announces a totem, heavy hit or prevented death snapshot */
    private static void prevented(PlayerHandle p, PlayerHistory h, DamageRecord rec, int kind, long now) {
        WhmConfig.Common c = WhmConfig.common;
        int mark = kind == Snapshot.HEAVY ? DamageRecord.HEAVY : DamageRecord.TOTEM;
        DamageRecord marked = rec.withFlags(mark);
        if (!h.replace(rec, marked)) marked = h.lastDamage() == null ? marked : h.lastDamage();
        List<DamageRecord> recs = h.recent(now, c.recapSeconds * 1000L, 30);
        int key = recs.indexOf(marked);
        if (key < 0) key = recs.size() - 1;
        Snapshot s = new Snapshot(kind, now, recs, key, "");
        h.addSnapshot(s, c.maxSnapshots);
        Safe.run("script alert event", () -> Scripts.alert(p, s));
        if (tracker().isModded(p.uuid())) {
            send(p, p, Packets.Recap.ALERT, "", 1, h.snapshots().size(), s);
        } else {
            Flag f = kind == Snapshot.HEAVY ? Flag.HEAVY_HIT_SNAPSHOT : Flag.TOTEM_CHAT_ALERT;
            if (commonOn(p, f)) {
                RecapFormatter rf = new RecapFormatter(Msg.ENGLISH, options(p, false));
                Snapshot rs = ruled(s, RuleEval.of(p), p.name());
                if (!rf.alertHidden(rs)) p.chat(rf.alert(rs, 1));
            }
        }
    }

    /** The player left: its buffer is dropped, its statistics saved */
    public static void onLogout(UUID id) {
        Safe.run("logout event", () -> {
            tracker().remove(id);
            Stats.unload(id);
            io.github.junjun1z.whathitme.core.pack.PackStore.onLogout(id);
            PLAYER_SETTINGS.remove(id);
            PLAYER_SETTINGS_JSON.remove(id);
            PLAYER_MET.remove(id);
            for (int i = PENDING.size() - 1; i >= 0; i--) if (PENDING.get(i).id.equals(id)) PENDING.remove(i);
        });
    }

    /** The world was saved: statistics of online players are written */
    public static void onWorldSave() {
        Safe.run("world save event", Stats::saveAll);
    }

    public static void serverStarted(ServerPort p) {
        port = p;
        Safe.run("unlock conditions", () -> startSettingsChecks(p));
        // single player: pack files edited since the game started apply to the world being opened
        Safe.run("config reload", WhmConfig::reloadCommon);
        Safe.run("script registration", ScriptRegistry::rebuild);
        Safe.run("rule warnings", () -> {
            for (String w : ruleWarnings(p)) Platform.log.warn("What Hit Me? " + w, null);
            String dm = deathMessageWarning(p);
            if (dm != null) Platform.log.warn("What Hit Me? " + dm, null);
            io.github.junjun1z.whathitme.core.config.PackLegacy.warnLog(WhmConfig.pack.legacy);
        });
    }

    /** Seconds after a join before operators get the 1.3 pack notice (the client said hello by then) */
    static final int LEGACY_NOTICE_SECONDS = 3;

    /** Operators get a chat warning a moment after joining while pack files have 1.3 entries */
    private static void legacyNoticeLater(PlayerHandle p) {
        ServerPort srv = port;
        if (srv == null || WhmConfig.pack.legacy.isEmpty() || !p.isAdmin()) return;
        final UUID id = p.uuid();
        timer().schedule(new java.util.TimerTask() {
            @Override
            public void run() {
                if (port != srv) return;
                Safe.get("schedule", () -> srv.schedule(() -> Safe.run("1.3 pack notice", () -> legacyNotice(srv, id))), false);
            }
        }, LEGACY_NOTICE_SECONDS * 1000L);
    }

    private static void legacyNotice(ServerPort srv, UUID id) {
        List<io.github.junjun1z.whathitme.core.config.PackLegacy.Finding> list = WhmConfig.pack.legacy;
        PlayerHandle p = port == srv ? srv.player(id) : null;
        if (p == null || list.isEmpty() || !p.isAdmin()) return;
        if (tracker().isModded(id)) {
            // translated on the client; the editor shows the files
            p.send(new Packets.Message(true, "whathitme.legacy.modded", String.valueOf(list.size())));
            for (io.github.junjun1z.whathitme.core.config.PackLegacy.Finding f : list) p.chat(Msg.str(Fmt.GOLD, " " + f));
            return;
        }
        Msg m = Msg.of(false);
        p.chat(m.tr(Fmt.RED, "whathitme.legacy.chat", list.size()));
        for (io.github.junjun1z.whathitme.core.config.PackLegacy.Finding f : list) p.chat(Msg.str(Fmt.GOLD, " " + f));
        p.chat(m.tr(Fmt.GRAY, "whathitme.legacy.hint"));
    }

    private static synchronized java.util.Timer timer() {
        if (helloTimer == null) helloTimer = new java.util.Timer("What Hit Me? hello check", true);
        return helloTimer;
    }

    /** Problems of the rules / death trigger conditions and of requireClientMod on this server */
    public static List<String> ruleWarnings(ServerPort srv) {
        List<String> out = Conditions.warnings(WhmConfig.pack, srv);
        out.addAll(ScriptRegistry.failures());
        out.addAll(listWarnings());
        if (WhmConfig.common.requireClientMod && srv != null && !srv.canRequireClientMod()) {
            String n = srv.platformName();
            out.add("requireClientMod is not supported " + (n.isEmpty() ? "on this version" : "on " + n) + " (players without What Hit Me? can still join)");
        }
        return out;
    }

    /** Do the pack rules change death messages (a death message or a hidden one)? */
    private static boolean changesDeathMessages() {
        for (Rule r : WhmConfig.pack.rules) {
            for (Rule.Branch b : new Rule.Branch[] {r.then, r.otherwise}) {
                if (b.deathMessage != null || (b.hide & RuleMark.H_DEATH_MESSAGE) != 0) return true;
            }
        }
        return false;
    }

    /** The loader name for the death message warning ("Forge 1.20.1"), or a neutral text */
    private static String platform(ServerPort srv) {
        String n = srv == null ? "" : srv.platformName();
        return n.isEmpty() ? "this server" : n;
    }

    /**
     * Forge / NeoForge cannot replace the death message for players without the mod: the warning text (English), null when
     * not needed (Fabric, nothing changes death messages, or requireClientMod keeps those players out)
     */
    public static String deathMessageWarning(ServerPort srv) {
        if (srv == null || srv.replacesDeathMessages() || !changesDeathMessages()) return null;
        if (WhmConfig.common.requireClientMod && srv.canRequireClientMod()) return null;
        return Msg.ENGLISH.text("whathitme.reload.dmwarning", platform(srv));
    }

    // ---- requireClientMod (loaders without a usable handshake check: Fabric, Forge 1.7.10 - 1.17.1)

    /** Seconds a client has to say hello before requireClientMod disconnects it */
    static final int HELLO_WAIT_SECONDS = 5;
    private static java.util.Timer helloTimer;

    /**
     * A player joined (loaders that check requireClientMod here: Fabric, Forge 1.7.10 - 1.17.1). When requireClientMod is on,
     * a client that did not say hello within a few seconds is disconnected. One timer task per join, nothing per tick.
     */
    public static void onLogin(PlayerHandle p) {
        Safe.run("1.3 pack notice", () -> legacyNoticeLater(p));
        Safe.run("login", () -> {
            ServerPort srv = port;
            if (srv == null || !WhmConfig.common.requireClientMod || !srv.canRequireClientMod()) return;
            final UUID id = p.uuid();
            synchronized (ServerCore.class) {
                if (helloTimer == null) helloTimer = new java.util.Timer("What Hit Me? hello check", true);
                helloTimer.schedule(new java.util.TimerTask() {
                    @Override
                    public void run() {
                        if (port != srv) return;
                        Safe.get("schedule", () -> srv.schedule(() -> Safe.run("hello check", () -> helloCheck(srv, id))), false);
                    }
                }, HELLO_WAIT_SECONDS * 1000L);
            }
        });
    }

    /** Players whose client sent the hello of an older What Hit Me? (1.3 and before) */
    private static final java.util.Set<UUID> OLD_CLIENTS = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private static void helloCheck(ServerPort srv, UUID id) {
        boolean old = OLD_CLIENTS.remove(id);
        if (port != srv || !WhmConfig.common.requireClientMod || tracker().isModded(id)) return;
        PlayerHandle p = srv.player(id);
        if (p == null) return;
        Platform.log.info("[What Hit Me?] " + p.name() + (old ? " has an older What Hit Me?" : " has no What Hit Me?") + " (requireClientMod): disconnected");
        p.disconnect(old ? Msg.ENGLISH.tr(Fmt.RED, "whathitme.kick.old") : requiredText());
    }

    /** The disconnect reason of requireClientMod (English: the client has no translations) */
    public static Txt requiredText() {
        return Msg.ENGLISH.tr(Fmt.RED, "whathitme.kick.required");
    }

    /** Server stopped (also the integrated server of single player) */
    public static void serverStopped() {
        OLD_CLIENTS.clear();
        Safe.run("server stop", Stats::unloadAll);
        PLAYER_SETTINGS.clear();
        PLAYER_SETTINGS_JSON.clear();
        PLAYER_MET.clear();
        tracker().clear();
        PENDING.clear();
        TRIGGER_TIMES.clear();
        io.github.junjun1z.whathitme.core.pack.PackStore.reset();
        port = null;
    }

    // ================================================================== network

    /** Removes what the server switched off before a snapshot leaves the server */
    static Snapshot prepare(Snapshot s) {
        return prepare(s, null);
    }

    /** Like {@link #prepare(Snapshot)}, with the rules of the player the snapshot belongs to (null = none) */
    static Snapshot prepare(Snapshot s, RuleEval e) {
        if (s == null) return null;
        if (e != null) s = ruled(s, e, e.player() == null ? "" : e.player().name());
        // the owner's display switches (unlock conditions decided)
        int mask = maskFor(e == null ? null : e.player());
        boolean weapon = (mask & Flag.ATTACKER_WEAPON.bit()) != 0;
        boolean dist = (mask & Flag.ATTACKER_DISTANCE.bit()) != 0;
        boolean owner = (mask & Flag.ENTITY_OWNER.bit()) != 0;
        boolean env = (mask & Flag.ENVIRONMENT.bit()) != 0;
        List<DamageRecord> list = new ArrayList<>(s.records.size());
        for (DamageRecord r : s.records) list.add(r.stripped(weapon, dist, owner, env));
        Gear g = s.gear;
        if (g != null && (mask & Flag.EQUIPMENT_IN_COPY.bit()) == 0) g = null;
        if (g != null && (mask & Flag.COORDS_IN_COPY.bit()) == 0) g = g.withoutPosition();
        return new Snapshot(s.kind, s.time, list, s.keyIndex, s.deathMessage, g);
    }

    /**
     * @param to receiver
     * @param owner the player the records belong to (their rules apply)
     */
    private static void send(PlayerHandle to, PlayerHandle owner, int kind, String who, int index, int count, Snapshot s) {
        deliver(to, new Packets.Recap(kind, who, index, count, prepare(s, RuleEval.of(owner)), tracker().protocol(to.uuid())));
    }

    /**
     * Sends a packet within the payload limits of the receiver: protocol 3 gets a large one in parts, older clients a
     * shortened copy and an English note (they lack the newer translation keys)
     */
    static void deliver(PlayerHandle to, Packets.Packet p) {
        int proto = tracker().protocol(to.uuid());
        Packets.Packet f = Packets.fitFor(p, proto);
        if (f != null) for (Packets.Packet x : Packets.wire(f, proto)) to.send(x);
        int left = Packets.items(p) - (f == null ? 0 : Packets.items(f));
        if (f == null || left > 0) {
            String what = p instanceof Packets.Recap ? "older records" : "entries";
            String why = proto >= 3 ? "more than " + (Packets.InfoPart.MAX_TOTAL >> 20) + " MiB" : "too large for What Hit Me? " + (proto >= 2 ? "1.2" : "1.1") + " on your client; 1.3 gets all";
            String text = f == null ? "What Hit Me?: reply left out (" + why + ")." : "What Hit Me?: " + left + " " + what + " left out (" + why + ").";
            Platform.log.warn("What Hit Me? " + to.name() + ": " + text, null);
            to.send(new Packets.Message(true, text));
        }
    }

    /**
     * Search entries the player may see: entries whose rule hides the damage id (or the attacker of a mob) are left out;
     * damage entries carry the rule name ({@link Entry#RULE_NAME}) and the rule ignore ({@link Entry#RULE_IGNORED})
     */
    static List<Entry> visibleEntries(List<Entry> all, RuleEval e) {
        if (!e.hasRules()) return all;
        List<Entry> out = new ArrayList<>(all.size());
        for (Entry x : all) {
            RuleEval.Resolved r = null;
            if (x.type == Entry.DAMAGE) r = e.resolve(MatchKey.Target.id(x.id));
            else if (x.type == Entry.MOB) r = e.resolve(new MatchKey.Target("mob:" + x.id, x.id, "", ""));
            int hide = r == null ? 0 : r.hide;
            if ((hide & RuleMark.H_DAMAGE_ID) != 0 || (x.type == Entry.MOB && (hide & RuleMark.H_ATTACKER) != 0)) continue;
            boolean noMod = (hide & RuleMark.H_MOD) != 0;
            String name = x.name;
            int flags = x.flags;
            if (x.type == Entry.DAMAGE && r != null && r.name != null) {
                name = r.name;
                flags |= Entry.RULE_NAME;
            }
            if (x.type == Entry.DAMAGE && r != null && r.ignored()) flags |= Entry.RULE_IGNORED;
            if (noMod || flags != x.flags) {
                x = new Entry(x.type, x.id, name, x.nameKey, noMod ? "" : x.modId, noMod ? "" : x.modName, flags, x.count, x.amplifier, x.duration, x.milk, x.extra);
            }
            out.add(x);
        }
        return out;
    }

    /** May this player use the subcommand (pack access, conditional rows follow the player's progress)? */
    public static boolean canUse(String sub, PlayerHandle p, boolean admin) {
        return settingsFor(p).canUse(sub, admin);
    }

    private static void requireAccess(String sub, Msg m, CommandSource sender) {
        io.github.junjun1z.whathitme.core.config.PackSettings ps = settingsFor(sender.player());
        if (!ps.canUse(sub, sender.isAdmin())) throw CommandText.denied(m, sub, ps);
    }

    // ------------------------------------------------------------ 2.0: settings with unlock conditions (spec 8)

    /** Seconds between two checks of the unlock conditions of every online player */
    static final int SETTINGS_CHECK_SECONDS = 5;
    private static final Map<UUID, io.github.junjun1z.whathitme.core.config.PackSettings> PLAYER_SETTINGS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<UUID, String> PLAYER_SETTINGS_JSON = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<UUID, Map<String, Boolean>> PLAYER_MET = new java.util.concurrent.ConcurrentHashMap<>();
    private static java.util.TimerTask settingsTask;
    private static volatile boolean settingsCheckDue;

    /** The pack settings for one player: conditional rows decided by the player's progress (null player = global) */
    public static io.github.junjun1z.whathitme.core.config.PackSettings settingsFor(PlayerHandle p) {
        io.github.junjun1z.whathitme.core.config.PackSettings base = WhmConfig.pack.settings;
        if (p == null || !base.hasConditions()) return base;
        io.github.junjun1z.whathitme.core.config.PackSettings s = PLAYER_SETTINGS.get(p.uuid());
        if (s == null) {
            evaluateSettings(p, false);
            s = PLAYER_SETTINGS.get(p.uuid());
        }
        return s == null ? base : s;
    }

    /**
     * Evaluates the unlock conditions of one player; announce: chat the unlock message of rows that became met.
     *
     * @return true when the effective settings changed
     */
    static boolean evaluateSettings(PlayerHandle p, boolean announce) {
        io.github.junjun1z.whathitme.core.config.PackSettings base = WhmConfig.pack.settings;
        UUID id = p.uuid();
        if (!base.hasConditions()) {
            PLAYER_SETTINGS.remove(id);
            PLAYER_MET.remove(id);
            return PLAYER_SETTINGS_JSON.remove(id) != null;
        }
        final RuleEval e = RuleEval.of(p);
        java.util.function.Predicate<io.github.junjun1z.whathitme.core.rules.Conds> met = c -> c.met(e);
        Map<String, Boolean> now = base.metStates(met);
        io.github.junjun1z.whathitme.core.config.PackSettings resolved = base.resolve(met);
        Map<String, Boolean> before = PLAYER_MET.put(id, now);
        if (announce && before != null) {
            for (Map.Entry<String, Boolean> r : now.entrySet()) {
                if (!r.getValue() || Boolean.TRUE.equals(before.get(r.getKey()))) continue;
                io.github.junjun1z.whathitme.core.config.PackSettings.Cond c = base.condition(r.getKey());
                if (c != null && c.message != null) p.chat(Txt.lit(c.message.replace('&', '\u00a7')));
            }
        }
        PLAYER_SETTINGS.put(id, resolved);
        String json = io.github.junjun1z.whathitme.core.data.Json.write(resolved.toJson()) + "|" + maskFor(p, resolved);
        String old = PLAYER_SETTINGS_JSON.put(id, json);
        return old != null && !old.equals(json);
    }

    /** Re-checks every online player; sends a new info to players with the mod whose settings changed */
    static void checkSettings() {
        settingsCheckDue = false;
        ServerPort srv = port;
        if (srv == null || !WhmConfig.pack.settings.hasConditions()) return;
        for (String name : Safe.get("players", srv::onlinePlayerNames, new ArrayList<String>())) {
            PlayerHandle p = srv.playerByName(name);
            if (p == null) continue;
            Safe.run("unlock conditions", () -> {
                if (evaluateSettings(p, true) && tracker().isModded(p.uuid())) sendInfo(p, tracker().protocol(p.uuid()));
            });
        }
    }

    private static synchronized void startSettingsChecks(ServerPort srv) {
        if (settingsTask != null) settingsTask.cancel();
        settingsTask = new java.util.TimerTask() {
            @Override
            public void run() {
                if (port != srv || !WhmConfig.pack.settings.hasConditions()) return;
                boolean scheduled = Safe.get("schedule", () -> srv.schedule(() -> Safe.run("unlock conditions", ServerCore::checkSettings)), false);
                // no scheduler on this loader: the next tick end runs it
                if (!scheduled) settingsCheckDue = true;
            }
        };
        timer().schedule(settingsTask, SETTINGS_CHECK_SECONDS * 1000L, SETTINGS_CHECK_SECONDS * 1000L);
    }

    /** The display switches for one player: conditional switches follow the player's settings */
    public static int maskFor(PlayerHandle p) {
        io.github.junjun1z.whathitme.core.config.PackSettings base = WhmConfig.pack.settings;
        if (p == null || !base.hasConditions()) return WhmConfig.common.mask;
        return maskFor(p, settingsFor(p));
    }

    private static int maskFor(PlayerHandle p, io.github.junjun1z.whathitme.core.config.PackSettings ps) {
        WhmConfig.Common c = WhmConfig.common;
        int m = c.mask;
        for (String key : WhmConfig.pack.settings.conditionalSettings().keySet()) {
            Flag f = Flag.byKey(key);
            if (f == null || !c.has(f)) continue;
            boolean on = Boolean.parseBoolean(c.effective(f.setting, ps));
            m = on ? m | f.bit() : m & ~f.bit();
        }
        return m;
    }

    /** A packet from a client (call on the server thread) */
    public static void onPacket(PlayerHandle p, Packets.Packet pkt) {
        Safe.run("server packet", () -> {
            if (pkt instanceof Packets.Hello) {
                int proto = ((Packets.Hello) pkt).protocol;
                if (proto < Packets.PROTOCOL) {
                    // What Hit Me? 1.x: only the same major version plays together (spec 9), whatever requireClientMod says
                    Platform.log.info("[What Hit Me?] " + p.name() + " has What Hit Me? 1.x (protocol " + proto + "): disconnected (needs 2.0)");
                    OLD_CLIENTS.add(p.uuid());
                    p.disconnect(Msg.ENGLISH.tr(Fmt.RED, "whathitme.kick.old"));
                    return;
                }
                tracker().setModded(p.uuid(), proto);
                sendInfo(p, proto);

            } else if (pkt instanceof Packets.Request) {
                handle(p, (Packets.Request) pkt);
            }
        });
    }

    public static Packets.ServerInfo info() {
        return info(1);
    }

    /**
     * Server info for a 2.0 client: display limits, pack templates, script variables and the pack settings / locks. Names,
     * tips, death messages and ignores are not sent: the server applies the rules to every record it sends.
     */
    public static Packets.ServerInfo info(int protocol) {
        return info(null, protocol);
    }

    /** Server info for one player: display switches and settings / locks with the player's unlock conditions decided */
    public static Packets.ServerInfo info(PlayerHandle p, int protocol) {
        WhmConfig.Common c = WhmConfig.common;
        PackConfig pack = WhmConfig.pack;
        Packets.ServerInfo i = new Packets.ServerInfo();
        i.mask = maskFor(p);
        i.summarySeconds = c.summarySeconds;
        i.protocol = Packets.PROTOCOL;
        for (Map.Entry<String, io.github.junjun1z.whathitme.core.text.Template> e : pack.templates.entrySet()) {
            i.templates.add(e.getKey() + "\n" + String.join("\n", e.getValue().lines));
        }
        for (ScriptRegistry.Fn<?> f : ScriptRegistry.variables()) i.scriptVars.add(f.name + "\n" + f.description);
        i.settings = io.github.junjun1z.whathitme.core.data.Json.write(settingsFor(p).toJson());
        return i;
    }

    /** After a reload / config change: tell every client with the mod */
    public static void broadcastInfo() {
        ServerPort srv = port;
        if (srv == null) return;
        // the pack changed: decide the unlock conditions again (no unlock messages for that)
        PLAYER_SETTINGS.clear();
        PLAYER_SETTINGS_JSON.clear();
        for (UUID id : tracker().modded()) {
            PlayerHandle p = srv.player(id);
            if (p != null) Safe.run("server info", () -> sendInfo(p, tracker().protocol(id)));
        }
    }

    /** The info in parts (2.0 clients only) */
    static void sendInfo(PlayerHandle p, int protocol) {
        if (protocol < Packets.PROTOCOL) return;
        Packets.ServerInfo i = info(p, protocol);
        byte[] all = i.full();
        // too large: the client keeps its previous lists (listWarnings reports it)
        if (all.length > Packets.InfoPart.MAX_TOTAL) return;
        for (Packets.Packet part : Packets.InfoPart.cut(all, false)) p.send(part);
    }

    /** An info too large to send (English, for /whm reload and the log) */
    public static List<String> listWarnings() {
        List<String> out = new ArrayList<>();
        int bytes = info(Packets.PROTOCOL).full().length;
        if (bytes > Packets.InfoPart.MAX_TOTAL) out.add("the templates and settings take " + (bytes / 1024 / 1024) + " MiB, more than clients accept ("
            + (Packets.InfoPart.MAX_TOTAL / 1024 / 1024) + " MiB): modded clients keep the previous ones");
        return out;
    }

    private static void handle(PlayerHandle p, Packets.Request r) {
        ServerPort srv = port;
        if (srv == null) return;
        PlayerHistory h = tracker().get(p.uuid());
        long now = System.currentTimeMillis();
        String cmd = r.kind == Packets.Request.HISTORY ? "history" : r.kind == Packets.Request.LAST ? "last" : r.kind == Packets.Request.SNAPSHOT ? "snapshot"
            : r.kind == Packets.Request.EFFECTS ? "effects" : r.kind == Packets.Request.SEARCH ? "search" : null;
        if (cmd != null && !canUse(cmd, p, Safe.get("admin", p::isAdmin, false))) {
            boolean none = settingsFor(p).commandLocked(cmd);
            p.send(new Packets.Message(true, none ? "whathitme.command.locked" : "whathitme.error.noperm", cmd));
            return;
        }
        switch (r.kind) {
            case Packets.Request.HISTORY:
                send(p, p, Packets.Recap.HISTORY, "", 0, h.snapshots().size(), new Snapshot(Snapshot.HISTORY, now, h.records(), -1, ""));
                break;
            case Packets.Request.LAST:
                send(p, p, Packets.Recap.LAST, "", 0, 0, h.lastDeath());
                break;
            case Packets.Request.SNAPSHOT: {
                int n = Completion.parseInt(r.arg, 1);
                List<Snapshot> list = h.snapshots();
                Snapshot s = n >= 1 && n <= list.size() ? list.get(n - 1) : null;
                send(p, p, Packets.Recap.SNAPSHOT, "", n, list.size(), s);
                break;
            }
            case Packets.Request.INSPECT: {
                if (!p.isAdmin()) {
                    p.send(new Packets.Message(true, "whathitme.error.noperm"));
                    break;
                }
                PlayerHandle t = srv.playerByName(r.arg);
                if (t == null) {
                    p.send(new Packets.Message(true, "whathitme.inspect.notfound", r.arg));
                    break;
                }
                PlayerHistory th = tracker().get(t.uuid());
                send(p, t, Packets.Recap.INSPECT_DEATH, t.name(), 0, 0, th.lastDeath());
                send(p, t, Packets.Recap.INSPECT_HISTORY, t.name(), 0, 0, new Snapshot(Snapshot.HISTORY, now, th.records(), -1, ""));
                break;
            }
            case Packets.Request.EFFECTS: {
                List<Entry> e = p.effects();
                deliver(p, new Packets.Entries(Packets.Entries.EFFECTS, "", e.size(), e));
                break;
            }
            case Packets.Request.SEARCH: {
                List<Entry> all = visibleEntries(SearchEngine.search(r.arg, tracker().catalog, srv.registries()), RuleEval.of(p));
                List<Entry> part = all.size() > 40 ? new ArrayList<>(all.subList(0, 40)) : all;
                deliver(p, new Packets.Entries(Packets.Entries.SEARCH, r.arg, all.size(), part));
                break;
            }

            case Packets.Request.COMMAND: {
                final PlayerHandle who = p;
                execute(new CommandSource() {
                    @Override
                    public PlayerHandle player() {
                        return who;
                    }

                    @Override
                    public boolean isAdmin() {
                        return who.isAdmin();
                    }

                    @Override
                    public void send(Txt line) {
                        who.chat(line);
                    }
                }, Completion.args(r.arg));
                break;
            }
            case Packets.Request.PACK:
                io.github.junjun1z.whathitme.core.pack.PackStore.onRequest(p, r.arg);
                break;
            case Packets.Request.IGNORE: {
                List<String> keys = new ArrayList<>();
                for (String k : r.arg.split("\n")) if (!k.trim().isEmpty() && keys.size() < Packets.Request.MAX_IGNORE_KEYS) keys.add(k.trim());
                h.clientIgnore = java.util.Collections.unmodifiableList(keys);
                break;
            }
            case Packets.Request.RELOAD:
                if (!p.isAdmin()) break; // the client already reloaded its own files
                reload(srv);
                final PlayerHandle to = p;
                final boolean old = tracker().protocol(p.uuid()) < 3;
                // clients before 1.3 do not know the newer keys: they get the English text instead
                java.util.function.BiConsumer<Boolean, String[]> say = (err, ka) -> {
                    String[] args = java.util.Arrays.copyOfRange(ka, 1, ka.length);
                    if (old && !ka[0].equals("whathitme.reload.server") && !ka[0].equals("whathitme.reload.pack")) deliver(to, new Packets.Message(err, Msg.ENGLISH.text(ka[0], (Object[]) args)));
                    else deliver(to, new Packets.Message(err, ka[0], args));
                };
                say.accept(false, new String[] {"whathitme.reload.server"});
                say.accept(false, new String[] {"whathitme.reload.pack", String.valueOf(WhmConfig.pack.files.size()), String.valueOf(WhmConfig.pack.errors.size())});
                for (String e : WhmConfig.pack.errors) say.accept(true, new String[] {"whathitme.reload.warning", e});
                for (String w : WhmConfig.pack.warnings) say.accept(true, new String[] {"whathitme.reload.warning", w});
                for (String w : ruleWarnings(srv)) say.accept(true, new String[] {"whathitme.reload.warning", w});
                for (io.github.junjun1z.whathitme.core.config.PackLegacy.Finding lf : WhmConfig.pack.legacy) say.accept(true, new String[] {"whathitme.reload.legacy", lf.toString()});
                if (deathMessageWarning(srv) != null) say.accept(true, new String[] {"whathitme.reload.dmwarning", platform(srv)});
                for (String l : ScriptRegistry.summary()) say.accept(false, new String[] {"whathitme.reload.scripts", l});

                break;
            default:
                break;
        }
    }

    /** /whm reload on the server: config files + pack folder, forced catalog rescan */
    private static void reload(ServerPort srv) {
        WhmConfig.reloadCommon();
        Safe.run("script registration", ScriptRegistry::rebuild);
        CatalogCache.rescan(srv.registries());
        broadcastInfo();
        Safe.run("pack editors", io.github.junjun1z.whathitme.core.pack.PackStore::refreshEditors);
        for (String w : ruleWarnings(srv)) Platform.log.warn("What Hit Me? " + w, null);
        String dm = deathMessageWarning(srv);
        if (dm != null) Platform.log.warn("What Hit Me? " + dm, null);
        io.github.junjun1z.whathitme.core.config.PackLegacy.warnLog(WhmConfig.pack.legacy);
    }

    /**
     * Display options for chat the server itself sends (players without the mod, console): the pack rules of that player
     * for ids and unmarked records, the personal ignore list unless the pack locks it
     */
    public static DisplayOptions options(PlayerHandle p, boolean clientActions) {
        WhmConfig.Common c = WhmConfig.common;
        PackConfig pack = WhmConfig.pack;
        DisplayOptions o = new DisplayOptions(maskFor(p), clientActions, c.summarySeconds).rules(RuleEval.of(p)).templates(pack.templates).packTemplates(pack.templates);
        if (p != null) {
            if (!pack.settings.personalLocked("ignore")) {
                // a client with the mod keeps its own list ([Mute] / personal mode) and sends it; the list stored on the
                // server is the one of players without the mod
                if (tracker().isModded(p.uuid())) {
                    PlayerHistory h = Safe.get("client ignore", () -> tracker().peek(p.uuid()), null);
                    if (h != null) o.ignore(h.clientIgnore);
                } else {
                    o.ignore(Safe.get("personal ignore", p::personalIgnored, Collections.<String>emptyList()));
                }
            }
            o.player(Safe.get("player name", p::name, ""));
        }
        return o;
    }

    // ================================================================== /whm on the server

    private static boolean modded(CommandSource s) {
        return s.player() != null && tracker().isModded(s.player().uuid());
    }

    private static int historyLines() {
        return WhmConfig.client != null ? WhmConfig.client.chatHistoryLines : 15;
    }

    /**
     * /whm on the server. Players with the mod use the client command instead (it asks the server for data); this one
     * serves players without the mod (English text), the console, command blocks and "/whm server ..." from modded
     * clients.
     */
    public static void execute(CommandSource sender, String[] args) {
        // translated only for clients that know this version's keys (a 1.2 client would show raw 1.3 keys)
        Msg m = Msg.of(modded(sender) && tracker().protocol(sender.player().uuid()) >= Packets.PROTOCOL);
        try {
            run(sender, m, args);
        } catch (CommandText.Failure f) {
            sender.fail(f.text);
        } catch (Throwable t) {
            Safe.warn("server command", t);
            sender.fail(m.tr(Fmt.RED, "whathitme.error.internal"));
        }
    }

    private static void requireAdmin(CommandSource sender, Msg m) {
        if (!sender.isAdmin()) throw CommandText.err(m, "whathitme.error.noperm");
    }

    private static void run(CommandSource sender, Msg m, String[] args) {
        ServerPort srv = port;
        PlayerHandle player = sender.player();
        RecapFormatter f = new RecapFormatter(m, options(player, m.localized));
        String sub = args.length == 0 ? "history" : args[0].toLowerCase(Locale.ROOT);
        long now = System.currentTimeMillis();
        WhmConfig.Common c = WhmConfig.common;
        // chat buttons of a client with the mod arrive here where the loader does not run client commands from clicks
        // (Forge 1.19+ sends clicked commands to the server): the client runs them itself (its own list, its clipboard)
        if (CommandText.INTERNAL.contains(sub) && args.length > 0 && modded(sender) && tracker().protocol(player.uuid()) >= Packets.PROTOCOL) {
            deliver(player, new Packets.Message(false, Packets.Message.CLIENT_RUN, args));
            return;
        }
        requireAccess(sub, m, sender);
        switch (sub) {
            case "history": {
                if (player == null) throw CommandText.err(m, "whathitme.error.player");
                PlayerHistory h = tracker().get(player.uuid());
                sender.send(f.history(RuleEval.of(player).apply(h.records()), now, historyLines(), h.snapshots().size(), false, null));
                break;
            }
            case "last": {
                if (player == null) throw CommandText.err(m, "whathitme.error.player");
                Snapshot s = tracker().get(player.uuid()).lastDeath();
                if (s == null) sender.send(m.tr(Fmt.GRAY, "whathitme.last.none"));
                else sender.send(f.fullRecap(ruled(s, RuleEval.of(player), player.name()), now, null));
                break;
            }
            case "snapshot": {
                if (player == null) throw CommandText.err(m, "whathitme.error.player");
                List<Snapshot> list = tracker().get(player.uuid()).snapshots();
                int n = args.length > 1 ? Completion.parseInt(args[1], 1) : 1;
                if (n < 1 || n > list.size()) sender.send(m.tr(Fmt.GRAY, "whathitme.snapshot.none"));
                else {
                    sender.send(f.fullRecap(ruled(list.get(n - 1), RuleEval.of(player), player.name()), now, null));
                    sender.send(m.tr(Fmt.GRAY, "whathitme.snapshot.position", n, list.size()));
                }
                break;
            }
            case "effects": {
                if (player == null) throw CommandText.err(m, "whathitme.error.player");
                sender.send(f.effects(player.effects(), false));
                break;
            }
            case "stats": {
                if (player == null) throw CommandText.err(m, "whathitme.error.player");
                sender.send(CommandText.stats(m, f, Stats.of(player.uuid()), player.name()));
                break;
            }
            case "togglechat": {
                if (player == null) throw CommandText.err(m, "whathitme.error.player");
                boolean on = player.toggleChat();
                sender.send(m.tr(Fmt.YELLOW, on ? "whathitme.togglechat.on" : "whathitme.togglechat.off"));
                break;
            }
            case "mute": {
                // [Mute] chat button of a player without the mod: personal ignore list (pack-wide ignores are rules)
                if (player == null) throw CommandText.err(m, "whathitme.error.player");
                if (WhmConfig.pack.settings.personalLocked("ignore")) throw CommandText.err(m, "whathitme.personal.locked");
                if (args.length < 2) break;
                String key = Completion.join(args, 1).trim();
                if (io.github.junjun1z.whathitme.core.data.MatchKey.invalid(key) != null
                    && !Safe.get("personal ignore", player::personalIgnored, Collections.<String>emptyList()).contains(key)) {
                    throw CommandText.err(m, "whathitme.pack.err.badkey", key);
                }
                boolean ign = player.togglePersonalIgnore(key);
                sender.send(m.tr(Fmt.YELLOW, ign ? "whathitme.ignore.added" : "whathitme.ignore.removed", key));
                break;
            }
            case "config": {
                // everyone may look at the server settings; changing them needs operator permission
                if (args.length > 2) requireAdmin(sender, m);
                CommandText.config(sender, m, c, args);
                if (args.length > 2) broadcastInfo();
                break;
            }
            case "search": {
                if (args.length < 2) throw CommandText.usage(m, "/whm search <query | #tag | @modid>");
                if (srv == null) break;
                String q = Completion.join(args, 1);
                List<Entry> all = visibleEntries(SearchEngine.search(q, tracker().catalog, srv.registries()), RuleEval.of(player));
                sender.send(f.search(q, all.size() > 30 ? all.subList(0, 30) : all, all.size()));
                break;
            }
            case "inspect": {
                requireAdmin(sender, m);
                if (args.length < 2) throw CommandText.usage(m, "/whm inspect <player>");
                PlayerHandle t = srv == null ? null : srv.playerByName(args[1]);
                if (t == null) throw CommandText.err(m, "whathitme.inspect.notfound", args[1]);
                PlayerHistory th = tracker().get(t.uuid());
                // another player's records: no [Copy ID] / [Mute] buttons; that player's rules apply
                RecapFormatter fi = new RecapFormatter(m, f.o.without(Flag.ACTION_BUTTONS));
                RuleEval te = RuleEval.of(t);
                if (th.lastDeath() == null) sender.send(m.tr(Fmt.GRAY, "whathitme.inspect.nodeath", t.name()));
                else sender.send(fi.fullRecap(ruled(th.lastDeath(), te, t.name()), now, t.name()));
                sender.send(fi.history(te.apply(th.records()), now, historyLines(), 0, false, t.name()));
                break;
            }
            case "test": {
                requireAdmin(sender, m);
                TestPreview.Args ta = TestPreview.Args.parse(args);
                if (ta.args.length < 2) throw CommandText.usage(m, TestPreview.USAGE);
                PlayerHandle as = player;
                if (ta.as != null) {
                    as = srv == null ? null : srv.playerByName(ta.as);
                    if (as == null) throw CommandText.err(m, "whathitme.inspect.notfound", ta.as);
                }
                String name = as == null ? "Player" : as.name();
                double[] pos = as == null ? null : Safe.get("position", as::position, null);
                String dim = as == null ? "" : Safe.get("dimension", as::dimension, "");
                float max = as == null ? 20f : as.maxHealth();
                RuleEval e = RuleEval.of(as).assume(ta.assume);
                sender.send(TestPreview.lines(m, f, ta, WhmConfig.pack, name, pos, dim, max, e));
                break;
            }

            case "reload": {
                requireAdmin(sender, m);
                if (srv != null) reload(srv);
                else WhmConfig.reloadCommon();
                sender.send(m.tr(Fmt.GREEN, "whathitme.reload.server"));
                sender.send(m.tr(Fmt.GRAY, "whathitme.reload.pack", WhmConfig.pack.files.size(), WhmConfig.pack.errors.size()));
                for (String e : WhmConfig.pack.errors) sender.send(Msg.str(Fmt.RED, e));
                for (String w : WhmConfig.pack.warnings) sender.send(m.tr(Fmt.GOLD, "whathitme.reload.warning", w));
                for (String w : ruleWarnings(srv)) sender.send(m.tr(Fmt.GOLD, "whathitme.reload.warning", w));
                for (io.github.junjun1z.whathitme.core.config.PackLegacy.Finding lf : WhmConfig.pack.legacy) sender.send(m.tr(Fmt.RED, "whathitme.reload.legacy", lf.toString()));
                if (deathMessageWarning(srv) != null) sender.send(m.tr(Fmt.GOLD, "whathitme.reload.dmwarning", platform(srv)));
                for (String l : ScriptRegistry.summary()) sender.send(m.tr(Fmt.GRAY, "whathitme.reload.scripts", l));
                break;
            }
            case "template": {
                if (player == null) throw CommandText.err(m, "whathitme.error.player");
                if (args.length < 3 || !"preview".equalsIgnoreCase(args[1])) throw CommandText.usage(m, "/whm template preview <" + String.join("|", io.github.junjun1z.whathitme.core.text.Template.OUTPUTS) + ">");
                Snapshot last = ruled(tracker().get(player.uuid()).lastDeath(), RuleEval.of(player), player.name());
                sender.send(io.github.junjun1z.whathitme.core.cmd.TemplatePreview.lines(f, args[2], last, now));
                break;
            }
            case "help":
                CommandText.help(sender, m, false, sender.isAdmin(), settingsFor(sender.player()), false);
                break;
            default:
                sender.send(m.tr(Fmt.RED, "whathitme.error.unknown", sub));
                CommandText.help(sender, m, false, sender.isAdmin(), settingsFor(sender.player()), false);
        }
    }

    /** Tab completion of the server command */
    public static List<String> complete(CommandSource sender, String[] args) {
        try {
            return completeImpl(sender, args);
        } catch (Throwable t) {
            Safe.warn("server tab completion", t);
            return Collections.emptyList();
        }
    }

    private static List<String> completeImpl(CommandSource sender, String[] args) {
        if (modded(sender)) return Collections.emptyList(); // the client command completes itself
        List<String> subs = CommandText.visible(CommandText.SERVER_SUBS, sender.isAdmin(), settingsFor(sender.player()), false);
        if (args.length <= 1) return Completion.matching(args, subs);
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (!subs.contains(sub)) return Collections.emptyList();
        ServerPort srv = port;
        if (args.length == 2) {
            switch (sub) {
                case "test": {
                    List<String> ids = new ArrayList<>(tracker().catalog.ids());
                    if (srv != null) for (Entry e : CatalogCache.view(srv.registries()).damageTypeEntries()) ids.add(e.id);
                    return Completion.matching(args, ids);
                }
                case "config":
                    return Completion.matching(args, WhmConfig.common.keys());
                case "template":
                    return Completion.matching(args, "preview");

                case "inspect":
                    return Completion.matching(args, srv == null ? Collections.<String>emptyList() : srv.onlinePlayerNames());
                case "snapshot":
                    return Completion.matching(args, "1", "2", "3", "4", "5");
                default:
                    break;
            }
        }
        if (sub.equals("test") && srv != null) {
            List<String> extra = TestPreview.completeOptions(args, srv.onlinePlayerNames());
            if (extra != null) return extra;
            return Completion.testArgs(args, CatalogCache.view(srv.registries()));
        }
        if (sub.equals("search")) return Completion.matching(args, Completion.searchSuggestions(tracker().catalog.ids()));
        if (sub.equals("config") && args.length == 3) return Completion.matching(args, WhmConfig.common.values(args[1]));
        if (sub.equals("template") && args.length == 3) return Completion.matching(args, io.github.junjun1z.whathitme.core.text.Template.OUTPUTS);

        return Collections.emptyList();
    }
}
