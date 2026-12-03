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
        // causes the reader ignores are not listed
        java.util.List<io.github.junjun1z.whathitme.core.data.Stats.Cause> top = new java.util.ArrayList<>();
        for (io.github.junjun1z.whathitme.core.data.Stats.Cause c : st.top(io.github.junjun1z.whathitme.core.data.Stats.MAX_CAUSES)) {
            if (top.size() < 5 && !f.o.ignored(causeTarget(c))) top.add(c);
        }
        if (top.isEmpty()) {
            // only ignored causes: no list, but not "no deaths" either
            if (st.causes.isEmpty()) out.add(m.tr(Fmt.GRAY, "whathitme.stats.none"));
            return out;
        }
        out.add(m.tr(Fmt.GOLD, "whathitme.stats.top"));
        int i = 1;
        for (io.github.junjun1z.whathitme.core.data.Stats.Cause c : top) {
            io.github.junjun1z.whathitme.core.data.MatchKey.Target t = causeTarget(c);
            String ren = f.o.rename(t);
            // a rule that hides the damage id or the attacker hides the cause name too (no spoiler in the stats)
            io.github.junjun1z.whathitme.core.rules.RuleEval.Resolved r = f.o.resolved(t);
            int hide = r == null ? 0 : r.hide;
            boolean idHidden = (hide & io.github.junjun1z.whathitme.core.data.RuleMark.H_DAMAGE_ID) != 0;
            boolean hidden = idHidden || ((hide & io.github.junjun1z.whathitme.core.data.RuleMark.H_ATTACKER) != 0 && !t.entityId.isEmpty());
            Txt name = ren != null ? f.custom(ren) : hidden ? Txt.lit("???")
                : c.id.startsWith("mob:") && !c.name.isEmpty() ? m.name(c.nameKey, c.name) : f.typeName(c.name);
            Txt line = m.tr(Fmt.WHITE, "whathitme.stats.line", i++, name, c.deaths);
            if (!idHidden) line.hover(m.tr("whathitme.hover.id", c.id));
            out.add(line);
        }
        return out;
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
