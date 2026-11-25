package io.github.junjun1z.whathitme.integration.kubejs;

import dev.latvian.kubejs.event.EventJS;

/**
 * events.listen('whathitme.register'): everything registered here is removed and registered again on every rebuild (server start,
 * /whm reload, /reload). The same methods as the global WhatHitMe.
 */
public class RegisterEventJS extends EventJS {

    static final String ID = "whathitme.register";

    private final WhatHitMeJS w = new WhatHitMeJS();

    public void condition(String name, PlayerPredicate fn) {
        w.condition(name, fn);
    }

    public void condition(String name, String description, PlayerPredicate fn) {
        w.condition(name, description, fn);
    }

    public void variable(String name, PlayerValue fn) {
        w.variable(name, fn);
    }

    public void variable(String name, String description, PlayerValue fn) {
        w.variable(name, description, fn);
    }

    public void setSetting(String key, String value, boolean locked) {
        w.setSetting(key, value, locked);
    }

    public void setSettingRule(String key, String json) {
        w.setSettingRule(key, json);
    }

    public void addLock(String group, String name) {
        w.addLock(group, name);
    }

    public void disableVariable(String name) {
        w.disableVariable(name);
    }

    public void addTemplate(String output, Object lines) {
        w.addTemplate(output, lines);
    }

    public void addRule(Object rule) {
        w.addRule(rule);
    }
}
