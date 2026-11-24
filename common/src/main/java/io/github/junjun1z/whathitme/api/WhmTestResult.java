package io.github.junjun1z.whathitme.api;

import java.util.List;
import java.util.Map;

/** What a death from a damage id would show for a player (the data of /whm test). */
public interface WhmTestResult {

    /** Display name (English, plain) */
    String getName();

    /** Tip (English, plain), "" = none */
    String getHint();

    /** The first matching rule as "match (file #n)", "" = none */
    String getRule();

    /** Field (name, hint, deathMessage, triggers, ignore, hide) -&gt; the rule that set it, "match (file #n)" */
    Map<String, String> getFieldRules();

    /** A rule ignores this damage */
    boolean isIgnored();

    /** Hidden fields */
    List<String> getHidden();

    /** The custom / hidden death message, "" = vanilla */
    String getDeathMessage();

    /** Commands the rule triggers would run */
    List<String> getCommands();
}
