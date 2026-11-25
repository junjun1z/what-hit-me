package io.github.junjun1z.whathitme.integration.minetweaker;

import stanhebben.zenscript.annotations.ZenClass;
import stanhebben.zenscript.annotations.ZenMethod;

/**
 * The registration methods of WhatHitMe as an object, for use inside script functions (ZenScript 1 functions cannot call
 * static methods): the argument of onRegister and event.api.
 */
@ZenClass("mods.whathitme.Api")
public class ZenApi {

    static final ZenApi INSTANCE = new ZenApi();

    @ZenMethod
    public void condition(String name, IPlayerCondition fn) {
        WhatHitMeZS.condition(name, fn);
    }

    @ZenMethod
    public void condition(String name, String description, IPlayerCondition fn) {
        WhatHitMeZS.condition(name, description, fn);
    }

    @ZenMethod
    public void variable(String name, IPlayerVariable fn) {
        WhatHitMeZS.variable(name, fn);
    }

    @ZenMethod
    public void variable(String name, String description, IPlayerVariable fn) {
        WhatHitMeZS.variable(name, description, fn);
    }

    @ZenMethod
    public void setSetting(String key, String value, boolean locked) {
        WhatHitMeZS.setSetting(key, value, locked);
    }

    @ZenMethod
    public void setSettingRule(String key, String json) {
        WhatHitMeZS.setSettingRule(key, json);
    }

    @ZenMethod
    public void addLock(String group, String name) {
        WhatHitMeZS.addLock(group, name);
    }

    @ZenMethod
    public void disableVariable(String name) {
        WhatHitMeZS.disableVariable(name);
    }

    @ZenMethod
    public void addTemplate(String output, String[] lines) {
        WhatHitMeZS.addTemplate(output, lines);
    }

    @ZenMethod
    public void addRule(String json) {
        WhatHitMeZS.addRule(json);
    }
}
