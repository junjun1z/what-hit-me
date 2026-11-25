package io.github.junjun1z.whathitme.devtest;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

import io.github.junjun1z.whathitme.core.Platform;
import io.github.junjun1z.whathitme.core.client.ClientCore;
import io.github.junjun1z.whathitme.core.config.WhmConfig;
import io.github.junjun1z.whathitme.core.text.Fmt;
import io.github.junjun1z.whmdriver.VanillaCommands;

/**
 * Quest mod condition providers in single player (flag "quests"): Game Stages, Better Questing, FTB Quests, whichever are
 * installed. Each gets a rule on the generic damage id and is checked with /whm test before and after the progress.
 */
final class QuestPlan {

    static final int BQ_ID = 9001;
    /** Quest id of the GTNH fork (1.7.10), where quest ids are UUIDs */
    static final java.util.UUID BQ_UUID = java.util.UUID.fromString("6c1f6a3e-9b0d-4c55-8f7e-1d2a3b4c5d6e");

    private final SelfTest t;
    private final DevPort p;
    private final boolean modern;
    /** FTB Quests quest id found in game */
    private String ftbId = "";

    QuestPlan(SelfTest t) {
        this.t = t;
        this.p = t.port;
        this.modern = VanillaCommands.of(p.mcVersion()).atLeast(1, 13, 0);
    }

    private static boolean mod(String id) {
        return Platform.mods.modIds().contains(id);
    }

    private boolean has(String text) {
        return Fmt.strip(t.chatText()).contains(text);
    }

    private void vanilla(Supplier<String> cmd, int wait) {
        t.act(() -> {
            String c = cmd.get();
            t.info("send " + c);
            p.say(c);
        });
        t.sleep(wait);
    }

    private void test(String expect, String name, boolean present) {
        t.clearChat();
        t.act(() -> p.command("/whm test " + SelfTest.id("generic")));
        t.waitFor("/whm test", () -> has("Chat preview"), 80);
        t.check(name, () -> has(expect) == present, (Supplier<?>) () -> t.chatText());
    }

    /** Command locked until the provider's condition is met (spec 8 settings of the test pack) */
    private static String lockCmd(String provider) {
        switch (provider) {
            case "stage": return "stats";
            case "bq": return "effects";
            case "ftbquests": return "snapshot";
            default: return "search";
        }
    }

    private static String flagValue() {
        io.github.junjun1z.whathitme.core.config.PackSettings.Value v = WhmConfig.settings().value("showDamageProperties");
        return v == null ? null : v.value;
    }

    /** Spec 8 state after a progress change: unlock message + command / switch free (met), or locked again */
    private void unlocked(String provider, boolean met) {
        String cmd = lockCmd(provider), msg = "WHMT-UNLOCK-" + provider;
        if (met) {
            t.waitFor(provider + ": unlock message in chat", () -> t.chatHas(msg), 300);
            t.waitFor(provider + ": /whm " + cmd + " unlocked, display switch on", () -> !WhmConfig.settings().commandLocked(cmd) && "true".equals(flagValue()), 300);
        } else {
            // the switch is "any" of the providers: another one can be met meanwhile (taskless BQ quests complete themselves)
            t.waitFor(provider + ": /whm " + cmd + " locked again", () -> WhmConfig.settings().commandLocked(cmd), 300);
        }
    }

    /** Pack settings with unlock conditions, one command per provider and a display switch for any of them */
    static String settingsJson(String stage, String bq, String ftb, String her) {
        StringBuilder r = new StringBuilder(" \"settings\": {\n");
        String[][] rows = {{"stage", "stage:" + stage}, {"bq", "bq:" + bq}, {"ftbquests", "ftbquests:" + ftb}, {"heracles", "heracles:" + her}};
        StringBuilder any = new StringBuilder();
        for (String[] row : rows) {
            r.append("  \"command.").append(lockCmd(row[0])).append("\": {\"if\": [\"").append(row[1]).append("\"], \"else\": {\"locked\": true}, \"message\": \"&aWHMT-UNLOCK-")
                .append(row[0]).append("\"},\n");
            any.append(any.length() == 0 ? "" : ", ").append('"').append(row[1]).append('"');
        }
        r.append("  \"showDamageProperties\": {\"any\": [").append(any).append("], \"value\": true, \"locked\": true, \"else\": {\"value\": false, \"locked\": true}}\n }");
        return r.toString();
    }

    private static Object field(Object o, String name) throws Exception {
        try {
            return o.getClass().getField(name).get(o);
        } catch (NoSuchFieldException e) {
            // 1902: private list with a getter
            Field f = o.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(o);
        }
    }

    /** ServerQuestFile.INSTANCE, or getInstance() since 2111.x */
    private static Object ftbFile(Class<?> c) throws Exception {
        try {
            return c.getField("INSTANCE").get(null);
        } catch (NoSuchFieldException e) {
            Object f = c.getMethod("getInstance").invoke(null);
            return f instanceof java.util.Optional ? ((java.util.Optional<?>) f).orElse(null) : f;
        }
    }

    /** The code string of the first FTB Quests quest ("" = none) */
    static String firstFtbQuest() {
        try {
            Class<?> modern = cls("dev.ftb.mods.ftbquests.quest.ServerQuestFile");
            if (modern != null) {
                Object file = ftbFile(modern);
                List<Object> qs = new ArrayList<>();
                if (!ftbForAll()) {
                    // 1.16.5 (1605.x): the generate command does not add its quests to the id map; getAllChapters() and their quests lists
                    file.getClass().getMethod("refreshIDMap").invoke(file);
                    for (Object ch : (List<?>) file.getClass().getMethod("getAllChapters").invoke(file)) {
                        for (Object q : (List<?>) field(ch, "quests")) return (String) q.getClass().getMethod("getCodeString").invoke(q);
                    }
                    return "";
                }
                // 1802 - 2004: the generate command does not add its quests to the id map either
                try {
                    file.getClass().getMethod("refreshIDMap").invoke(file);
                } catch (NoSuchMethodException ignored) {
                    // newer builds keep the map up to date
                }
                Method m = file.getClass().getMethod("forAllQuests", Consumer.class);
                m.invoke(file, (Consumer<Object>) qs::add);
                if (qs.isEmpty()) {
                    List<Object> ch = new ArrayList<>();
                    file.getClass().getMethod("forAllChapters", Consumer.class).invoke(file, (Consumer<Object>) ch::add);
                    return ch.isEmpty() ? "" : "no quests in " + ch.size() + " chapters";
                }
                return (String) qs.get(0).getClass().getMethod("getCodeString").invoke(qs.get(0));
            }
            Class<?> legacy = cls("com.feed_the_beast.ftbquests.quest.ServerQuestFile");
            if (legacy == null) return "";
            Object file = legacy.getField("INSTANCE").get(null);
            for (Object ch : (List<?>) field(file, "chapters")) {
                for (Object q : (List<?>) field(ch, "quests")) return (String) q.getClass().getMethod("getCodeString").invoke(q);
            }
        } catch (Throwable e) {
            return "error " + e;
        }
        return "";
    }

    /** FTB Quests 1.18+ (forAllQuests; generate_chapter from_entire_creative_list from 2101); 1.16.5 has neither */
    static boolean ftbForAll() {
        Class<?> c = cls("dev.ftb.mods.ftbquests.quest.ServerQuestFile");
        if (c == null) return false;
        for (Method m : c.getMethods()) if (m.getName().equals("forAllQuests")) return true;
        return false;
    }

    private static final String FTB_OLD = "com.feed_the_beast.ftbquests.quest.";

    /** FTB Quests 1.15.2 (1502.x): no generate command, change_progress only for the quest the player looks at */
    /** FTB Quests 26.x (pause_progression command is new there) */
    static boolean ftb26() {
        return cls("dev.ftb.mods.ftbquests.command.PauseProgressionCommand") != null;
    }

    boolean ftb1502() {
        return modern && cls(FTB_OLD + "ServerQuestFile") != null;
    }

    private static void newId(Object o, Object file) throws Exception {
        o.getClass().getField("id").set(o, file.getClass().getMethod("newID").invoke(file));
        o.getClass().getMethod("onCreated").invoke(o);
    }

    /** FTB Quests 1.15.2: a chapter with one quest and an empty item task, made by reflection; the quest code */
    static String createFtb1502Quest() {
        try {
            Object file = cls(FTB_OLD + "ServerQuestFile").getField("INSTANCE").get(null);
            Class<?> chapter = cls(FTB_OLD + "Chapter"), quest = cls(FTB_OLD + "Quest");
            Object ch = chapter.getConstructor(cls(FTB_OLD + "QuestFile")).newInstance(file);
            newId(ch, file);
            Object q = quest.getConstructor(chapter).newInstance(ch);
            newId(q, file);
            newId(cls(FTB_OLD + "task.ItemTask").getConstructor(quest).newInstance(q), file);
            file.getClass().getMethod("refreshIDMap").invoke(file);
            return (String) q.getClass().getMethod("getCodeString").invoke(q);
        } catch (Throwable e) {
            return "error " + e;
        }
    }

    /** FTB Quests 1.15.2: quest.changeProgress(file.getData(player), COMPLETE / RESET) */
    static String ftb1502Progress(java.util.UUID player, String code, boolean complete) {
        try {
            Object file = cls(FTB_OLD + "ServerQuestFile").getField("INSTANCE").get(null);
            Object id = file.getClass().getMethod("getID", Object.class).invoke(file, "#" + code);
            Object q = file.getClass().getMethod("get", int.class).invoke(file, id);
            Object data = file.getClass().getMethod("getData", java.util.UUID.class).invoke(file, player);
            Class<?> cp = cls(FTB_OLD + "ChangeProgress");
            for (Method m : q.getClass().getMethods()) {
                if (m.getName().equals("changeProgress") && m.getParameterCount() == 2) {
                    m.invoke(q, data, cp.getField(complete ? "COMPLETE" : "RESET").get(null));
                    return "ok";
                }
            }
            return "no changeProgress";
        } catch (Throwable e) {
            return "error " + e;
        }
    }

    /** Completes / resets the FTB Quests quest ftbId for the player */
    private void ftbProgress(boolean complete) {
        if (ftb1502()) {
            t.act(() -> t.info("ftb 1502 progress " + complete + ": " + ftb1502Progress(p.playerId(), ftbId, complete)));
            t.sleep(20);
            return;
        }
        String c = complete ? "complete " : "reset ";
        vanilla(() -> modern ? "/ftbquests change_progress @p " + c + ftbId : "/ftbquests change_progress " + c + legacyTeam(p.playerId()) + " " + ftbId, 40);
    }

    /** FTB Quests 1.12.2: the team id of the player (FTB Library creates one per player) */
    static String legacyTeam(java.util.UUID player) {
        try {
            Class<?> legacy = cls("com.feed_the_beast.ftbquests.quest.ServerQuestFile");
            Object file = legacy.getField("INSTANCE").get(null);
            Object data = file.getClass().getMethod("getData", java.util.UUID.class).invoke(file, player);
            return data == null ? "" : String.valueOf(data.getClass().getMethod("getTeamID").invoke(data));
        } catch (Throwable e) {
            return "";
        }
    }

    private static Class<?> cls(String n) {
        try {
            return Class.forName(n);
        } catch (Throwable e) {
            return null;
        }
    }

    /** Better Questing 4.x (1.20.1) */
    static boolean bqV4() {
        return cls("funwayguy.betterquesting.questing.quests.QuestDatabase") != null;
    }

    /** The GTNH fork of Better Questing (UUID quest ids) */
    static boolean bqUuids() {
        return cls("betterquesting.api2.storage.IUuidDatabase") != null;
    }

    /** The quest id as Better Questing's commands write it (GTNH: Base64 of the UUID) */
    static String bqCommandId() {
        if (!bqUuids()) return String.valueOf(BQ_ID);
        try {
            return (String) cls("betterquesting.api.utils.UuidConverter").getMethod("encodeUuid", java.util.UUID.class).invoke(null, BQ_UUID);
        } catch (Throwable e) {
            return "error " + e;
        }
    }

    /** Better Questing 1.2.114 (1.9): its reset command compares each entry with the UUID array, so nothing is removed */
    static String bqV1Reset(java.util.UUID player) {
        try {
            Class<?> v1 = cls("betterquesting.quests.QuestDatabase");
            if (v1 == null || cls("betterquesting.api.api.QuestingAPI") != null) return "-";
            Object q = v1.getMethod("getQuestByID", int.class).invoke(null, BQ_ID);
            if (!(Boolean) q.getClass().getMethod("isComplete", java.util.UUID.class).invoke(q, player)) return "done by the command";
            Field f = q.getClass().getDeclaredField("completeUsers");
            f.setAccessible(true);
            ((List<?>) f.get(q)).clear();
            return "command left the quest complete (1.2.114 bug), cleared by reflection";
        } catch (Throwable e) {
            return "error " + e;
        }
    }

    /** Creates Better Questing quest BQ_ID / BQ_UUID (no tasks) */
    static String createBqQuest() {
        if (bqUuids()) {
            try {
                Object db = Class.forName("betterquesting.api.api.QuestingAPI").getMethod("getAPI", Class.forName("betterquesting.api.api.ApiKey"))
                    .invoke(null, Class.forName("betterquesting.api.api.ApiReference").getField("QUEST_DB").get(null));
                if (((java.util.Map<?, ?>) db).get(BQ_UUID) != null) return "exists";
                db.getClass().getMethod("createNew", java.util.UUID.class).invoke(db, BQ_UUID);
                return "created " + BQ_UUID;
            } catch (Throwable e) {
                return "error " + e;
            }
        }
        try {
            Class<?> v1 = cls("betterquesting.quests.QuestDatabase");
            Class<?> v4 = cls("funwayguy.betterquesting.questing.quests.QuestDatabase");
            if (cls("betterquesting.api.api.QuestingAPI") == null && v1 != null) {
                // 1.x (1.8.9 / 1.9.4): static database
                Object q = v1.getMethod("GetOrRegisterQuest", int.class).invoke(null, BQ_ID);
                // a quest without tasks completes itself (1.2.114 right after a reset): require itself so it stays locked
                @SuppressWarnings("unchecked")
                List<Object> pre = (List<Object>) q.getClass().getField("preRequisites").get(q);
                if (!pre.contains(q)) pre.add(q);
                return "created v1 " + q;
            }
            if (cls("betterquesting.api.api.QuestingAPI") == null && v4 != null) {
                // 4.x (1.20.1): createNew(id) adds the quest
                // short id BQ_ID (shown by the quest book and used by the commands) inside a full id
                Object db = v4.getField("INSTANCE").get(null);
                if ((Integer) db.getClass().getMethod("getFullID", int.class).invoke(db, BQ_ID) >= 0) return "exists";
                Object full = db.getClass().getMethod("createFullID", int.class).invoke(db, BQ_ID);
                db.getClass().getMethod("createNew", int.class).invoke(db, full);
                return "created v4 full id " + full;
            }
            Class<?> api = Class.forName("betterquesting.api.api.QuestingAPI");
            Object key = Class.forName("betterquesting.api.api.ApiReference").getField("QUEST_DB").get(null);
            Object db = null;
            for (Method m : api.getMethods()) if (m.getName().equals("getAPI")) db = m.invoke(null, key);
            for (Method m : db.getClass().getMethods()) {
                if (m.getName().equals("getValue") && m.getParameterCount() == 1 && (m.getParameterTypes()[0] == int.class || m.getParameterTypes()[0] == Integer.class)
                    && m.invoke(db, BQ_ID) != null) return "exists";
            }
            for (Method m : db.getClass().getMethods()) {
                if (m.getName().equals("createNew") && m.getParameterCount() == 1 && m.getParameterTypes()[0] == int.class) {
                    m.invoke(db, BQ_ID);
                    return "created";
                }
            }
            // 2.x (1.11.2 / 1.12.1): createNew() then add(quest, id)
            Object q = db.getClass().getMethod("createNew").invoke(db);
            for (Method m : db.getClass().getMethods()) {
                if (m.getName().equals("add") && m.getParameterCount() == 2 && m.getParameterTypes()[1] == Integer.class) {
                    return "created v2 " + m.invoke(db, q, BQ_ID);
                }
            }
            return "no createNew";
        } catch (Throwable e) {
            return "error " + e;
        }
    }

    private static final String HER_ID = "whmt_quest";

    /** Heracles 0.0.x (1.20) has no complete / reset command (QuestProgress without reset()) */
    static boolean herOld() {
        Class<?> c = cls("earth.terrarium.heracles.common.handlers.progress.QuestProgress");
        if (c == null) return false;
        for (Method m : c.getMethods()) if (m.getName().equals("reset")) return false;
        return true;
    }

    /** Heracles 0.0.x: replaces the quest's progress with a complete / empty one by reflection */
    static String herOldProgress(java.util.UUID player, boolean complete) {
        try {
            Object sp = io.github.junjun1z.whathitme.core.server.ServerCore.port.player(player).nativePlayer();
            Class<?> h = cls("earth.terrarium.heracles.common.handlers.progress.QuestProgressHandler");
            Method get = null;
            for (Method m : h.getMethods()) {
                if (m.getName().equals("getProgress") && m.getParameterCount() == 2 && m.getParameterTypes()[1] == java.util.UUID.class
                    && java.lang.reflect.Modifier.isStatic(m.getModifiers())) get = m;
            }
            Object server = null;
            for (Method m : sp.getClass().getMethods()) {
                if (m.getParameterCount() == 0 && get.getParameterTypes()[0].isAssignableFrom(m.getReturnType()) && m.getReturnType() != Object.class) {
                    server = m.invoke(sp);
                    if (server != null) break;
                }
            }
            Object all = get.invoke(null, server, player);
            @SuppressWarnings("unchecked")
            java.util.Map<String, Object> map = (java.util.Map<String, Object>) all.getClass().getMethod("progress").invoke(all);
            Class<?> qp = cls("earth.terrarium.heracles.common.handlers.progress.QuestProgress");
            map.put(HER_ID, qp.getConstructor(boolean.class, java.util.Set.class, java.util.Map.class).newInstance(complete, new java.util.HashSet<>(), new java.util.HashMap<>()));
            return "ok";
        } catch (Throwable e) {
            return "error " + e;
        }
    }

    private void herProgress(boolean complete) {
        if (herOld()) {
            t.act(() -> t.info("heracles 0.0.x progress " + complete + ": " + herOldProgress(p.playerId(), complete)));
            t.sleep(20);
            return;
        }
        vanilla(() -> "/heracles " + (complete ? "complete " : "reset ") + HER_ID + " " + p.playerName(), 30);
    }

    private static java.util.List<String> sugg(String prefix) {
        return io.github.junjun1z.whathitme.core.rules.Conditions.suggestions(prefix, io.github.junjun1z.whathitme.core.server.ServerCore.port);
    }

    private static boolean listed(java.util.List<String> l, String id) {
        String want = id.startsWith("#") ? id.substring(1) : id;
        for (String v : l) if (v.split("	")[0].equalsIgnoreCase(want)) return true;
        return false;
    }

    /** Pack editor condition picker lists of the quest mods */
    private void suggestions() {
        t.act(() -> t.info("suggestions: stage " + sugg("stage").size() + " bq " + sugg("bq") + " ftbquests " + sugg("ftbquests").size() + " heracles " + sugg("heracles")
            + " first " + (sugg("ftbquests").isEmpty() ? "-" : sugg("ftbquests").get(0))));
        if (mod("betterquesting")) {
            t.check("Better Questing: the pack editor lists the quest id", () -> listed(sugg("bq"), bqUuids() ? BQ_UUID.toString() : String.valueOf(BQ_ID)),
                (Supplier<?>) () -> sugg("bq"));
        }
        if (mod("ftbquests")) {
            t.check("FTB Quests: the pack editor lists the quest id with a title", () -> listed(sugg("ftbquests"), ftbId) && sugg("ftbquests").size() > 1,
                (Supplier<?>) () -> ftbId + " " + sugg("ftbquests"));
        }
        if (mod("heracles")) {
            t.check("Heracles: the pack editor lists the quest id", () -> listed(sugg("heracles"), HER_ID), (Supplier<?>) () -> sugg("heracles"));
        }
        if (mod("gamestages")) {
            t.check("Game Stages: known stages listed without error", () -> {
                try {
                    // the file was written after the game started: load it again (Game Stages reads it at start)
                    try {
                        Class.forName("net.darkhax.gamestages.data.GameStageSaveHandler").getMethod("reloadKnownStages").invoke(null);
                    } catch (ReflectiveOperationException ignored) {
                        // 1.12.2: no known stages file
                    }
                    List<String> l = new io.github.junjun1z.whathitme.core.rules.mods.GameStagesProvider().suggestions();
                    // 1.14+ loads known_stages.json; 1.12.2 lists only stages registered at run time
                    return !VanillaCommands.of(p.mcVersion()).atLeast(1, 14, 0) || l.contains("whmt_stage");
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }, null);
        }
    }

    /** FTB Quests quest id of the server quest file written by the mp script (whm-tools/questmx/mpq.sh) */
    static final String MP_FTB_ID = "57484D5400000001";

    /**
     * Dedicated server with quest mods (mode mp-quests): the server pack (written by the mp script) has rules on stage:whmt_stage,
     * bq:9001, ftbquests:MP_FTB_ID and heracles:whmt_quest; the operator client changes the progress with the mods' commands and
     * checks /whm test, which the server answers from its rules.
     */
    void planMp() {
        t.waitFor("connected to the server", p::connected, 2400);
        t.waitFor("server has the mod", () -> ClientCore.serverHasMod, 400);
        t.waitFor("operator", () -> ClientCore.port.hasOpPermission(), 400);
        t.sleep(60);
        t.act(() -> t.info("mods: stage=" + mod("gamestages") + " bq=" + mod("betterquesting") + " ftbquests=" + mod("ftbquests") + " heracles=" + mod("heracles")));
        t.cmd("/whm reload", "reloaded", 80);
        t.check("server reload: no provider warnings for the installed mods", () -> !has("provider failed") && !has("is not installed") && !has("API"),
            (Supplier<?>) t::chatText);
        test("none sets anything here", "mp: nothing done yet: no rule", true);
        t.waitFor("mp: provider commands locked for this player", () -> (!mod("gamestages") || WhmConfig.settings().commandLocked("stats"))
            && (!mod("betterquesting") || WhmConfig.settings().commandLocked("effects")) && (!mod("ftbquests") || !modern || WhmConfig.settings().commandLocked("snapshot"))
            && (!mod("heracles") || WhmConfig.settings().commandLocked("search")) && "false".equals(flagValue()), 300);
        if (mod("gamestages")) {
            t.clearChat();
            vanilla(() -> "/gamestage add " + p.playerName() + " whmt_stage", 30);
            unlocked("stage", true);
            test("Name: WHMT-STAGE", "mp Game Stages: stage:whmt_stage (server rule)", true);
            vanilla(() -> "/gamestage remove " + p.playerName() + " whmt_stage", 30);
            unlocked("stage", false);
            test("WHMT-STAGE", "mp Game Stages: stage removed", false);
        }
        if (mod("betterquesting")) {
            t.clearChat();
            vanilla(() -> "/bq_admin complete " + BQ_ID + " " + p.playerName(), 40);
            t.act(() -> t.info("bq complete chat: " + t.chatText().replace('\n', '|')));
            unlocked("bq", true);
            test("Name: WHMT-BQ", "mp Better Questing: bq:9001 completed (server rule)", true);
            vanilla(() -> "/bq_admin reset " + BQ_ID + " " + p.playerName(), 40);
            unlocked("bq", false);
            test("WHMT-BQ", "mp Better Questing: quest reset", false);
        }
        if (mod("ftbquests") && modern) {
            t.clearChat();
            vanilla(() -> "/ftbquests change_progress @p complete " + MP_FTB_ID, 40);
            t.act(() -> t.info("change_progress chat: " + t.chatText().replace('\n', '|')));
            unlocked("ftbquests", true);
            test("Name: WHMT-FTBQ", "mp FTB Quests: ftbquests:<id> completed (server rule)", true);
            vanilla(() -> "/ftbquests change_progress @p reset " + MP_FTB_ID, 40);
            unlocked("ftbquests", false);
            test("WHMT-FTBQ", "mp FTB Quests: progress reset", false);
        }
        if (mod("heracles")) {
            t.clearChat();
            vanilla(() -> "/heracles complete " + HER_ID + " " + p.playerName(), 40);
            t.act(() -> t.info("heracles complete chat: " + t.chatText().replace('\n', '|')));
            unlocked("heracles", true);
            test("Name: WHMT-HER", "mp Heracles: heracles:<id> completed (server rule)", true);
            vanilla(() -> "/heracles reset " + HER_ID + " " + p.playerName(), 40);
            unlocked("heracles", false);
            test("WHMT-HER", "mp Heracles: quest reset", false);
        }
        t.sleep(40);
    }

    void plan() {
        File rules = new File(Platform.whmConfigDir(), "pack/testq/rules.json");
        // Game Stages 1.14+ reads its known stages from this file (the pack editor lists them)
        if (mod("gamestages")) t.act(() -> {
            try {
                File k = new File(Platform.configDir, "gamestages/known_stages.json");
                if (!k.exists()) {
                    k.getParentFile().mkdirs();
                    Files.write(k.toPath(), "[\"whmt_stage\"]".getBytes(StandardCharsets.UTF_8));
                }
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        // Heracles loads config/heracles/quests/*.json with the world; an empty object is a quest with defaults
        if (mod("heracles")) t.act(() -> {
            try {
                File q = new File(Platform.configDir, "heracles/quests/" + HER_ID + ".json");
                q.getParentFile().mkdirs();
                Files.write(q.toPath(), "{}".getBytes(StandardCharsets.UTF_8));
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        // the first client resource reload must finish first (FTB Quests 2001 Fabric: theme loaded there, NPE on sync otherwise)
        t.sleep(300);
        t.loadWorld("whm_quests");
        t.waitFor("server info received (server has the mod)", () -> ClientCore.serverHasMod, 400);
        t.srv(DevPort.Act.SETUP);
        t.sleep(40);
        t.act(() -> t.info("mods: stage=" + mod("gamestages") + " bq=" + mod("betterquesting") + " ftbquests=" + mod("ftbquests") + " heracles=" + mod("heracles")));
        // ---- FTB Quests: a chapter with quests, its first quest id
        if (mod("ftbquests")) {
            if (modern && ftbForAll()) {
                t.clearChat();
                if (ftb26()) {
                    // 26.1.2.x: the creative list chapter breaks its create_object_response packet (Byte data) and kicks the player
                    vanilla(() -> "/give @p minecraft:dirt 1", 20);
                    vanilla(() -> "/ftbquests generate_chapter from_player_inventory", 100);
                } else {
                    vanilla(() -> "/ftbquests generate_chapter from_entire_creative_list", 100);
                }
                // 1802 - 2004 still have the old command name
                t.act(() -> {
                    if (has("Incorrect argument") || has("Unknown")) {
                        t.info("send /ftbquests generate_chapter_with_all_items_in_game");
                        p.say("/ftbquests generate_chapter_with_all_items_in_game");
                    }
                });
                t.sleep(100);
            } else if (ftb1502()) {
                t.act(() -> t.info("ftb 1502 quest: " + createFtb1502Quest()));
            } else {
                vanilla(() -> "/ftbquests generate_chapter_with_all_items_in_game", 100);
            }
            t.act(() -> {
                ftbId = firstFtbQuest();
                t.info("ftb quest id: " + ftbId + " chat: " + t.chatText().replace('\n', '|'));
            });
            t.check("FTB Quests: a quest exists", () -> !ftbId.isEmpty() && !ftbId.startsWith("error"), (Supplier<?>) () -> ftbId);
            // generated quests can start completed (items already owned): start from a reset
            ftbProgress(false);
        }
        if (mod("betterquesting")) t.act(() -> t.info("bq quest: " + createBqQuest()));
        t.act(() -> {
            StringBuilder r = new StringBuilder("{\"rules\": [\n");
            String gen = SelfTest.id("generic");
            // FTB first: a taskless Better Questing quest can complete itself and would win the name otherwise
            r.append("{\"match\": \"").append(gen).append("\", \"if\": [\"ftbquests:").append(ftbId.isEmpty() ? "0" : ftbId).append("\"], \"then\": {\"name\": \"WHMT-FTBQ\"}},\n");
            r.append("{\"match\": \"").append(gen).append("\", \"if\": [\"stage:whmt_stage\"], \"then\": {\"name\": \"WHMT-STAGE\"}},\n");
            r.append("{\"match\": \"").append(gen).append("\", \"if\": [\"bq:").append(bqUuids() ? BQ_UUID.toString() : String.valueOf(BQ_ID)).append("\"], \"then\": {\"name\": \"WHMT-BQ\"}},\n");
            // GTNH: the Base64 form the quest book and commands show
            if (bqUuids()) r.append("{\"match\": \"").append(SelfTest.id("magic")).append("\", \"if\": [\"bq:").append(bqCommandId()).append("\"], \"then\": {\"name\": \"WHMT-BQ64\"}},\n");
            r.append("{\"match\": \"").append(gen).append("\", \"if\": [\"heracles:").append(HER_ID).append("\"], \"then\": {\"name\": \"WHMT-HER\"}}\n");
            r.append("],\n").append(settingsJson("whmt_stage", bqUuids() ? BQ_UUID.toString() : String.valueOf(BQ_ID), ftbId.isEmpty() ? "0" : ftbId, HER_ID)).append("}\n");
            try {
                rules.getParentFile().mkdirs();
                Files.write(rules.toPath(), r.toString().getBytes(StandardCharsets.UTF_8));
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        t.cmd("/whm reload", "reloaded", 60);
        t.act(() -> t.info("reload chat: " + t.chatText().replace('\n', '|')));
        t.check("no provider warnings for installed mods", () -> (!mod("gamestages") || !has("Game Stages is not installed")) && !has("provider failed")
            && (!mod("ftbquests") || !has("FTB Quests is not installed")) && (!mod("betterquesting") || !has("Better Questing is not installed")) && (!mod("heracles") || !has("Heracles API")),
            (Supplier<?>) t::chatText);
        if (mod("heracles")) herProgress(false);
        test("none sets anything here", "nothing done yet: no rule", true);
        t.waitFor("nothing done yet: provider commands locked, display switch off", () -> WhmConfig.settings().commandLocked("stats")
            && WhmConfig.settings().commandLocked("effects") && WhmConfig.settings().commandLocked("snapshot") && WhmConfig.settings().commandLocked("search")
            && "false".equals(flagValue()), 300);
        t.clearChat();
        t.cmd("/whm stats", "turned off by the modpack", 60);
        if (mod("gamestages")) {
            t.clearChat();
            vanilla(() -> "/gamestage add " + p.playerName() + " whmt_stage", 20);
            unlocked("stage", true);
            test("Name: WHMT-STAGE", "Game Stages: stage:whmt_stage", true);
            vanilla(() -> "/gamestage remove " + p.playerName() + " whmt_stage", 20);
            unlocked("stage", false);
            test("WHMT-STAGE", "Game Stages: stage removed", false);
        }
        if (mod("betterquesting")) {
            // a taskless quest may have completed itself meanwhile: start from a reset
            vanilla(() -> bqV4() ? "/bq_admin reset " + p.playerName() + " " + BQ_ID : "/bq_admin reset " + bqCommandId() + " " + p.playerName(), 30);
            t.act(() -> t.info("bq reset first: " + bqV1Reset(p.playerId())));
            // some versions complete a taskless quest again right after the reset: then there is no not met -> met change to see
            final boolean[] armed = {false};
            final int[] left = {300};
            t.then(() -> {
                if (WhmConfig.settings().commandLocked("effects")) {
                    armed[0] = true;
                    return true;
                }
                if (--left[0] > 0) return false;
                t.info("bq: the taskless quest completed itself again after the reset; unlock message not checked");
                return true;
            });
            t.clearChat();
            vanilla(() -> "/bq_admin complete " + bqCommandId() + " " + p.playerName(), 30);
            t.act(() -> t.info("bq complete chat: " + t.chatText().replace('\n', '|')));
            final int[] left2 = {300};
            t.then(() -> {
                boolean done = (!armed[0] || t.chatHas("WHMT-UNLOCK-bq")) && !WhmConfig.settings().commandLocked("effects");
                if (done || --left2[0] <= 0) {
                    t.ok("bq: unlock message (when the quest was locked) and /whm effects unlocked", done, t.chatText());
                    return true;
                }
                return false;
            });
            test("Name: WHMT-BQ", "Better Questing: bq:<id> completed", true);
            if (bqUuids()) {
                t.clearChat();
                t.act(() -> p.command("/whm test " + SelfTest.id("magic")));
                t.waitFor("/whm test magic", () -> has("Chat preview"), 80);
                t.check("Better Questing (GTNH): bq:<Base64 id> completed", () -> has("Name: WHMT-BQ64"), (Supplier<?>) () -> t.chatText());
            }
            // 4.x: players first
            vanilla(() -> bqV4() ? "/bq_admin reset " + p.playerName() + " " + BQ_ID : "/bq_admin reset " + bqCommandId() + " " + p.playerName(), 30);
            t.act(() -> t.info("bq reset: " + bqV1Reset(p.playerId())));
            test("WHMT-BQ", "Better Questing: quest reset", false);
        }
        if (mod("ftbquests")) {
            t.clearChat();
            ftbProgress(true);
            t.act(() -> t.info("change_progress chat: " + t.chatText().replace('\n', '|')));
            unlocked("ftbquests", true);
            test("Name: WHMT-FTBQ", "FTB Quests: ftbquests:<id> completed", true);
            ftbProgress(false);
            unlocked("ftbquests", false);
            test("WHMT-FTBQ", "FTB Quests: progress reset", false);
        }
        if (mod("heracles")) {
            t.clearChat();
            herProgress(true);
            t.act(() -> t.info("heracles complete chat: " + t.chatText().replace('\n', '|')));
            unlocked("heracles", true);
            test("Name: WHMT-HER", "Heracles: heracles:<id> completed", true);
            herProgress(false);
            unlocked("heracles", false);
            test("WHMT-HER", "Heracles: quest reset", false);
        }
        // after the checks: a Better Questing quest without tasks completes itself after a while
        suggestions();
        t.act(() -> {
            rules.delete();
            rules.getParentFile().delete();
        });
        t.cmd("/whm reload", "reloaded", 60);
        t.waitFor("rules gone", () -> WhmConfig.pack.rules.isEmpty(), 60);
    }
}
