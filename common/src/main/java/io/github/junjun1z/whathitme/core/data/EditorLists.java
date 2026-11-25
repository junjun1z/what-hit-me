package io.github.junjun1z.whathitme.core.data;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Kinds of mobs and items for the filters of the pack editor pickers. Versions report what the game knows (mob
 * category, boss tags, item classes); the vanilla lists below fill the gaps (neutral mobs cannot be told from the
 * registry, old versions have no categories).
 */
public final class EditorLists {

    public static final int MOB_BOSS = 1;
    public static final int MOB_HOSTILE = 2;
    public static final int MOB_NEUTRAL = 4;
    public static final int MOB_PASSIVE = 8;

    public static final int ITEM_WEAPON = 1;
    public static final int ITEM_ARMOR = 2;
    public static final int ITEM_TOOL = 4;
    public static final int ITEM_FOOD = 8;
    public static final int ITEM_BLOCK = 16;

    /** Filter names in the order of the bits */
    public static final String[] MOB_KINDS = {"boss", "hostile", "neutral", "passive"};
    public static final String[] ITEM_KINDS = {"weapon", "armor", "tool", "food", "block"};

    private static final Set<String> BOSS = set("wither", "ender_dragon", "elder_guardian", "warden");
    private static final Set<String> NEUTRAL = set("wolf", "enderman", "piglin", "zombified_piglin", "zombie_pigman", "bee", "iron_golem", "llama",
        "trader_llama", "panda", "polar_bear", "dolphin", "goat");
    private static final Set<String> HOSTILE = set("zombie", "skeleton", "creeper", "spider", "cave_spider", "witch", "slime", "magma_cube", "blaze",
        "ghast", "guardian", "elder_guardian", "shulker", "vex", "vindicator", "evoker", "evocation_illager", "vindication_illager", "illusion_illager",
        "illusioner", "pillager", "ravager", "phantom", "drowned", "husk", "stray", "wither_skeleton", "zoglin", "hoglin", "piglin_brute", "silverfish",
        "endermite", "zombie_villager", "giant", "breeze", "bogged", "creaking", "wither", "ender_dragon", "warden");
    private static final Set<String> PASSIVE = set("pig", "cow", "sheep", "chicken", "horse", "donkey", "mule", "rabbit", "cat", "ocelot", "parrot", "bat",
        "squid", "glow_squid", "cod", "salmon", "tropical_fish", "pufferfish", "turtle", "fox", "frog", "tadpole", "axolotl", "camel", "sniffer",
        "armadillo", "strider", "mooshroom", "villager", "wandering_trader", "allay", "snow_golem", "snowman", "skeleton_horse", "zombie_horse");

    private EditorLists() {}

    private static Set<String> set(String... s) {
        return new HashSet<>(Arrays.asList(s));
    }

    /** Kinds of a mob: what the game reported (0 = nothing) plus the vanilla lists */
    public static int mobKind(String id, int reported) {
        int k = reported;
        String path = id;
        int c = id.indexOf(':');
        boolean vanilla = c < 0 || id.startsWith("minecraft:");
        if (c >= 0) path = id.substring(c + 1);
        path = path.toLowerCase(Locale.ROOT);
        if (vanilla) {
            if (BOSS.contains(path)) k |= MOB_BOSS;
            if (NEUTRAL.contains(path)) k = (k & ~(MOB_HOSTILE | MOB_PASSIVE)) | MOB_NEUTRAL;
            else if ((k & (MOB_HOSTILE | MOB_PASSIVE)) == 0) {
                if (HOSTILE.contains(path)) k |= MOB_HOSTILE;
                else if (PASSIVE.contains(path)) k |= MOB_PASSIVE;
            }
        }
        if ((k & MOB_BOSS) != 0 && (k & MOB_PASSIVE) != 0) k &= ~MOB_PASSIVE;
        return k;
    }

    /** Item kinds guessed from the id (versions without item classes) */
    public static int itemKindFromId(String id) {
        String p = id.substring(id.indexOf(':') + 1).toLowerCase(Locale.ROOT);
        int k = 0;
        if (p.contains("sword") || p.endsWith("_bow") || p.equals("bow") || p.contains("crossbow") || p.contains("trident") || p.equals("mace")) k |= ITEM_WEAPON;
        if (p.endsWith("_axe") || p.equals("axe")) k |= ITEM_WEAPON | ITEM_TOOL;
        if (p.contains("pickaxe") || p.contains("shovel") || p.endsWith("_hoe") || p.equals("shears") || p.equals("fishing_rod")) k |= ITEM_TOOL;
        if (p.contains("helmet") || p.contains("chestplate") || p.contains("leggings") || p.contains("boots") || p.equals("shield") || p.equals("elytra")) k |= ITEM_ARMOR;
        return k;
    }

    /** "minecraft:the_nether" -&gt; "The Nether" */
    public static String prettyDim(String id) {
        String p = id.substring(id.indexOf(':') + 1).replace('_', ' ').replace('/', ' ');
        StringBuilder sb = new StringBuilder();
        for (String w : p.split(" ")) {
            if (w.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return sb.toString();
    }
}
