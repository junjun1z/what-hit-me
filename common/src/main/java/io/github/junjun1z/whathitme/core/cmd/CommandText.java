package io.github.junjun1z.whathitme.core.cmd;

import io.github.junjun1z.whathitme.core.config.WhmConfig;
import io.github.junjun1z.whathitme.core.text.Fmt;
import io.github.junjun1z.whathitme.core.text.Msg;
import io.github.junjun1z.whathitme.core.text.Txt;

/** Output shared by the client and the server command: help, /whm config, errors. */
public final class CommandText {

    /** Subcommands of the server command (players without the mod, console) */
    public static final String[] SERVER_SUBS = {"history", "last", "effects", "stats", "togglechat", "config", "search", "inspect", "test",
        "reload", "snapshot", "template", "mute", "help"};
    /** Subcommands of the client command */
    public static final String[] CLIENT_SUBS = {"history", "last", "effects", "stats", "togglechat", "config", "search",
        "inspect", "test", "reload", "snapshot", "template", "pack", "copy", "copyrecap", "mute", "server", "help"};
    /** Server subcommands offered after "/whm server " */
    public static final String[] SERVER_FORWARD = {"history", "last", "stats", "config", "search", "inspect", "test", "reload", "help"};
    /** Internal subcommands (chat buttons), never listed in help or completion */
    public static final java.util.List<String> INTERNAL = java.util.Arrays.asList("copy", "copyrecap", "mute");

    private CommandText() {}

    /**
     * The subcommands this sender may use (pack access: everyone / operators / nobody); "server" only on a server, internal
     * button commands left out
     */
    public static java.util.List<String> visible(String[] subs, boolean op, io.github.junjun1z.whathitme.core.config.PackSettings settings, boolean singleplayer) {
        io.github.junjun1z.whathitme.core.config.PackSettings ps = settings != null ? settings : io.github.junjun1z.whathitme.core.config.PackSettings.EMPTY;
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String s : subs) {
            if (INTERNAL.contains(s) || !ps.canUse(s, op)) continue;
            if (s.equals("server") && singleplayer) continue;
            out.add(s);
        }
        return out;
    }

    /** The error for a subcommand this sender may not use: nobody ("locked") or operators only */
    public static Failure denied(Msg m, String sub, io.github.junjun1z.whathitme.core.config.PackSettings settings) {
        io.github.junjun1z.whathitme.core.config.PackSettings ps = settings != null ? settings : io.github.junjun1z.whathitme.core.config.PackSettings.EMPTY;
        return ps.commandLocked(sub) ? err(m, "whathitme.command.locked", sub) : err(m, "whathitme.error.noperm");
    }

    /** Thrown to end a command with a red error line */
    public static final class Failure extends RuntimeException {
        private static final long serialVersionUID = 1L;
        public final transient Txt text;

        public Failure(Txt text) {
            super(null, null, false, false);
            this.text = text;
        }
    }

    public static Failure err(Msg m, String key, Object... args) {
        return new Failure(m.tr(Fmt.RED, key, args));
    }

    public static Failure usage(Msg m, String usage) {
        return err(m, "whathitme.error.usage", usage);
    }

    /** /whm help: only the commands this sender may use */
    public static void help(Sink out, Msg m, boolean client, boolean op, io.github.junjun1z.whathitme.core.config.PackSettings settings, boolean singleplayer) {
        out.send(m.tr(Fmt.GOLD, "whathitme.help.header"));
        for (String s : visible(client ? CLIENT_SUBS : SERVER_SUBS, op, settings, singleplayer)) {
            if (s.equals("help")) continue;
            Txt line = Msg.str(Fmt.YELLOW, "/whm " + s + " ").append(m.tr(Fmt.GRAY, "whathitme.help." + s));
            line.click(Txt.Click.SUGGEST_COMMAND, "/whm " + s + " ");
            out.send(line);
        }
    }

    /** /whm stats */
    public static java.util.List<Txt> stats(Msg m, io.github.junjun1z.whathitme.core.text.RecapFormatter f, io.github.junjun1z.whathitme.core.data.Stats st,
                                            String who) {
        java.util.List<Txt> out = new java.util.ArrayList<>();
        out.add(f.header(m.tr("whathitme.stats.header", who)));
        out.add(m.tr(Fmt.YELLOW, "whathitme.stats.total", st.deaths, f.heartsText((float) st.damageTaken)));
        // deaths the reader ignores (the cause, or the cause by one attacker) are not listed
        java.util.List<StatLine> lines = new java.util.ArrayList<>();
        for (io.github.junjun1z.whathitme.core.data.Stats.Cause c : st.top(io.github.junjun1z.whathitme.core.data.Stats.MAX_CAUSES)) {
            StatLine l = statLine(f, c);
            if (l.shown > 0) lines.add(l);
        }
        lines.sort((x, y) -> y.shown - x.shown);
        if (lines.isEmpty()) {
            // only ignored causes: no list, but not "no deaths" either
            if (st.causes.isEmpty()) out.add(m.tr(Fmt.GRAY, "whathitme.stats.none"));
            return out;
        }
        out.add(m.tr(Fmt.GOLD, "whathitme.stats.top"));
        int i = 1;
        for (StatLine l : lines.size() > 5 ? lines.subList(0, 5) : lines) {
            io.github.junjun1z.whathitme.core.data.Stats.Cause c = l.cause;
            io.github.junjun1z.whathitme.core.data.MatchKey.Target t = causeTarget(c);
            String ren = f.o.rename(t);
            // a rule that hides the damage id or the attacker hides the cause name too (no spoiler in the stats)
            int hide = hideOf(f, t);
            boolean idHidden = (hide & io.github.junjun1z.whathitme.core.data.RuleMark.H_DAMAGE_ID) != 0;
            boolean hidden = idHidden || ((hide & io.github.junjun1z.whathitme.core.data.RuleMark.H_ATTACKER) != 0 && !t.entityId.isEmpty());
            Txt name = ren != null ? f.custom(ren) : hidden ? Txt.lit("???")
                : c.id.startsWith("mob:") && !c.name.isEmpty() ? m.name(c.nameKey, c.name) : f.typeName(c.name);
            Txt line = m.tr(Fmt.WHITE, "whathitme.stats.line", i++, name, l.shown);
            if (!idHidden) line.hover(m.tr("whathitme.hover.id", c.id));
            out.add(line);
            // the attackers of a cause that is not melee (arrows, explosions, magic of different mobs)
            for (Object[] a : l.by) {
                io.github.junjun1z.whathitme.core.data.Stats.Attacker at = (io.github.junjun1z.whathitme.core.data.Stats.Attacker) a[0];
                int ah = hideOf(f, new io.github.junjun1z.whathitme.core.data.MatchKey.Target(c.id, at.id, "", ""));
                boolean aHidden = (ah & (io.github.junjun1z.whathitme.core.data.RuleMark.H_ATTACKER | io.github.junjun1z.whathitme.core.data.RuleMark.H_DAMAGE_ID)) != 0;
                Txt an = aHidden ? Txt.lit("???") : at.name.isEmpty() ? Txt.lit(at.id) : m.name(at.nameKey, at.name);
                Txt sub = m.tr(Fmt.GRAY, "whathitme.stats.by", an, a[1]);
                if (!aHidden) sub.hover(m.tr("whathitme.hover.id", at.id));
                out.add(sub);
            }
        }
        return out;
    }

    /** A cause as /whm stats lists it: deaths the reader does not ignore, and its attackers that are not ignored */
    private static final class StatLine {
        final io.github.junjun1z.whathitme.core.data.Stats.Cause cause;
        int shown;
        /** {Attacker, deaths} most first; empty for melee causes (the attacker is the cause) */
        final java.util.List<Object[]> by = new java.util.ArrayList<>();

        StatLine(io.github.junjun1z.whathitme.core.data.Stats.Cause c) {
            cause = c;
        }
    }

    private static StatLine statLine(io.github.junjun1z.whathitme.core.text.RecapFormatter f, io.github.junjun1z.whathitme.core.data.Stats.Cause c) {
        StatLine l = new StatLine(c);
        java.util.List<io.github.junjun1z.whathitme.core.data.Stats.Attacker> atk = c.attackers();
        int rest = c.unattributed();
        if (atk.isEmpty()) {
            // counted before 2.0 (or no attacker): the cause with its last attacker
            if (!f.o.ignored(causeTarget(c))) l.shown = c.deaths;
            return l;
        }
        boolean melee = c.id.startsWith("mob:");
        for (io.github.junjun1z.whathitme.core.data.Stats.Attacker a : atk) {
            if (f.o.ignored(new io.github.junjun1z.whathitme.core.data.MatchKey.Target(c.id, a.id, "", ""))) continue;
            l.shown += a.deaths;
            if (!melee) l.by.add(new Object[] {a, a.deaths});
        }
        if (rest > 0 && !f.o.ignored(new io.github.junjun1z.whathitme.core.data.MatchKey.Target(c.id, melee ? c.id.substring(4) : "", "", ""))) l.shown += rest;
        return l;
    }

    private static int hideOf(io.github.junjun1z.whathitme.core.text.RecapFormatter f, io.github.junjun1z.whathitme.core.data.MatchKey.Target t) {
        io.github.junjun1z.whathitme.core.rules.RuleEval.Resolved r = f.o.resolved(t);
        return r == null ? 0 : r.hide;
    }

    /** What rules match for a cause of death: its damage id and the attacker of the last such death */
    private static io.github.junjun1z.whathitme.core.data.MatchKey.Target causeTarget(io.github.junjun1z.whathitme.core.data.Stats.Cause c) {
        String ent = c.attacker.isEmpty() && c.id.startsWith("mob:") ? c.id.substring(4) : c.attacker;
        return new io.github.junjun1z.whathitme.core.data.MatchKey.Target(c.id, ent, "", "");
    }

    public static void config(Sink out, Msg m, WhmConfig.Base cfg, String[] args) {
        if (args.length < 2) {
            out.send(m.tr(Fmt.GOLD, "whathitme.config.keys", String.join(", ", cfg.keys())));
            return;
        }
        String key = args[1];
        if (args.length == 2) {
            String v = cfg.get(key);
            if (v == null) throw err(m, "whathitme.config.unknown", key);
            out.send(m.tr(Fmt.YELLOW, "whathitme.config.value", key, v));
            return;
        }
        String value = Completion.join(args, 2);
        String res = cfg.set(key, value);
        if ("unknown".equals(res)) throw err(m, "whathitme.config.unknown", key);
        if ("locked".equals(res)) throw err(m, "whathitme.config.locked", key);
        if ("progress".equals(res)) throw err(m, "whathitme.config.progress", key);
        if (res != null) throw err(m, "whathitme.config.invalid", key, value);
        out.send(m.tr(Fmt.GREEN, "whathitme.config.set", key, cfg.get(key)));
    }
}
