package io.github.junjun1z.whathitme.core.rules;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.github.junjun1z.whathitme.core.config.PackConfig;
import io.github.junjun1z.whathitme.core.config.WhmConfig;
import io.github.junjun1z.whathitme.core.data.DamageRecord;
import io.github.junjun1z.whathitme.core.data.Gear;
import io.github.junjun1z.whathitme.core.data.MatchKey;
import io.github.junjun1z.whathitme.core.data.RuleMark;
import io.github.junjun1z.whathitme.core.data.Snapshot;
import io.github.junjun1z.whathitme.core.script.Scripts;
import io.github.junjun1z.whathitme.core.server.PlayerHandle;

/**
 * Evaluates the pack rules for one player during one output build (server side, or a client without a server that has
 * the mod: player null, every condition false). Priority is the list order only: per field, the first rule from the top
 * whose key matches and whose active branch ("then" when the conditions are met, else "else") sets the field wins.
 * Condition results are cached only in this object, so a quest completed a moment ago already changes the next output.
 */
public final class RuleEval {

    /** The result for one target: every field with the rule it came from (null = not set by any rule) */
    public static final class Resolved {
        public String name;
        public String hint;
        public String deathMessage;
        public Rule.Triggers triggers;
        public Boolean ignore;
        public int hide;
        /** Field name -&gt; rule that set it */
        public final Map<String, Rule> from = new HashMap<>();
        /** Branch that set the triggers (identity for oncePerPlayer / cooldowns) */
        public Rule.Branch triggerBranch;
        /** Every rule whose key matched, in list order */
        public final List<Rule> matched = new ArrayList<>();

        public boolean isEmpty() {
            return from.isEmpty();
        }

        public boolean ignored() {
            return Boolean.TRUE.equals(ignore);
        }

        /** The mark these fields give a record, null = none */
        public RuleMark mark() {
            return new Rule.Branch(name, hint, deathMessage, triggers, ignore, hide).mark();
        }

        /** Identity of the triggers for oncePerPlayer / cooldowns */
        public String triggerId() {
            Rule r = from.get(Rule.TRIGGERS);
            return r == null ? "" : r.id(triggerBranch);
        }
    }

    private final PlayerHandle player;
    private final List<Rule> rules;
    /** Conditions treated as fulfilled (/whm test --assume; "!x" = treated as not fulfilled) */
    private final Set<String> assumed = new HashSet<>();
    private final Set<String> assumedNot = new HashSet<>();
    private final Map<String, Boolean> cache = new HashMap<>();

    public RuleEval(PlayerHandle player, PackConfig pack) {
        this.player = player;
        this.rules = pack == null ? new ArrayList<Rule>() : pack.rules;
    }

    /** Rules of the current pack folder for this player (null = console / nobody: every condition is false) */
    public static RuleEval of(PlayerHandle player) {
        return new RuleEval(player, WhmConfig.pack);
    }

    public RuleEval assume(Collection<String> conds) {
        for (String s : conds) {
            Condition c = Condition.parse(s);
            if (c.negate) assumedNot.add(c.positive());
            else assumed.add(c.positive());
        }
        return this;
    }

    public boolean hasRules() {
        return !rules.isEmpty();
    }

    /** Outputs need this evaluator: rules, script variables, or records that scripts changed */
    public boolean needed(List<DamageRecord> records) {
        if (!rules.isEmpty() || Scripts.active()) return true;
        for (DamageRecord r : records) if (r != null && r.mark != null) return true;
        return false;
    }

    public PlayerHandle player() {
        return player;
    }

    /** One condition with "!" applied */
    public boolean test(Condition c) {
        String k = c.positive();
        Boolean v;
        if (assumed.contains(k)) v = Boolean.TRUE;
        else if (assumedNot.contains(k)) v = Boolean.FALSE;
        else {
            v = cache.get(k);
            if (v == null) {
                v = player == null ? Boolean.FALSE : Conditions.evaluate(c, player);
                cache.put(k, v);
            }
        }
        return c.negate != v;
    }

    /** Every field for this target, first rule from the top wins per field */
    public Resolved resolve(MatchKey.Target t) {
        Resolved out = new Resolved();
        for (Rule r : rules) {
            if (!r.key.matches(t)) continue;
            out.matched.add(r);
            Rule.Branch b = r.branch(this);
            if (out.name == null && b.name != null) {
                out.name = b.name;
                out.from.put(Rule.NAME, r);
            }
            if (out.hint == null && b.hint != null) {
                out.hint = b.hint;
                out.from.put(Rule.HINT, r);
            }
            if (out.deathMessage == null && b.deathMessage != null) {
                out.deathMessage = b.deathMessage;
                out.from.put(Rule.DEATH_MESSAGE, r);
            }
            if (out.triggers == null && b.triggers != null) {
                out.triggers = b.triggers;
                out.triggerBranch = b;
                out.from.put(Rule.TRIGGERS, r);
            }
            if (out.ignore == null && b.ignore != null) {
                out.ignore = b.ignore;
                out.from.put(Rule.IGNORE, r);
            }
            if (out.hide == 0 && b.hide != 0) {
                out.hide = b.hide;
                out.from.put(Rule.HIDE, r);
            }
        }
        return out;
    }

    public Resolved resolve(DamageRecord r) {
        return r == null || rules.isEmpty() ? new Resolved() : resolve(MatchKey.Target.of(r));
    }

    /**
     * The record as this player may see it: the rule result combined with what scripts changed, the script variable
     * values attached, hidden fields removed
     */
    public DamageRecord apply(DamageRecord r) {
        if (r == null) return null;
        RuleMark rm = rules.isEmpty() ? null : resolve(r).mark();
        RuleMark m = RuleMark.combine(rm, r.mark);
        Map<String, String> vars = player == null ? java.util.Collections.<String, String>emptyMap() : Scripts.variables(player, r);
        if (!vars.isEmpty()) m = (m == null ? new RuleMark(0, "", "") : m).withVars(vars);
        if (m == null) return r;
        return m.strip(r).withMark(m);
    }

    public List<DamageRecord> apply(List<DamageRecord> list) {
        if (!needed(list)) return list;
        List<DamageRecord> out = new ArrayList<>(list.size());
        for (DamageRecord r : list) out.add(apply(r));
        return out;
    }

    /**
     * A snapshot as this player may see it. When the key record hides the death message, the vanilla message is replaced
     * by {@code hiddenDeathJson} ("" = left out).
     */
    public Snapshot apply(Snapshot s, String hiddenDeathJson) {
        if (s == null || !needed(s.records)) return s;
        List<DamageRecord> list = apply(s.records);
        DamageRecord k = s.keyIndex >= 0 && s.keyIndex < list.size() ? list.get(s.keyIndex) : null;
        String dm = s.deathMessage;
        Gear g = s.gear;
        if (k != null && k.hidden(RuleMark.H_DEATH_MESSAGE) && !dm.isEmpty()) dm = hiddenDeathJson == null ? "" : hiddenDeathJson;
        if (k != null && k.hidden(RuleMark.H_POSITION) && g != null) g = g.withoutPosition();
        return new Snapshot(s.kind, s.time, list, s.keyIndex, dm, g);
    }
}
