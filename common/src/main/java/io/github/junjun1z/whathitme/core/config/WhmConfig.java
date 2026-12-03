package io.github.junjun1z.whathitme.core.config;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.regex.Pattern;

import io.github.junjun1z.whathitme.core.Platform;
import io.github.junjun1z.whathitme.core.data.Json;

/**
 * Two configuration files in config/whathitme/: whathitme-common.cfg (modpack / server limits) and whathitme-client.cfg
 * (personal). A display element is shown only when it is enabled in both. Every key, default, range and comment is
 * declared here; the storage is a {@link ConfigBackend}.
 */
public final class WhmConfig {

    /** Which file(s) a display switch lives in */
    public enum Scope { BOTH, COMMON, CLIENT }

    /** Display switches. The ordinal is the bit sent to clients: never reorder, only append. */
    public enum Flag {
        DEATH_SCREEN_PANEL("enableDeathScreenPanel", "Show the damage recap panel on the death screen."),
        RESPAWN_CHAT_SUMMARY("enableRespawnChatSummary", "Show the death summary in chat after respawning (/whm togglechat)."),
        TOTEM_CHAT_ALERT("enableTotemChatAlert", "Show a chat alert with a details link when a Totem of Undying saves you."),
        HEAVY_HIT_SNAPSHOT("enableHeavyHitSnapshot", "Save a snapshot and alert when one hit takes heavyHitThreshold of your max health."),
        TIMESTAMP("showTimestamp", "How long ago the damage happened."),
        DAMAGE_AMOUNT("showDamageAmount", "Final damage amount."),
        MITIGATION_DETAILS("showMitigationDetails", "Damage before armor, mitigation % and absorption (yellow hearts) used."),
        HIT_COUNT("showSmartMergeHitCount", "Hit counter of merged repeated damage (x12 hits)."),
        SOURCE_MOD_NAME("showSourceModName", "Name of the mod that added the damage or the attacker."),
        DAMAGE_PROPERTIES("showDamageProperties", "Properties such as Fire, Magic, Bypasses Armor."),
        INTERNAL_DAMAGE_ID("showInternalDamageId", "Internal damage id in the hover text."),
        ATTACKER_NAME("showAttackerName", "Attacker name."),
        ATTACKER_WEAPON("showAttackerWeapon", "Attacker weapon and its enchantments."),
        ATTACKER_DISTANCE("showAttackerDistance", "Distance to the attacker."),
        ATTACKER_INVISIBILITY("showAttackerInvisibility", "Badge when the attacker was invisible."),
        ENTITY_OWNER("showEntityOwner", "Owner of turrets, pets, summons and projectiles."),
        /** showHintsAndTips (both files) up to 1.1; in the common file its bit is enableAutoHints || enableCustomHints */
        HINTS_AND_TIPS("showHints", "Show counter-measure tips (automatic tips and the modpack's rule tips).", Scope.CLIENT),
        ACTION_BUTTONS("showActionButtons", "Clickable [Copy ID], [Mute] and [Copy Recap] buttons."),
        TOGGLE_CHAT_NOTICE("showToggleChatNotice", "The '/whm togglechat' notice at the end of the summary."),
        AUTO_HINTS("enableAutoHints", "Automatic tips from the damage type and properties.", Scope.COMMON),
        CUSTOM_HINTS("enableCustomHints", "Tips written in rules (pack folder) and personal tips.", Scope.COMMON),
        MAX_HP_PERCENT("showMaxHpPercentage", "Damage as a percentage of max health, e.g. (30% Max HP)."),
        ENVIRONMENT("showEnvironmentContext", "For damage without an attacker: the block / fluid at your feet and body and the items in your hands."),
        REFLECTED_BADGE("showReflectedBadge", "[Reflected / Thorns] badge for thorns and damage reflected by an entity you just hit."),
        ARMOR_BREAK("showArmorBreakEvents", "Timeline line when an armor piece breaks."),
        EQUIPMENT_IN_COPY("includeEquipmentInCopy", "[Copy Recap] adds dimension, max health, armor and effects."),
        COORDS_IN_COPY("includeCoordsInCopy", "[Copy Recap] adds the death coordinates (needs includeEquipmentInCopy).");

        public final String key;
        public final String comment;
        public final Setting setting;
        public final Scope scope;

        Flag(String key, String comment) {
            this(key, comment, Scope.BOTH);
        }

        Flag(String key, String comment, Scope scope) {
            this.key = key;
            this.comment = comment;
            this.scope = scope;
            this.setting = Setting.bool(CAT_DISPLAY, key, true, comment);
        }

        public int bit() {
            return 1 << ordinal();
        }

        public static Flag byKey(String key) {
            for (Flag f : values()) if (f.key.equalsIgnoreCase(key)) return f;
            return null;
        }
    }

    /** Bits known by What Hit Me? 1.0 / 1.1 servers; clients treat newer bits of such servers as on */
    public static final int LEGACY_FLAGS = (1 << 19) - 1;

    public static final int ALL_FLAGS = (1 << Flag.values().length) - 1;

    public static final String CAT_DISPLAY = "display";
    public static final String CAT_FILTERS = "filters";
    public static final String CAT_TRACKING = "tracking";
    public static final String CAT_LAYOUT = "layout";

    public static final String[] ANCHORS = {"TOP_LEFT", "TOP_RIGHT", "BOTTOM_LEFT", "BOTTOM_RIGHT", "CENTER_LEFT", "CENTER_RIGHT"};

    public static final String COMMENT_DISPLAY = "Display switches. An element is shown only when it is true in BOTH whathitme-common.cfg and whathitme-client.cfg.";
    public static final String COMMENT_FILTERS = "What is recorded (whathitme-common.cfg) and your personal names, tips and ignored ids (whathitme-client.cfg). Names and tips for everyone are pack rules (config/whathitme/pack, /whm pack).";
    public static final String COMMENT_TRACKING = "Recording (server side, or the client when the server does not have the mod).";
    public static final String COMMENT_LAYOUT = "Death screen panel layout. Drag the panel header on the death screen to move it.";

    // ---- filters (both files)
    public static final Setting MIN_DAMAGE = Setting.decimal(CAT_FILTERS, "minDamageThreshold", 0.05f, 0f, 1000f, "Damage below this (health + absorption) is not recorded.");
    public static final Setting HEAVY_HIT = Setting.decimal(CAT_FILTERS, "heavyHitThreshold", 0.8f, 0.05f, 100f,
        "A single hit taking at least this part of your max health is a heavy hit (0.8 = 80%).");
    public static final Setting IGNORED = Setting.list(CAT_FILTERS, "ignoredDamageIds", "Personal: match keys to hide, also from totals and counts (wildcard * allowed), e.g. minecraft:cactus or mob:minecraft:* (personal mode, [Mute] button).");
    /** The ignore keys that can match something (trimmed; stray keys like "a" are left out) */
    public static List<String> validIgnores(String[] keys) {
        List<String> out = new ArrayList<>();
        for (String k : keys) {
            String t = k == null ? "" : k.trim();
            if (!t.isEmpty() && io.github.junjun1z.whathitme.core.data.MatchKey.invalid(t) == null && !out.contains(t)) out.add(t);
        }
        return out;
    }

    public static final Setting RENAME = Setting.list(CAT_FILTERS, "renameMap",
        "Personal display names, one per line: \"match key = Custom Name\" (personal mode). & or section sign color codes work; \"lang:your.translation.key\" is translated. Wildcards (*) are allowed.");
    public static final Setting HINT = Setting.list(CAT_FILTERS, "hintMap",
        "Personal tips, one per line: \"match key = Tip text\" or \"match key = lang:your.translation.key\" (personal mode). Example: \"mob:minecraft:creeper = Creepers hiss before exploding - sprint away!\"");
    // ---- tracking (common only)
    public static final Setting HISTORY_SIZE = Setting.integer(CAT_TRACKING, "historySize", 50, 5, 500, "Damage records kept per player (fixed-size ring buffer).");
    public static final Setting MERGE_WINDOW = Setting.decimal(CAT_TRACKING, "mergeWindowSeconds", 3.0f, 0f, 60f,
        "Repeated damage with the same id and source within this many seconds is merged into one line (0 = off).");
    public static final Setting SUMMARY_SECONDS = Setting.integer(CAT_TRACKING, "summarySeconds", 10, 1, 300, "Time window of the 'Last Xs Total' line.");
    public static final Setting RECAP_SECONDS = Setting.integer(CAT_TRACKING, "recapSeconds", 30, 1, 600, "Damage from this many seconds before death is kept in the death recap.");
    public static final Setting MAX_SNAPSHOTS = Setting.integer(CAT_TRACKING, "maxSnapshots", 5, 1, 50, "Totem / heavy-hit snapshots kept per player.");
    public static final Setting REQUIRE_CLIENT_MOD = Setting.bool(CAT_TRACKING, "requireClientMod", false,
        "Server: refuse players whose client does not have What Hit Me? (any version). Use it when progression rules hide information that the vanilla chat would show (Forge / NeoForge cannot change the vanilla death message for players without the mod).");
    // ---- layout (client only)
    public static final Setting ANCHOR = Setting.string(CAT_LAYOUT, "anchorPoint", "CENTER_LEFT", ANCHORS, "Death screen panel anchor.");
    public static final Setting OFFSET_X = Setting.integer(CAT_LAYOUT, "offsetX", 4, -4000, 4000, "Horizontal offset from the anchor (GUI pixels). Saved when you drag the panel.");
    public static final Setting OFFSET_Y = Setting.integer(CAT_LAYOUT, "offsetY", 0, -4000, 4000, "Vertical offset from the anchor (GUI pixels). Saved when you drag the panel.");
    public static final Setting SCALE = Setting.decimal(CAT_LAYOUT, "scale", 0.85f, 0.25f, 3f, "Panel scale.");
    public static final Setting OPACITY = Setting.decimal(CAT_LAYOUT, "backgroundOpacity", 0.75f, 0f, 1f, "Panel background opacity (0.0 - 1.0).");
    public static final Setting MAX_LINES = Setting.integer(CAT_LAYOUT, "maxVisibleLines", 8, 1, 40, "Damage lines visible at once (scroll with the mouse wheel for more).");
    public static final Setting MINIMIZED = Setting.bool(CAT_LAYOUT, "minimized", false, "Panel minimized with the [-] button.");
    public static final Setting CHAT_LINES = Setting.integer(CAT_LAYOUT, "chatHistoryLines", 15, 1, 100, "Lines shown by /whm history.");

    /** Settings that exist in both files */
    public abstract static class Base {
        public final ConfigBackend backend;
        public int mask = ALL_FLAGS;
        public float minDamageThreshold;
        public float heavyHitThreshold;
        public List<String> ignoredDamageIds = Collections.emptyList();
        public Map<String, String> renameMap = Collections.emptyMap();
        public Map<String, String> hintMap = Collections.emptyMap();

        Base(ConfigBackend backend) {
            this.backend = backend;
        }

        /** Does this file have the display switch? */
        public abstract boolean has(Flag f);

        /** "client" or "common" (list of keys the user set himself) */
        protected abstract String fileId();

        /** The pack settings this file follows (client: the server's when it has the mod) */
        protected PackSettings packSettings() {
            return WhmConfig.settings();
        }

        /** Locked by the pack this file follows */
        public boolean lockedByPack(String key) {
            return packSettings().isLocked(key);
        }

        /** Rows with unlock conditions are decided by the server for this file (the player cannot change them) */
        protected boolean followsProgress() {
            return false;
        }

        /** The personal lists (renameMap, hintMap, ignoredDamageIds) live in this file */
        protected boolean personalLists() {
            return false;
        }

        /** Every setting of this file */
        public List<Setting> settings() {
            List<Setting> out = new ArrayList<>();
            for (Flag f : Flag.values()) if (has(f)) out.add(f.setting);
            out.addAll(Arrays.asList(MIN_DAMAGE, HEAVY_HIT));
            if (personalLists()) out.addAll(Arrays.asList(IGNORED, RENAME, HINT));
            return out;
        }

        /**
         * The value in use: the pack value when the pack locks the setting, or when the pack sets a value and the user
         * did not choose one (the file still has the built-in default and the key was never set in game)
         */
        public String effective(Setting s) {
            return effective(s, packSettings());
        }

        /** {@link #effective(Setting)} with other pack settings (a player's settings with unlock conditions decided) */
        public String effective(Setting s, PackSettings ps) {
            String raw = backend.get(s);
            if (s.isList()) return raw;
            PackSettings.Value pv = ps.value(s.key);
            if (pv == null) return raw;
            if (pv.locked) {
                String v = pv.value == null ? s.def : normalize(s, pv.value);
                return v == null ? raw : v;
            }
            if (pv.value == null) return raw;
            String v = normalize(s, pv.value);
            if (v == null || Explicit.has(fileId(), s.key) || !same(s, raw, s.def)) return raw;
            return v;
        }

        /** The modpack's value of a setting for this file (built-in default when the pack sets none) */
        public String packDefault(Setting s) {
            PackSettings.Value pv = packSettings().value(s.key);
            String v = pv == null || pv.value == null ? null : normalize(s, pv.value);
            return v == null ? s.def : v;
        }

        /** The pack sets a value for this key (locked or as the default) */
        public boolean packHasValue(Setting s) {
            PackSettings.Value pv = packSettings().value(s.key);
            return pv != null && pv.value != null && normalize(s, pv.value) != null;
        }

        /** The user chose this value himself (set in game, or a hand edit away from the built-in default) */
        public boolean userChose(Setting s) {
            if (s.isList()) return false;
            return Explicit.has(fileId(), s.key) || !same(s, backend.get(s), s.def);
        }

        /** Row depends on the player's progress (TRUE met, FALSE not met, null = no conditions) */
        public Boolean progress(String key) {
            return packSettings().progress(key);
        }

        /** Drops the user's own value: the modpack default (or the built-in default) applies again; "locked" when locked */
        public synchronized String reset(String key) {
            Setting s = byKey().get(key);
            if (s == null || s.isList()) return "unknown";
            if (lockedByPack(s.key)) return "locked";
            backend.set(s, s.def);
            Explicit.remove(fileId(), s.key);
            backend.save();
            read();
            return null;
        }

        public final synchronized void load() {
            backend.load();
            read();
            if (backend.hasChanged()) backend.save();
        }

        protected static boolean bool(String v) {
            return Boolean.parseBoolean(v.trim());
        }

        protected static int integer(String v, Setting s) {
            try {
                return Integer.parseInt(v.trim());
            } catch (NumberFormatException e) {
                return Integer.parseInt(s.def);
            }
        }

        protected static float decimal(String v, Setting s) {
            try {
                return Float.parseFloat(v.trim());
            } catch (NumberFormatException e) {
                return Float.parseFloat(s.def);
            }
        }

        /** showHintsAndTips (1.0 / 1.1) became showHints / enableAutoHints / enableCustomHints */
        private void migrate() {
            String old = backend.raw(CAT_DISPLAY, "showHintsAndTips");
            if (old == null) return;
            if (!bool(old)) {
                for (Flag f : new Flag[] {Flag.HINTS_AND_TIPS, Flag.AUTO_HINTS, Flag.CUSTOM_HINTS}) if (has(f)) backend.set(f.setting, "false");
            }
            backend.remove(CAT_DISPLAY, "showHintsAndTips");
        }

        void read() {
            migrate();
            int m = 0;
            for (Flag f : Flag.values()) if (!has(f) || bool(effective(f.setting))) m |= f.bit();
            mask = m;
            backend.categoryComment(CAT_DISPLAY, COMMENT_DISPLAY);
            minDamageThreshold = decimal(effective(MIN_DAMAGE), MIN_DAMAGE);
            heavyHitThreshold = decimal(effective(HEAVY_HIT), HEAVY_HIT);
            backend.categoryComment(CAT_FILTERS, COMMENT_FILTERS);
            if (!personalLists()) return;
            ignoredDamageIds = Collections.unmodifiableList(validIgnores(backend.getList(IGNORED)));
            renameMap = parseMap(backend.getList(RENAME));
            hintMap = parseMap(backend.getList(HINT));
        }

        /** Applies the values again (the pack settings in use changed) */
        public final synchronized void reapply() {
            read();
        }

        public synchronized void save() {
            backend.save();
        }

        /** After an in-game config screen changed values: write the file and apply the values */
        public final synchronized void saveAndReload() {
            if (backend.hasChanged()) backend.save();
            read();
        }

        /** Adds or removes an id in ignoredDamageIds. @return true when it is ignored now */
        public synchronized boolean toggleIgnore(String id) {
            // keys that can never match (e.g. a stray "a") are dropped while the list is rewritten
            List<String> list = validIgnores(backend.getList(IGNORED));
            boolean now;
            if (list.remove(id)) {
                now = false;
            } else {
                list.add(id);
                now = true;
            }
            backend.setList(IGNORED, list.toArray(new String[0]));
            backend.save();
            read();
            return now;
        }

        /** Sets (or with an empty value removes) an entry of renameMap / hintMap */
        public synchronized void putMapEntry(String listKey, String id, String value) {
            Setting s = "renameMap".equals(listKey) ? RENAME : HINT;
            List<String> list = new ArrayList<>();
            for (String e : backend.getList(s)) {
                int eq = e.indexOf('=');
                if (eq >= 0 && e.substring(0, eq).trim().equals(id)) continue;
                list.add(e);
            }
            if (value != null && !value.trim().isEmpty()) list.add(id + " = " + value.trim());
            backend.setList(s, list.toArray(new String[0]));
            backend.save();
            read();
        }

        /** Stored lines of a list setting */
        public synchronized String[] list(Setting s) {
            return backend.getList(s);
        }

        /** Replaces a list setting, writes the file and applies it (pack editor, personal mode) */
        public synchronized void setList(Setting s, List<String> values) {
            backend.setList(s, values.toArray(new String[0]));
            backend.save();
            read();
        }

        /** Every setting by name, case-insensitive (for /whm config) */
        public Map<String, Setting> byKey() {
            Map<String, Setting> out = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            for (Setting s : settings()) out.put(s.key, s);
            return out;
        }

        public List<String> keys() {
            return new ArrayList<>(byKey().keySet());
        }

        /**
         * Changes one setting.
         *
         * @return null when done, "unknown" or "invalid" otherwise
         */
        public synchronized String set(String key, String value) {
            return set(key, value, true);
        }

        /** Like {@link #set(String, String)}; the pack editor (server operators) may change keys the pack locked for players */
        public synchronized String set(String key, String value, boolean checkLock) {
            Setting s = byKey().get(key);
            if (s == null) return "unknown";
            if (checkLock && followsProgress() && progress(s.key) != null) return "progress";
            if (checkLock && lockedByPack(s.key)) return "locked";
            if (s.type == Setting.Type.LIST) {
                backend.setList(s, value.isEmpty() ? new String[0] : value.split("\\s*,\\s*"));
            } else {
                String v = value;
                if (s.type == Setting.Type.BOOLEAN && v.trim().equalsIgnoreCase("toggle")) v = String.valueOf(!bool(effective(s)));
                String n = normalize(s, v);
                if (n == null) return "invalid";
                backend.set(s, n);
                Explicit.add(fileId(), s.key);
            }
            backend.save();
            read();
            return null;
        }

        /** Current value as text (lists joined with ", "), null for an unknown key */
        public synchronized String get(String key) {
            Setting s = byKey().get(key);
            if (s == null) return null;
            return s.isList() ? String.join(", ", backend.getList(s)) : effective(s);
        }

        /** Tab completion values for /whm config &lt;key&gt; */
        public List<String> values(String key) {
            Setting s = byKey().get(key);
            if (s == null) return Collections.emptyList();
            if (s.type == Setting.Type.BOOLEAN) return Arrays.asList("true", "false");
            if (s.valid != null && s.valid.length > 0) return Arrays.asList(s.valid);
            String v = s.isList() ? String.join(",", backend.getList(s)) : effective(s);
            return Collections.singletonList(v);
        }
    }

    public static final class Common extends Base {
        public int historySize;
        public float mergeWindowSeconds;
        public int summarySeconds;
        public int recapSeconds;
        public int maxSnapshots;
        public boolean requireClientMod;

        public Common(ConfigBackend b) {
            super(b);
        }

        @Override
        public boolean has(Flag f) {
            return f.scope != Scope.CLIENT;
        }

        @Override
        protected String fileId() {
            return "common";
        }

        /** The server's own file: always the local pack */
        @Override
        protected PackSettings packSettings() {
            return pack.settings;
        }

        @Override
        public List<Setting> settings() {
            List<Setting> out = super.settings();
            out.addAll(Arrays.asList(HISTORY_SIZE, MERGE_WINDOW, SUMMARY_SECONDS, RECAP_SECONDS, MAX_SNAPSHOTS, REQUIRE_CLIENT_MOD));
            return out;
        }

        @Override
        void read() {
            super.read();
            historySize = integer(effective(HISTORY_SIZE), HISTORY_SIZE);
            mergeWindowSeconds = decimal(effective(MERGE_WINDOW), MERGE_WINDOW);
            summarySeconds = integer(effective(SUMMARY_SECONDS), SUMMARY_SECONDS);
            recapSeconds = integer(effective(RECAP_SECONDS), RECAP_SECONDS);
            maxSnapshots = integer(effective(MAX_SNAPSHOTS), MAX_SNAPSHOTS);
            requireClientMod = bool(effective(REQUIRE_CLIENT_MOD));
            if ((mask & (Flag.AUTO_HINTS.bit() | Flag.CUSTOM_HINTS.bit())) == 0) mask &= ~Flag.HINTS_AND_TIPS.bit();
            backend.categoryComment(CAT_TRACKING, COMMENT_TRACKING);
        }
    }

    public static final class Client extends Base {
        public String anchorPoint;
        public int offsetX;
        public int offsetY;
        public float scale;
        public float backgroundOpacity;
        public int maxVisibleLines;
        public boolean minimized;
        public int chatHistoryLines;
        /** Personal templates (whathitme-client-templates.json) */
        public Map<String, io.github.junjun1z.whathitme.core.text.Template> templates = Collections.emptyMap();
        public List<String> templateWarnings = Collections.emptyList();

        public Client(ConfigBackend b) {
            super(b);
        }

        @Override
        public boolean has(Flag f) {
            return f.scope != Scope.COMMON;
        }

        @Override
        protected String fileId() {
            return "client";
        }

        @Override
        protected boolean personalLists() {
            return true;
        }

        @Override
        protected boolean followsProgress() {
            return true;
        }

        @Override
        public List<Setting> settings() {
            List<Setting> out = super.settings();
            out.addAll(Arrays.asList(ANCHOR, OFFSET_X, OFFSET_Y, SCALE, OPACITY, MAX_LINES, MINIMIZED, CHAT_LINES));
            return out;
        }

        @Override
        void read() {
            super.read();
            anchorPoint = effective(ANCHOR);
            offsetX = integer(effective(OFFSET_X), OFFSET_X);
            offsetY = integer(effective(OFFSET_Y), OFFSET_Y);
            scale = decimal(effective(SCALE), SCALE);
            backgroundOpacity = decimal(effective(OPACITY), OPACITY);
            maxVisibleLines = integer(effective(MAX_LINES), MAX_LINES);
            minimized = bool(effective(MINIMIZED));
            chatHistoryLines = integer(effective(CHAT_LINES), CHAT_LINES);
            List<String> warn = new ArrayList<>();
            templates = Collections.unmodifiableMap(Templates.loadPersonal(warn));
            templateWarnings = Collections.unmodifiableList(warn);

            backend.categoryComment(CAT_LAYOUT, COMMENT_LAYOUT);
        }

        /** The pack locks the panel position (offsetX or offsetY): the panel cannot be dragged */
        public boolean positionLocked() {
            return lockedByPack(OFFSET_X.key) || lockedByPack(OFFSET_Y.key);
        }

        /** The pack locks the minimized state: no [-] / [+] button */
        public boolean minimizedLocked() {
            return lockedByPack(MINIMIZED.key);
        }

        /** Saves the dragged position / minimized state; keys locked by the pack are never written */
        public synchronized void saveLayout(int x, int y, boolean min) {
            boolean pos = !positionLocked();
            boolean mini = !minimizedLocked();
            if (!pos && !mini) return;
            if (pos) {
                backend.set(OFFSET_X, String.valueOf(x));
                backend.set(OFFSET_Y, String.valueOf(y));
            }
            if (mini) backend.set(MINIMIZED, String.valueOf(min));
            backend.save();
            if (pos) {
                Explicit.add("client", OFFSET_X.key);
                Explicit.add("client", OFFSET_Y.key);
                offsetX = x;
                offsetY = y;
            }
            if (mini) {
                Explicit.add("client", MINIMIZED.key);
                minimized = min;
            }
        }
    }

    public static volatile Common common;
    /** config/whathitme/pack/ (merged), never null */
    public static volatile PackConfig pack = PackConfig.EMPTY;
    /** null on a dedicated server */
    public static volatile Client client;

    private WhmConfig() {}

    /**
     * Loads config/whathitme/whathitme-common.cfg (and whathitme-client.cfg on a client).
     *
     * @param backends creates the storage of one file ({@code CfgFile::new} except on 1.12.2)
     */
    public static void init(File configDir, boolean clientSide, Function<File, ConfigBackend> backends) {
        File dir = new File(configDir, "whathitme");
        if (!dir.isDirectory()) dir.mkdirs();
        pack = PackConfig.load(dir);
        Common c = new Common(backends.apply(new File(dir, "whathitme-common.cfg")));
        c.load();
        common = c;
        if (clientSide) {
            Client cl = new Client(backends.apply(new File(dir, "whathitme-client.cfg")));
            cl.load();
            client = cl;
        }
    }

    /** Re-reads whathitme-common.cfg and the pack folder */
    public static void reloadCommon() {
        pack = PackConfig.load(Platform.whmConfigDir());
        common.load();
    }

    /** Client: the settings of the server (it has the mod), null otherwise; the local pack is used then */
    public static volatile PackSettings remoteSettings;

    /** The pack settings in use: the server's on a client connected to a server with the mod, else the local pack's */
    public static PackSettings settings() {
        PackSettings r = remoteSettings;
        return r != null ? r : pack.settings;
    }

    /** A key locked by the modpack (setting key, "templates.&lt;output&gt;", "command.&lt;name&gt;", "personal.&lt;name&gt;") */
    public static boolean isLocked(String key) {
        return settings().isLocked(key);
    }

    /** A template variable switched off by the modpack: it renders empty everywhere */
    public static boolean variableOff(String name) {
        return settings().variableOff(name);
    }

    /** Every setting key a pack may set (both files, lists excluded) */
    public static java.util.Set<String> packSettingKeys() {
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        for (Setting s : allSettings()) out.add(s.key);
        return out;
    }

    /** Every non-list setting of both files */
    public static List<Setting> allSettings() {
        List<Setting> out = new ArrayList<>();
        for (Flag f : Flag.values()) out.add(f.setting);
        out.addAll(Arrays.asList(MIN_DAMAGE, HEAVY_HIT, HISTORY_SIZE, MERGE_WINDOW, SUMMARY_SECONDS, RECAP_SECONDS, MAX_SNAPSHOTS, REQUIRE_CLIENT_MOD,
            ANCHOR, OFFSET_X, OFFSET_Y, SCALE, OPACITY, MAX_LINES, MINIMIZED, CHAT_LINES));
        return out;
    }

    /** The setting of a key (either file), null = unknown */
    public static Setting setting(String key) {
        for (Setting s : allSettings()) if (s.key.equalsIgnoreCase(key)) return s;
        return null;
    }

    /** A value checked against the type / range of the setting (normalised text), null = invalid */
    public static String normalize(Setting s, String value) {
        String t = value == null ? "" : value.trim();
        switch (s.type) {
            case BOOLEAN: {
                String v = t.toLowerCase(Locale.ROOT);
                if (v.equals("on") || v.equals("yes")) v = "true";
                if (v.equals("off") || v.equals("no")) v = "false";
                return v.equals("true") || v.equals("false") ? v : null;
            }
            case INT:
                try {
                    double d = Double.parseDouble(t);
                    if (d != Math.rint(d) || d < s.min || d > s.max) return null;
                    return String.valueOf((int) d);
                } catch (NumberFormatException e) {
                    return null;
                }
            case FLOAT:
                try {
                    double d = Double.parseDouble(t);
                    return Double.isNaN(d) || d < s.min || d > s.max ? null : t;
                } catch (NumberFormatException e) {
                    return null;
                }
            case LIST:
                return value;
            default:
                if (s.valid != null && s.valid.length > 0) {
                    for (String x : s.valid) if (x.equalsIgnoreCase(t)) return x;
                    return null;
                }
                return value;
        }
    }

    /** Same value (numbers compared by value, text ignoring case) */
    public static boolean same(Setting s, String a, String b) {
        if (a == null || b == null) return a == b;
        if (s.type == Setting.Type.INT || s.type == Setting.Type.FLOAT) {
            try {
                return Double.parseDouble(a.trim()) == Double.parseDouble(b.trim());
            } catch (NumberFormatException e) {
                return a.trim().equals(b.trim());
            }
        }
        return a.trim().equalsIgnoreCase(b.trim());
    }

    /** The pack settings in use changed (client: the server's arrived or the connection ended) */
    public static void settingsChanged() {
        Client c = client;
        if (c != null) c.reapply();
    }

    /** Keys the user set in game (config/whathitme/.cache/changed-settings.json): pack defaults do not replace them */
    static final class Explicit {
        private static Map<String, java.util.Set<String>> keys;

        private Explicit() {}

        private static File file() {
            return new File(cacheDir(), "changed-settings.json");
        }

        private static Map<String, java.util.Set<String>> load() {
            if (keys != null) return keys;
            keys = new LinkedHashMap<>();
            try {
                File f = file();
                if (f.isFile()) {
                    Object root = Json.parse(new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8));
                    for (Map.Entry<String, Object> e : Json.obj(root).entrySet()) {
                        java.util.Set<String> s = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
                        for (Object o : Json.list(e.getValue())) s.add(String.valueOf(o));
                        keys.put(e.getKey(), s);
                    }
                }
            } catch (Exception e) {
                Platform.log.warn("Could not read the What Hit Me? changed-settings.json", e);
            }
            return keys;
        }

        static synchronized boolean has(String file, String key) {
            java.util.Set<String> s = load().get(file);
            return s != null && s.contains(key);
        }

        static synchronized void add(String file, String key) {
            java.util.Set<String> s = load().computeIfAbsent(file, k -> new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER));
            if (!s.add(key)) return;
            write();
        }

        static synchronized void remove(String file, String key) {
            java.util.Set<String> s = load().get(file);
            if (s == null || !s.remove(key)) return;
            write();
        }

        private static void write() {
            try {
                Map<String, Object> root = new LinkedHashMap<>();
                for (Map.Entry<String, java.util.Set<String>> e : keys.entrySet()) root.put(e.getKey(), new ArrayList<Object>(e.getValue()));
                java.nio.file.Files.write(file().toPath(), Json.write(root).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            } catch (Exception e) {
                Platform.log.warn("Could not write the What Hit Me? changed-settings.json", e);
            }
        }
    }

    /** config/whathitme/.cache/ */
    public static File cacheDir() {
        File d = new File(Platform.whmConfigDir(), ".cache");
        if (!d.isDirectory()) d.mkdirs();
        return d;
    }

    public static void reloadClient() {
        if (client != null) client.load();
    }

    public static Map<String, String> parseMap(String[] lines) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String s : lines) {
            int eq = s.indexOf('=');
            if (eq <= 0) continue;
            String k = s.substring(0, eq).trim();
            String v = s.substring(eq + 1).trim();
            if (!k.isEmpty() && !v.isEmpty()) out.put(k, v);
        }
        return Collections.unmodifiableMap(out);
    }

    public static Pattern glob(String g) {
        StringBuilder sb = new StringBuilder();
        for (char c : g.toCharArray()) {
            if (c == '*') sb.append(".*");
            else if (c == '?') sb.append('.');
            else sb.append(Pattern.quote(String.valueOf(c)));
        }
        return Pattern.compile(sb.toString(), Pattern.CASE_INSENSITIVE);
    }
}
