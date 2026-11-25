package io.github.junjun1z.whathitme.devtest;

import java.util.LinkedHashMap;
import java.util.Map;

import io.github.junjun1z.whathitme.core.config.WhmConfig;
import io.github.junjun1z.whathitme.core.data.DamageRecord;
import io.github.junjun1z.whathitme.core.data.MatchKey;
import io.github.junjun1z.whathitme.core.rules.Rule;
import io.github.junjun1z.whathitme.core.rules.RuleEval;

/** Reads of the loaded pack rules for the self-tests (conditions count as not met) */
final class PackQ {

    private PackQ() {}

    static RuleEval.Resolved at(String id) {
        return new RuleEval(null, WhmConfig.pack).resolve(MatchKey.Target.id(id));
    }

    static RuleEval.Resolved at(MatchKey.Target t) {
        return new RuleEval(null, WhmConfig.pack).resolve(t);
    }

    static RuleEval.Resolved at(DamageRecord r) {
        return new RuleEval(null, WhmConfig.pack).resolve(r);
    }

    /** The record with the pack rules applied (mark) */
    static DamageRecord marked(DamageRecord r) {
        return new RuleEval(null, WhmConfig.pack).apply(r);
    }

    static String name(String id) {
        return at(id).name;
    }

    static String hint(String id) {
        return at(id).hint;
    }

    static String deathMessage(String id) {
        return at(id).deathMessage;
    }

    static boolean ignored(String id) {
        return at(id).ignored();
    }

    /** Rules with triggers in a branch */
    static int triggers() {
        int n = 0;
        for (Rule r : WhmConfig.pack.rules) if (r.then.triggers != null || r.otherwise.triggers != null) n++;
        return n;
    }

    static boolean noDeathMessages() {
        for (Rule r : WhmConfig.pack.rules) if (r.then.deathMessage != null || r.otherwise.deathMessage != null) return false;
        return true;
    }

    /** match -&gt; "name / hint / deathMessage" of the then branches (diagnostics) */
    static Map<String, String> names() {
        Map<String, String> out = new LinkedHashMap<>();
        for (Rule r : WhmConfig.pack.rules) out.put(r.match, r.then.name + " / " + r.then.hint + " / " + r.then.deathMessage);
        return out;
    }
}
