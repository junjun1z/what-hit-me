package io.github.junjun1z.whathitme.core.text;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.junjun1z.whathitme.core.config.WhmConfig.Flag;
import io.github.junjun1z.whathitme.core.data.DamageRecord;
import io.github.junjun1z.whathitme.core.data.MatchKey;
import io.github.junjun1z.whathitme.core.data.RuleMark;
import io.github.junjun1z.whathitme.core.rules.RuleEval;

/**
 * What to show and how, for one recipient: effective display flags, personal ignore list, renames and tips, and the pack
 * rules for records without a server mark (a client without a server that has the mod, ids in search / stats). The
 * personal layers have priority unless the record's rule hides fields (enforced) or the pack locks them (then they are
 * not added); inside a layer the most specific matching composite key wins ({@link MatchKey}).
 */
public final class DisplayOptions {

    private static final class Layer {
        final Map<String, String> map;
        final List<MatchKey> keys;

        Layer(Map<String, String> m) {
            map = new LinkedHashMap<>(m);
            keys = MatchKey.parseAll(map.keySet());
        }
    }

    public final int mask;
    private final List<MatchKey> ignore = new ArrayList<>();
    /** The personal renames / tips; a rule that hides fields skips them */
    private final List<Layer> personalRename = new ArrayList<>();
    private final List<Layer> personalHint = new ArrayList<>();
    /** Pack rules for records without a mark and for bare ids (null = none on this side) */
    private RuleEval rules;
    /** The recipient has the mod: buttons run client commands (clipboard) */
    public final boolean clientActions;
    public final int summarySeconds;
    /** Templates of the outputs (output name -> template); missing = built-in output */
    private Map<String, Template> templates = new LinkedHashMap<>();
    /** Templates without the personal ones (records of an enforced rule) */
    private Map<String, Template> packTemplates = new LinkedHashMap<>();
    /** Name of the reader ({player}) */
    public String player = "";

    public DisplayOptions(int mask, boolean clientActions, int summarySeconds) {
        this.mask = mask;
        this.clientActions = clientActions;
        this.summarySeconds = summarySeconds;
    }

    /** Personal ignore keys */
    public DisplayOptions ignore(Collection<String> keys) {
        for (String s : keys) {
            if (s != null && !s.trim().isEmpty()) ignore.add(MatchKey.parse(s));
        }
        return this;
    }

    /** Personal renames (highest priority, skipped for records of an enforced rule) */
    public DisplayOptions personalRenames(Map<String, String> m) {
        if (m != null && !m.isEmpty()) personalRename.add(0, new Layer(m));
        return this;
    }

    public DisplayOptions personalHints(Map<String, String> m) {
        if (m != null && !m.isEmpty()) personalHint.add(0, new Layer(m));
        return this;
    }

    /** Pack rules used for records without a mark and for ids (null / no rules = none) */
    public DisplayOptions rules(RuleEval e) {
        rules = e != null && e.hasRules() ? e : null;
        return this;
    }

    /** Templates of the pack / server only (used for records of an enforced rule) */
    public DisplayOptions packTemplates(Map<String, Template> t) {
        if (t != null) packTemplates.putAll(t);
        return this;
    }

    /** A copy of these options with one flag turned off */
    public DisplayOptions without(Flag f) {
        return copy(mask & ~f.bit());
    }

    /** A copy with every display switch on (death triggers) */
    public DisplayOptions withAll() {
        return copy(io.github.junjun1z.whathitme.core.config.WhmConfig.ALL_FLAGS);
    }

    private DisplayOptions copy(int newMask) {
        DisplayOptions o = new DisplayOptions(newMask, clientActions, summarySeconds);
        o.ignore.addAll(ignore);
        o.personalRename.addAll(personalRename);
        o.personalHint.addAll(personalHint);
        o.rules = rules;
        o.templates.putAll(templates);
        o.packTemplates.putAll(packTemplates);
        o.player = player;
        return o;
    }

    /** A copy where one output uses the given template (null = built-in); used by the template editor preview */
    public DisplayOptions withTemplate(String output, Template t) {
        DisplayOptions o = copy(mask);
        if (t == null) o.templates.remove(output);
        else o.templates.put(output, t);
        return o;
    }

    public DisplayOptions templates(Map<String, Template> t) {
        if (t != null) templates.putAll(t);
        return this;
    }

    public DisplayOptions player(String name) {
        player = name == null ? "" : name;
        return this;
    }

    /** The template of an output, null = built-in */
    public Template template(String output) {
        Template t = templates.get(output);
        return t == null || t.lines.isEmpty() ? null : t;
    }

    /** The template of an output for a record: an enforced rule skips the personal templates */
    public Template template(String output, DamageRecord r) {
        if (r == null || r.mark == null || !r.mark.enforced()) return template(output);
        Template t = packTemplates.get(output);
        return t == null || t.lines.isEmpty() ? null : t;
    }

    public boolean on(Flag f) {
        return (mask & f.bit()) != 0;
    }

    private RuleEval.Resolved resolve(MatchKey.Target t) {
        return rules == null ? null : rules.resolve(t);
    }

    /** The pack rule fields for a target without a record (null = no rules) */
    public RuleEval.Resolved resolved(MatchKey.Target t) {
        return resolve(t);
    }

    /** Ignored personally or by a pack rule */
    public boolean ignored(String id) {
        return ignored(MatchKey.Target.id(id));
    }

    public boolean ignored(MatchKey.Target t) {
        if (MatchKey.any(ignore, t)) return true;
        RuleEval.Resolved r = resolve(t);
        return r != null && r.ignored();
    }

    public boolean ignored(DamageRecord r) {
        MatchKey.Target t = MatchKey.Target.of(r);
        if (MatchKey.any(ignore, t)) return true;
        if (r.mark != null) return r.mark.has(RuleMark.IGNORE);
        RuleEval.Resolved x = resolve(t);
        return x != null && x.ignored();
    }

    public String rename(String id) {
        return rename(MatchKey.Target.id(id));
    }

    /** Personal rename (unless enforced), else the rule name of a record without a mark */
    public String rename(DamageRecord r) {
        MatchKey.Target t = MatchKey.Target.of(r);
        String p = r.mark != null && r.mark.enforced() ? null : lookup(personalRename, t);
        if (p != null || r.mark != null) return p;
        RuleEval.Resolved x = resolve(t);
        return x == null ? null : x.name;
    }

    /** Personal rename of a record, null = none */
    public String personalRename(DamageRecord r) {
        return lookup(personalRename, MatchKey.Target.of(r));
    }

    public String personalHint(DamageRecord r) {
        return lookup(personalHint, MatchKey.Target.of(r));
    }

    public String hint(String id) {
        return hint(MatchKey.Target.id(id));
    }

    public String hint(DamageRecord r) {
        MatchKey.Target t = MatchKey.Target.of(r);
        String p = r.mark != null && r.mark.enforced() ? null : lookup(personalHint, t);
        if (p != null || r.mark != null) return p;
        RuleEval.Resolved x = resolve(t);
        return x == null ? null : x.hint;
    }

    public String hint(MatchKey.Target t) {
        String p = lookup(personalHint, t);
        if (p != null) return p;
        RuleEval.Resolved x = resolve(t);
        return x == null ? null : x.hint;
    }

    public String rename(MatchKey.Target t) {
        String p = lookup(personalRename, t);
        if (p != null) return p;
        RuleEval.Resolved x = resolve(t);
        return x == null ? null : x.name;
    }

    private static String lookup(List<Layer> layers, MatchKey.Target t) {
        for (Layer l : layers) {
            String v = MatchKey.best(l.map, l.keys, t);
            if (v != null) return v;
        }
        return null;
    }
}
