package io.github.junjun1z.whathitme.core.client;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

import io.github.junjun1z.whathitme.core.Platform;
import io.github.junjun1z.whathitme.core.Safe;
import io.github.junjun1z.whathitme.core.cmd.TestPreview;
import io.github.junjun1z.whathitme.core.data.CatalogCache;
import io.github.junjun1z.whathitme.core.data.Stats;
import io.github.junjun1z.whathitme.core.cmd.CommandText;
import io.github.junjun1z.whathitme.core.cmd.Completion;
import io.github.junjun1z.whathitme.core.cmd.Sink;
import io.github.junjun1z.whathitme.core.config.WhmConfig;
import io.github.junjun1z.whathitme.core.config.WhmConfig.Flag;
import io.github.junjun1z.whathitme.core.data.DamageCatalog;
import io.github.junjun1z.whathitme.core.data.DamageRecord;
import io.github.junjun1z.whathitme.core.data.Entry;
import io.github.junjun1z.whathitme.core.data.PlayerHistory;
import io.github.junjun1z.whathitme.core.data.SearchEngine;
import io.github.junjun1z.whathitme.core.data.Snapshot;
import io.github.junjun1z.whathitme.core.net.Packets;
import io.github.junjun1z.whathitme.core.text.DisplayOptions;
import io.github.junjun1z.whathitme.core.text.Fmt;
import io.github.junjun1z.whathitme.core.text.Msg;
import io.github.junjun1z.whathitme.core.text.RecapFormatter;
import io.github.junjun1z.whathitme.core.text.Txt;
import io.github.junjun1z.whathitme.core.text.Template;
import io.github.junjun1z.whathitme.core.text.DeathMessages;
import io.github.junjun1z.whathitme.core.config.Templates;

/**
 * Client side state and logic, independent of the loader: server info, death recaps, the respawn summary, the client
 * fallback history and the client /whm command. Only touched on the client thread.
 */
public final class ClientCore {

    /** Set by the loader on client start */
    public static ClientPort port;
    /**
     * Damage id of a vanilla damage type name (msgId), for client estimates: "minecraft:" + msgId before 1.19.4, the
     * DamageType registry key from 1.19.4 on (set by those versions).
     */
    public static Function<String, String> msgIdToTypeId = t -> "minecraft:" + t;

    /** The server answered our hello: accurate data comes from it */
    public static boolean serverHasMod;
    public static Packets.ServerInfo serverInfo;
    /** Protocol 3 server info parts of the newest sequence */
    private static final Packets.InfoAssembler INFO_PARTS = new Packets.InfoAssembler();
    /** Parts of other large server packets (recaps, entry lists) */
    private static final Packets.InfoAssembler PACKET_PARTS = new Packets.InfoAssembler();
    static boolean helloSent;

    /** Latest death recap (server or client estimate) */
    public static Snapshot currentDeath;
    /** Death waiting for the respawn chat summary */
    static Snapshot pendingSummary;
    static boolean sawDead;
    static long pendingSince;

    /** Client fallback history (server without the mod) */
    public static final PlayerHistory FALLBACK = new PlayerHistory(50);
    public static final DamageCatalog CATALOG = new DamageCatalog();

    private static final Sink CHAT = new Sink() {
        @Override
        public void send(Txt line) {
            print(line);
        }
    };

    private ClientCore() {}

    static String typeIdOfMsgId(String type) {
        try {
            String id = msgIdToTypeId.apply(type);
            return id == null ? "minecraft:" + type : id;
        } catch (Throwable t) {
            return "minecraft:" + type;
        }
    }

    /** Disconnected: forget everything about that server */
    public static void reset() {
        serverHasMod = false;
        serverInfo = null;
        INFO_PARTS.reset();
        PACKET_PARTS.reset();
        helloSent = false;
        sentIgnore = null;
        currentDeath = null;
        pendingSummary = null;
        serverTemplates = new java.util.LinkedHashMap<>();
        DEATH_LINES.clear();
        FALLBACK.clear();
        FallbackCore.INSTANCE.reset();
        if (WhmConfig.remoteSettings != null) {
            WhmConfig.remoteSettings = null;
            Safe.run("pack settings", WhmConfig::settingsChanged);
        }
        oldServerLogged = false;
        leaveTicks = -1;
        ignoreWarned = false;
        invalidateOptions();
    }

    /** The server has an older What Hit Me? (logged once per connection) */
    private static boolean oldServerLogged;
    /** Client ticks until leaving a 1.x server (-1 = not leaving); done from the tick, not inside packet handling (Forge 1.12.2 froze) */
    private static int leaveTicks = -1;

    /** Stats of the own player when the server does not have the mod */
    public static final java.util.UUID LOCAL_ID = new java.util.UUID(0L, 0L);

    /**
     * Keys locked by the modpack (setting key, "templates.&lt;output&gt;", "command.&lt;name&gt;", "personal.&lt;name&gt;"): the
     * server's pack when it has the mod, otherwise the local pack folder
     */
    public static boolean locked(String key) {
        return WhmConfig.isLocked(key);
    }

    /** May this player use the subcommand (pack access: everyone / operators / nobody)? */
    public static boolean canUse(String sub) {
        return WhmConfig.settings().canUse(sub, op());
    }

    /** Single player (the integrated server): no "/whm server" */
    static boolean singleplayer() {
        return Safe.get("single player", () -> port != null && port.isSingleplayer(), false);
    }

    /** A personal feature the pack locked: renames, hints, ignore, templates */
    public static boolean personalLocked(String what) {
        return WhmConfig.settings().personalLocked(what);
    }

    /** Built options and what they were built from (rebuilt only when one of these changes) */
    private static DisplayOptions cachedOptions;
    private static RecapFormatter cachedFormatter;
    private static Object[] cachedKey;
    /** Times the options were built (self-test) */
    public static int optionsBuilds;

    /** Forgets the cached options (the next call builds them again) */
    public static void invalidateOptions() {
        cachedKey = null;
        cachedOptions = null;
        cachedFormatter = null;
    }

    /**
     * Everything options() reads. The config lists and maps are replaced on every load / change (never changed in place),
     * so comparing references notices config, pack, settings, server info and template changes.
     */
    private static Object[] optionsKey() {
        WhmConfig.Common c = WhmConfig.common;
        WhmConfig.Client cl = WhmConfig.client;
        return new Object[] {serverHasMod, serverInfo, serverTemplates, WhmConfig.pack, WhmConfig.settings(), c, c == null ? 0 : c.mask,
            c == null ? 0 : c.summarySeconds, cl, cl == null ? 0 : cl.mask, cl == null ? null : cl.templates, cl == null ? null : cl.ignoredDamageIds,
            cl == null ? null : cl.renameMap, cl == null ? null : cl.hintMap, Safe.get("player name", () -> port == null ? "" : port.playerName(), "")};
    }

    private static boolean sameKey(Object[] a, Object[] b) {
        if (a == null || b == null || a.length != b.length) return false;
        for (int i = 0; i < a.length; i++) {
            Object x = a[i];
            Object y = b[i];
            // values (flags, numbers, name) by equality, objects by reference
            boolean same = x instanceof Boolean || x instanceof Integer || x instanceof String ? x.equals(y) : x == y;
            if (!same) return false;
        }
        return true;
    }

    /** The reader's display options; cached until the config, pack, settings or server info change */
    public static DisplayOptions options() {
        Object[] key = optionsKey();
        DisplayOptions o = cachedOptions;
        if (o != null && sameKey(key, cachedKey)) return o;
        o = buildOptions();
        cachedOptions = o;
        cachedFormatter = null;
        cachedKey = key;
        optionsBuilds++;
        return o;
    }

    private static DisplayOptions buildOptions() {
        WhmConfig.Common c = WhmConfig.common;
        WhmConfig.Client cl = WhmConfig.client;
        Packets.ServerInfo i = serverHasMod ? serverInfo : null;
        int common = i != null ? i.mask : c.mask;
        // client values already follow the pack (WhmConfig.Client.effective)
        DisplayOptions o = new DisplayOptions(common & cl.mask, true, i != null ? i.summarySeconds : c.summarySeconds);
        // without a server that has the mod the local pack rules name the records (conditions count as not met)
        if (i == null) o.rules(new io.github.junjun1z.whathitme.core.rules.RuleEval(null, WhmConfig.pack));
        Map<String, Template> packTemplates = i != null ? serverTemplates : WhmConfig.pack.templates;
        o.templates(Templates.effective(cl.templates, packTemplates, ClientCore::locked)).packTemplates(packTemplates)
            .player(Safe.get("player name", () -> port == null ? "" : port.playerName(), ""));
        if (!personalLocked("ignore")) o.ignore(cl.ignoredDamageIds);
        if (!personalLocked("renames")) o.personalRenames(cl.renameMap);
        if (!personalLocked("hints")) o.personalHints(cl.hintMap);
        return o;
    }

    /** Pack templates of the server, or empty */
    public static Map<String, Template> serverTemplates = new java.util.LinkedHashMap<>();
    /** Custom death messages waiting for their vanilla chat line: {plain vanilla text, replacement Txt, expiry ms, used in chat} */
    private static final List<Object[]> DEATH_LINES = new ArrayList<>();

    /** The pack templates in use (the server's when it has the mod) */
    public static Map<String, Template> packTemplates() {
        return serverHasMod && serverInfo != null ? serverTemplates : WhmConfig.pack.templates;
    }

    /** Script variables of the server: name -&gt; description (template editor) */
    public static Map<String, String> scriptVariables() {
        Map<String, String> out = new java.util.LinkedHashMap<>();
        Packets.ServerInfo i = serverHasMod ? serverInfo : null;
        if (i == null) return out;
        for (String e : i.scriptVars) {
            int nl = e.indexOf('\n');
            out.put(nl < 0 ? e : e.substring(0, nl), nl < 0 ? "" : e.substring(nl + 1));
        }
        return out;
    }


    /**
     * A chat line arrived (Forge / NeoForge client chat event): the custom death message that replaces it, or null to keep
     * it. Only the vanilla death message the server announced right before is replaced.
     */
    public static Txt chatReplacement(String plain) {
        return Safe.get("death message", () -> {
            if (DEATH_LINES.isEmpty() || plain == null) return null;
            long now = System.currentTimeMillis();
            String p = Fmt.strip(plain).trim();
            for (int i = 0; i < DEATH_LINES.size(); i++) {
                Object[] e = DEATH_LINES.get(i);
                if ((Long) e[2] < now) {
                    DEATH_LINES.remove(i--);
                    continue;
                }
                if (e[0].equals(p) && e[3] == null) {
                    e[3] = Boolean.TRUE;
                    return (Txt) e[1];
                }
            }
            return null;
        }, null);
    }

    /** The death screen shows a vanilla death message: its custom replacement, or null */
    public static Txt deathScreenReplacement(String plain) {
        return Safe.get("death message", () -> {
            if (plain == null) return null;
            String p = Fmt.strip(plain).trim();
            long now = System.currentTimeMillis();
            for (Object[] e : DEATH_LINES) if ((Long) e[2] >= now && e[0].equals(p)) return (Txt) e[1];
            return null;
        }, null);
    }

    static void onDeathMessage(Packets.Recap msg) {
        Snapshot s = msg.snapshot;
        if (s == null || s.key() == null || s.deathMessage.isEmpty()) return;
        // "name\nchoice": the server decided (deathMessages template or a hidden death message); older form: name only
        int nl = msg.who.indexOf('\n');
        String who = nl < 0 ? msg.who : msg.who.substring(0, nl);
        String tpl = nl < 0 ? null : msg.who.substring(nl + 1);
        if (tpl == null || tpl.isEmpty()) return;
        Txt t = DeathMessages.render(formatter(), tpl, s.key(), who, s.deathMessage);
        String plain = Fmt.strip(Msg.LOCAL.lang().jsonText(s.deathMessage)).trim();
        if (plain.isEmpty()) return;
        if (DEATH_LINES.size() > 20) DEATH_LINES.remove(0);
        DEATH_LINES.add(new Object[] {plain, t, System.currentTimeMillis() + 10000L, null});
    }

    public static boolean on(Flag f) {
        return options().on(f);
    }

    public static RecapFormatter formatter() {
        DisplayOptions o = options();
        RecapFormatter f = cachedFormatter;
        if (f == null || f.o != o) {
            f = new RecapFormatter(Msg.LOCAL, o);
            cachedFormatter = f;
        }
        return f;
    }

    public static void print(Txt c) {
        if (port != null) port.print(c);
    }

    public static void print(List<Txt> lines) {
        for (Txt c : lines) print(c);
    }

    static void register(Snapshot s) {
        if (s == null) return;
        // ids hidden by a progression rule stay out of the local catalog (completion, local search)
        for (DamageRecord r : s.records) if (RecapFormatter.idShown(r)) CATALOG.register(r);
    }

    // ------------------------------------------------------------ ticks / events from the loader

    /**
     * End of a client tick while the own player and world exist.
     *
     * @param env the own player for the client fallback (only read when the server does not have the mod)
     */
    public static void tick(FallbackEnv env) {
        Safe.run("client tick", () -> tickImpl(env));
    }

    private static void tickImpl(FallbackEnv env) {
        if (leaveTicks >= 0 && --leaveTicks < 0) {
            Safe.run("old server disconnect", () -> port.disconnect(Msg.LOCAL.tr(Fmt.RED, "whathitme.kick.oldserver")));
            return;
        }
        if (!helloSent && port.connected()) {
            helloSent = true;
            try {
                port.send(new Packets.Hello());
            } catch (Throwable ignored) {
                // a server that does not know the channel simply ignores it
            }
        }
        if (!serverHasMod && !port.isSingleplayer() && env != null) FallbackCore.INSTANCE.tick(env);
        if (pendingSummary != null) checkRespawn();
        if (serverHasMod && ++ignoreTicks >= 20) {
            ignoreTicks = 0;
            sendIgnore();
        }
    }

    /** Personal ignore keys last sent to the server (null = not yet) */
    private static String sentIgnore;
    private static int ignoreTicks;

    /** Tells the server the personal ignore list when it changed (server-side counts such as /whm stats leave it out) */
    static void sendIgnore() {
        WhmConfig.Client cl = WhmConfig.client;
        List<String> list = cl == null || personalLocked("ignore") ? Collections.<String>emptyList() : cl.ignoredDamageIds;
        String keys = String.join("\n", list);
        if (keys.equals(sentIgnore)) return;
        sentIgnore = keys;
        request(Packets.Request.IGNORE, keys);
        int kept = Packets.Request.ignoreKept(list);
        if (kept < list.size()) {
            Platform.log.warn("What Hit Me? the personal ignore list is too long for the server: it uses " + kept + " of " + list.size()
                + " keys for server-side counts (/whm stats)", null);
            // once until the list fits again (or the next connection)
            if (!ignoreWarned) print(Msg.LOCAL.tr(Fmt.GOLD, "whathitme.ignore.toolong", kept, list.size()));
            ignoreWarned = true;
        } else {
            ignoreWarned = false;
        }
    }

    /** The player was told that the ignore list is too long */
    private static boolean ignoreWarned;

    private static void checkRespawn() {
        if (port.playerDead()) {
            sawDead = true;
            return;
        }
        if (!sawDead) {
            // the recap arrived but no death followed (another mod saved the player)
            if (System.currentTimeMillis() - pendingSince > 10000) pendingSummary = null;
            return;
        }
        RecapFormatter f = formatter();
        if (f.o.on(Flag.RESPAWN_CHAT_SUMMARY)) print(f.respawnSummary(pendingSummary));
        pendingSummary = null;
    }

    /** The death screen opened (deathMessageJson: its message as JSON, "" when unknown) */
    public static void onDeathScreen(String deathMessageJson) {
        Safe.run("death screen", () -> {
            DeathPanel.INSTANCE.onOpen();
            FallbackCore.INSTANCE.onDeathScreen(deathMessageJson);
        });
    }

    // ------------------------------------------------------------ packets (call on the client thread)

    public static void onPacket(Packets.Packet p) {
        Safe.run("client packet", () -> packet(p));
    }

    private static void packet(Packets.Packet p) {
        // an older server (or one whose info did not arrive yet): its packets are not used
        if (!serverHasMod && !(p instanceof Packets.ServerInfo) && !(p instanceof Packets.InfoPart && !((Packets.InfoPart) p).whole)) return;
        if (p instanceof Packets.ServerInfo) onServerInfo((Packets.ServerInfo) p);
        else if (p instanceof Packets.InfoPart && ((Packets.InfoPart) p).whole) {
            Packets.Packet all = PACKET_PARTS.addPacket((Packets.InfoPart) p);
            if (all != null) packet(all);
        } else if (p instanceof Packets.InfoPart) {
            Packets.ServerInfo all = INFO_PARTS.add((Packets.InfoPart) p);
            if (all != null) onServerInfo(all);
        } else if (p instanceof Packets.Recap) onRecap((Packets.Recap) p);
        else if (p instanceof Packets.Entries) onEntries((Packets.Entries) p);
        else if (p instanceof Packets.Message) onMessage((Packets.Message) p);
    }

    static void onServerInfo(Packets.ServerInfo msg) {
        if (msg.protocol < Packets.PROTOCOL) {
            // What Hit Me? 1.x on the server: only the same major version plays together (spec 9)
            if (!oldServerLogged) {
                Platform.log.info("What Hit Me? the server has What Hit Me? 1.x (protocol " + msg.protocol + "): leaving");
                leaveTicks = 10;
            }
            oldServerLogged = true;
            return;
        }
        boolean first = !serverHasMod;
        Map<String, Template> t = new java.util.LinkedHashMap<>();
        for (String e : msg.templates) {
            int nl = e.indexOf('\n');
            String name = nl < 0 ? e : e.substring(0, nl);
            t.put(name, Template.of(nl < 0 ? new ArrayList<String>() : java.util.Arrays.asList(e.substring(nl + 1).split("\n", -1))));
        }
        serverTemplates = t;
        serverHasMod = true;
        serverInfo = msg;
        WhmConfig.remoteSettings = io.github.junjun1z.whathitme.core.config.PackSettings.fromJson(msg.settings);
        Safe.run("pack settings", WhmConfig::settingsChanged);
        if (first) {
            FALLBACK.clear();
            FallbackCore.INSTANCE.reset();
        }
        invalidateOptions();
    }

    static void onDeath(Snapshot s) {
        register(s);
        currentDeath = s;
        pendingSummary = s;
        sawDead = false;
        pendingSince = System.currentTimeMillis();
        DeathPanel.INSTANCE.onNewData();
    }

    static void onRecap(Packets.Recap msg) {
        long now = System.currentTimeMillis();
        Snapshot s = msg.snapshot;
        register(s);
        RecapFormatter f = formatter();
        switch (msg.kind) {
            case Packets.Recap.DEATH:
                if (s != null) onDeath(s);
                break;
            case Packets.Recap.DEATH_MESSAGE:
                onDeathMessage(msg);
                break;
            case Packets.Recap.HISTORY:
                print(f.history(s == null ? new ArrayList<>() : s.records, now, WhmConfig.client.chatHistoryLines, msg.count, false, null));
                break;
            case Packets.Recap.LAST:
                if (s == null) print(Msg.LOCAL.tr(Fmt.GRAY, "whathitme.last.none"));
                else {
                    currentDeath = s;
                    print(f.fullRecap(s, now, null));
                }
                break;
            case Packets.Recap.ALERT:
                if (s == null) break;
                Flag fl = s.kind == Snapshot.HEAVY ? Flag.HEAVY_HIT_SNAPSHOT : Flag.TOTEM_CHAT_ALERT;
                if (f.o.on(fl) && !f.alertHidden(s)) print(f.alert(s, 1));
                break;
            case Packets.Recap.SNAPSHOT:
                if (s == null) print(Msg.LOCAL.tr(Fmt.GRAY, "whathitme.snapshot.none"));
                else {
                    print(f.fullRecap(s, now, null));
                    print(Msg.LOCAL.tr(Fmt.GRAY, "whathitme.snapshot.position", msg.index, msg.count));
                }
                break;
            case Packets.Recap.INSPECT_DEATH:
                if (s == null) print(Msg.LOCAL.tr(Fmt.GRAY, "whathitme.inspect.nodeath", msg.who));
                else print(new RecapFormatter(Msg.LOCAL, f.o.without(Flag.ACTION_BUTTONS)).fullRecap(s, now, msg.who));
                break;
            case Packets.Recap.INSPECT_HISTORY:
                // inspect shows another player's records: no [Copy ID] / [Mute] buttons there
                print(new RecapFormatter(Msg.LOCAL, f.o.without(Flag.ACTION_BUTTONS)).history(s == null ? new ArrayList<>() : s.records, now,
                    WhmConfig.client.chatHistoryLines, 0, false, msg.who));
                break;
            default:
                break;
        }
    }

    static void onEntries(Packets.Entries msg) {
        RecapFormatter f = formatter();
        switch (msg.kind) {
            case Packets.Entries.SEARCH:
                print(f.search(msg.query, msg.entries.size() > 30 ? msg.entries.subList(0, 30) : msg.entries, msg.total));
                break;
            case Packets.Entries.EFFECTS:
                print(f.effects(msg.entries, false));
                break;

            default:
                break;
        }
    }

    static void onMessage(Packets.Message msg) {
        if (io.github.junjun1z.whathitme.core.pack.PackProto.KEY.equals(msg.key)) {
            io.github.junjun1z.whathitme.core.pack.PackClient.onChunk(msg);
            return;
        }
        if (Packets.Message.CLIENT_RUN.equals(msg.key)) {
            // a chat button the loader sent to the server instead of the client command ([Mute], [Copy ID], [Copy Recap])
            if (msg.args.length > 0 && CommandText.INTERNAL.contains(msg.args[0].toLowerCase(Locale.ROOT))) execute(msg.args);
            return;
        }
        print(Msg.LOCAL.tr(msg.error ? Fmt.RED : Fmt.GREEN, msg.key, (Object[]) msg.args));
    }


    /** Copies the current death recap as plain text; false when there is none */
    public static boolean copyRecap() {
        Snapshot s = currentDeath;
        if (s == null) return false;
        Snapshot withGear = s;
        if (s.gear == null && !serverHasMod) {
            io.github.junjun1z.whathitme.core.data.Gear g = Safe.get("local equipment", port::localGear, null);
            if (g != null) withGear = s.withGear(g);
        }
        port.setClipboard(new RecapFormatter(Msg.LOCAL, options()).copyText(withGear, System.currentTimeMillis(), Msg.LOCAL.lang()));
        return true;
    }

    // ------------------------------------------------------------ /whm on the client

    private static void request(int kind, String arg) {
        port.send(new Packets.Request(kind, arg));
    }

    /** A clicked chat command: /whm ... runs as the client command (true), anything else is left to the game */
    public static boolean chatClick(String command) {
        if (command == null) return false;
        String c = command.trim();
        if (c.startsWith("/")) c = c.substring(1);
        String low = c.toLowerCase(Locale.ROOT);
        String rest;
        if (low.equals("whm") || low.equals("whathitme")) rest = "";
        else if (low.startsWith("whm ")) rest = c.substring(4);
        else if (low.startsWith("whathitme ")) rest = c.substring(10);
        else return false;
        execute(Completion.args(rest));
        return true;
    }

    /**
     * /whm on a client with the mod. Data that only the server knows is requested with a packet when the server has the
     * mod; otherwise the client fallback ([Client Est.]) is used. Personal settings go to whathitme-client.cfg.
     */
    public static void execute(String[] args) {
        try {
            run(args);
        } catch (CommandText.Failure f) {
            print(f.text);
        } catch (Throwable t) {
            Safe.warn("client command", t);
            print(Msg.LOCAL.tr(Fmt.RED, "whathitme.error.internal"));
        }
    }

    /** Operator (level 2) on the server, or single player with cheats */
    static boolean op() {
        return Safe.get("permission", port::hasOpPermission, false);
    }

    private static void requireOp(Msg m) {
        if (!op()) throw CommandText.err(m, "whathitme.error.noperm");
    }

    /** /whm config [key [value]]: personal keys for everyone, server / modpack keys for operators */
    private static void config(Msg m, String[] args) {
        WhmConfig.Client cfg = WhmConfig.client;
        if (args.length == 1) {
            if (Safe.get("config screen", port::openConfigScreen, false)) return;
            CommandText.config(CHAT, m, cfg, args);
            return;
        }
        boolean personal = cfg.byKey().containsKey(args[1]);
        if (personal) {
            if (args.length > 2 && cfg.progress(args[1]) != null) throw CommandText.err(m, "whathitme.config.progress", args[1]);
            if (args.length > 2 && locked(args[1])) throw CommandText.err(m, "whathitme.config.locked", args[1]);
            CommandText.config(CHAT, m, cfg, args);
            return;
        }
        if (!WhmConfig.common.byKey().containsKey(args[1])) throw CommandText.err(m, "whathitme.config.unknown", args[1]);
        if (args.length == 2) {
            CommandText.config(CHAT, m, WhmConfig.common, args);
            return;
        }
        requireOp(m);
        if (locked(args[1])) throw CommandText.err(m, "whathitme.config.locked", args[1]);
        if (serverHasMod) port.sendServerCommand("whm " + Completion.join(args, 0));
        else CommandText.config(CHAT, m, WhmConfig.common, args);
    }

    private static void run(String[] args) {
        Msg m = Msg.LOCAL;
        RecapFormatter f = formatter();
        String sub = args.length == 0 ? "history" : args[0].toLowerCase(Locale.ROOT);
        long now = System.currentTimeMillis();
        WhmConfig.Client cfg = WhmConfig.client;
        boolean server = serverHasMod;
        // pack asks the server first where the client does not know its op level
        if (!sub.equals("pack") && !canUse(sub)) throw CommandText.denied(m, sub, WhmConfig.settings());
        switch (sub) {
            case "history": {
                if (server) request(Packets.Request.HISTORY, "");
                else print(f.history(FALLBACK.records(), now, cfg.chatHistoryLines, FALLBACK.snapshots().size(), true, null));
                break;
            }
            case "last": {
                if (server) {
                    request(Packets.Request.LAST, "");
                } else {
                    Snapshot s = FALLBACK.lastDeath();
                    if (s == null) print(m.tr(Fmt.GRAY, "whathitme.last.none"));
                    else print(f.fullRecap(s, now, null));
                }
                break;
            }
            case "snapshot": {
                int n = args.length > 1 ? Completion.parseInt(args[1], 1) : 1;
                if (server) {
                    request(Packets.Request.SNAPSHOT, String.valueOf(n));
                } else {
                    List<Snapshot> list = FALLBACK.snapshots();
                    if (n < 1 || n > list.size()) print(m.tr(Fmt.GRAY, "whathitme.snapshot.none"));
                    else {
                        print(f.fullRecap(list.get(n - 1), now, null));
                        print(m.tr(Fmt.GRAY, "whathitme.snapshot.position", n, list.size()));
                    }
                }
                break;
            }
            case "effects": {
                if (server) request(Packets.Request.EFFECTS, "");
                else print(f.effects(port.localEffects(), true));
                break;
            }
            case "togglechat": {
                cfg.set(Flag.RESPAWN_CHAT_SUMMARY.key, "toggle");
                boolean on = (cfg.mask & Flag.RESPAWN_CHAT_SUMMARY.bit()) != 0;
                print(m.tr(Fmt.YELLOW, on ? "whathitme.togglechat.on" : "whathitme.togglechat.off"));
                break;
            }
            case "mute": {
                // [Mute] chat button: personal ignore list (edited in personal mode otherwise)
                if (personalLocked("ignore")) throw CommandText.err(m, "whathitme.personal.locked");
                if (args.length < 2) break;
                String key = Completion.join(args, 1).trim();
                if (io.github.junjun1z.whathitme.core.data.MatchKey.invalid(key) != null && !cfg.ignoredDamageIds.contains(key)) {
                    throw CommandText.err(m, "whathitme.pack.err.badkey", key);
                }
                boolean ign = cfg.toggleIgnore(key);
                print(m.tr(Fmt.YELLOW, ign ? "whathitme.ignore.added" : "whathitme.ignore.removed", key));
                // the server leaves it out of /whm stats at once
                if (server) sendIgnore();
                break;
            }
            case "config":
                config(m, args);
                break;
            case "stats": {
                if (server) port.sendServerCommand("whm stats");
                else print(CommandText.stats(m, f, Stats.of(LOCAL_ID), m.text("whathitme.stats.you")));
                break;
            }
            case "test": {
                requireOp(m);
                if (args.length < 2) throw CommandText.usage(m, TestPreview.USAGE);
                if (server) port.sendServerCommand("whm " + Completion.join(args, 0));
                else print(TestPreview.lines(m, f, args, null, "", null, "", 20f));
                break;
            }
            case "search": {
                if (args.length < 2) throw CommandText.usage(m, "/whm search <query | #tag | @modid>");
                String q = Completion.join(args, 1);
                if (server) {
                    request(Packets.Request.SEARCH, q);
                } else {
                    List<Entry> all = SearchEngine.search(q, CATALOG, port.registries());
                    print(f.search(q, all.size() > 30 ? all.subList(0, 30) : all, all.size()));
                }
                break;
            }
            case "inspect": {
                requireOp(m);
                if (args.length < 2) throw CommandText.usage(m, "/whm inspect <player>");
                if (!server) throw CommandText.err(m, "whathitme.error.needserver");
                request(Packets.Request.INSPECT, args[1]);
                break;
            }

            case "reload": {
                requireOp(m);
                WhmConfig.reloadCommon();
                WhmConfig.reloadClient();
                if (!server) CatalogCache.rescan(port.registries());
                print(m.tr(Fmt.GREEN, "whathitme.reload.done"));
                for (String w : WhmConfig.client.templateWarnings) print(m.tr(Fmt.GOLD, "whathitme.reload.warning", w));
                if (!server) {
                    print(m.tr(Fmt.GRAY, "whathitme.reload.pack", WhmConfig.pack.files.size(), WhmConfig.pack.errors.size()));
                    for (String e : WhmConfig.pack.errors) print(m.tr(Fmt.RED, "whathitme.reload.warning", e));
                    for (String w : WhmConfig.pack.warnings) print(m.tr(Fmt.GOLD, "whathitme.reload.warning", w));
                }
                if (server && (port.isSingleplayer() || port.hasOpPermission())) request(Packets.Request.RELOAD, "");
                break;
            }
            case "copy": {
                if (args.length < 2) throw CommandText.usage(m, "/whm copy <text>");
                String text = Completion.join(args, 1);
                port.setClipboard(text);
                print(m.tr(Fmt.GREEN, "whathitme.copy.done", text));
                break;
            }
            case "copyrecap": {
                if (!copyRecap()) {
                    print(m.tr(Fmt.GRAY, "whathitme.last.none"));
                    break;
                }
                print(m.tr(Fmt.GREEN, "whathitme.copyrecap.done"));
                break;
            }
            case "server": {
                if (!server || singleplayer()) throw CommandText.err(m, "whathitme.error.needserver");
                port.sendServerCommand("whm " + (args.length > 1 ? Completion.join(args, 1) : "help"));
                break;
            }
            case "template":
                template(m, f, args, now);
                break;
            case "pack":
                pack(m, args);
                break;
            case "help":
                CommandText.help(CHAT, m, true, op(), WhmConfig.settings(), singleplayer());
                break;
            default:
                print(m.tr(Fmt.RED, "whathitme.error.unknown", sub));
                CommandText.help(CHAT, m, true, op(), WhmConfig.settings(), singleplayer());
        }
    }

    /** The latest death recap this client knows (server or estimate), null = none */
    public static Snapshot latestDeath() {
        if (currentDeath != null) return currentDeath;
        return serverHasMod ? null : FALLBACK.lastDeath();
    }

    /** The server has What Hit Me? 1.3+ (pack editor protocol) */
    public static boolean serverPackEditor() {
        Packets.ServerInfo i = serverInfo;
        return serverHasMod && i != null && i.protocol >= 3;
    }

    /** /whm pack: the pack editor (operators only; players edit their own lists in /whm config) */
    private static void pack(Msg m, String[] args) {
        if (!serverHasMod) throw CommandText.err(m, "whathitme.pack.needserver");
        if (!serverPackEditor()) throw CommandText.err(m, "whathitme.pack.needserver");
        if (!op()) throw CommandText.err(m, "whathitme.pack.noperm");
        if (!Safe.get("op level", port::knowsOpLevel, true)) {
            askPack(m);
            return;
        }
        if (!Safe.get("pack editor", () -> port.openPackEditor(false), false)) throw CommandText.err(m, "whathitme.pack.unavailable");
    }

    /** The client does not know its op level: ask the server first, open the editor only when it answers with the state */
    private static void askPack(Msg m) {
        io.github.junjun1z.whathitme.core.pack.PackClient c = new io.github.junjun1z.whathitme.core.pack.PackClient();
        java.util.concurrent.atomic.AtomicBoolean done = new java.util.concurrent.atomic.AtomicBoolean();
        c.listen(msg -> {
            String type = String.valueOf(msg.get("type"));
            if (!"denied".equals(type) && !"state".equals(type) || !done.compareAndSet(false, true)) return;
            c.listen(null);
            if ("denied".equals(type)) print(m.tr(Fmt.RED, "whathitme.pack.noperm"));
            else if (!Safe.get("pack editor", () -> port.openPackEditor(false), false)) print(m.tr(Fmt.RED, "whathitme.pack.unavailable"));
        });
        java.util.Map<String, Object> op = new java.util.LinkedHashMap<>();
        op.put("op", "state");
        c.send(op);
    }

    /** /whm template [preview &lt;output&gt; | reset [output]] */
    private static void template(Msg m, RecapFormatter f, String[] args, long now) {
        String usage = "/whm template [preview <" + String.join("|", Template.OUTPUTS) + "> | reset [output]]";
        if (args.length == 1) {
            if (Safe.get("template editor", port::openTemplateEditor, false)) return;
            throw CommandText.usage(m, usage);
        }
        String a = args[1].toLowerCase(Locale.ROOT);
        if (a.equals("preview") && args.length >= 3) {
            print(io.github.junjun1z.whathitme.core.cmd.TemplatePreview.lines(f, args[2], latestDeath(), now));
            return;
        }
        if (a.equals("reset")) {
            try {
                if (args.length >= 3) {
                    String out = args[2].toLowerCase(Locale.ROOT);
                    if (!Template.isOutput(out)) throw CommandText.err(m, "whathitme.template.unknown", args[2], String.join(", ", Template.OUTPUTS));
                    if (Templates.locked(out, ClientCore::locked)) throw CommandText.err(m, "whathitme.template.locked", out);
                    Templates.savePersonal(out, null);
                } else {
                    if (personalLocked("templates")) throw CommandText.err(m, "whathitme.personal.locked");
                    Templates.resetPersonal();
                }
            } catch (java.io.IOException e) {
                throw CommandText.err(m, "whathitme.template.savefailed", String.valueOf(e.getMessage()));
            }
            WhmConfig.reloadClient();
            print(m.tr(Fmt.GREEN, "whathitme.template.resetdone"));
            return;
        }
        throw CommandText.usage(m, usage);
    }

    /** Tab completion of the client command */
    public static List<String> complete(String[] args) {
        try {
            return completeImpl(args);
        } catch (Throwable t) {
            Safe.warn("client tab completion", t);
            return Collections.emptyList();
        }
    }

    private static List<String> completeImpl(String[] args) {
        List<String> subs = CommandText.visible(CommandText.CLIENT_SUBS, op(), WhmConfig.settings(), singleplayer());
        if (args.length <= 1) return Completion.matching(args, subs);
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (!subs.contains(sub)) return Collections.emptyList();
        if (args.length == 2) {
            switch (sub) {
                case "test": {
                    List<String> ids = new ArrayList<>(CATALOG.ids());
                    for (Entry e : CatalogCache.view(port.registries()).damageTypeEntries()) ids.add(e.id);
                    return Completion.matching(args, ids);
                }
                case "config": {
                    java.util.Set<String> keys = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
                    keys.addAll(WhmConfig.client.keys());
                    if (op()) keys.addAll(WhmConfig.common.keys());
                    return Completion.matching(args, keys);
                }
                case "inspect":
                    return Completion.matching(args, port.onlinePlayerNames());
                case "snapshot":
                    return Completion.matching(args, "1", "2", "3", "4", "5");
                case "server":
                    return Completion.matching(args, CommandText.visible(CommandText.SERVER_FORWARD, op(), WhmConfig.settings(), false));
                case "template":
                    return Completion.matching(args, "preview", "reset");
                default:
                    break;
            }
        }
        if (sub.equals("test")) {
            List<String> extra = TestPreview.completeOptions(args, java.util.Collections.<String>emptyList());
            if (extra != null) return extra;
            return Completion.testArgs(args, CatalogCache.view(port.registries()));
        }
        if (sub.equals("search")) return Completion.matching(args, Completion.searchSuggestions(CATALOG.ids()));
        if (sub.equals("template") && args.length == 3) return Completion.matching(args, Template.OUTPUTS);

        if (sub.equals("config") && args.length == 3) {
            WhmConfig.Base b = WhmConfig.client.byKey().containsKey(args[1]) ? WhmConfig.client : WhmConfig.common;
            return Completion.matching(args, b.values(args[1]));
        }
        return Collections.emptyList();
    }
}
