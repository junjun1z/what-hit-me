package io.github.junjun1z.whathitme.mc;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.junjun1z.whathitme.core.Platform;
import io.github.junjun1z.whathitme.core.data.DamageIdScanner;
import io.github.junjun1z.whathitme.core.data.Entry;
import io.github.junjun1z.whathitme.core.data.Registries;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.ModContainer;
import net.minecraftforge.fml.common.registry.EntityEntry;
import net.minecraftforge.fml.common.registry.ForgeRegistries;

/** Forge 1.12 registries (entities, potions) and active effects. */
public final class Registries112 implements Registries {

    // registries are iterated directly: IForgeRegistry.getValuesCollection() does not exist in Forge for 1.12 / 1.12.1
    public static final Registries112 INSTANCE = new Registries112();

    /** Damage type names of vanilla 1.12 (melee "mob" / "player" excluded) */
    private static final List<String> VANILLA = Arrays.asList("inFire", "lightningBolt", "onFire", "lava", "hotFloor", "inWall", "cramming", "drown",
        "starve", "cactus", "fall", "flyIntoWall", "outOfWorld", "generic", "magic", "wither", "anvil", "fallingBlock", "dragonBreath", "fireworks",
        "arrow", "thrown", "indirectMagic", "thorns", "explosion", "explosion.player", "fireball", "sweeping");

    private Registries112() {}

    @SuppressWarnings("deprecation")
    private static String tr(String key) {
        if (key == null || key.isEmpty()) return "";
        return net.minecraft.util.text.translation.I18n.translateToLocal(key);
    }

    @Override
    public String translate(String key) {
        return tr(key);
    }

    @Override
    public List<Entry> mobs() {
        List<Entry> out = new ArrayList<>();
        for (EntityEntry e : ForgeRegistries.ENTITIES) {
            ResourceLocation id = e.getRegistryName();
            if (id == null) continue;
            String key = "entity." + e.getName() + ".name";
            String name = tr(key);
            out.add(new Entry(Entry.MOB, id.toString(), name.equals(key) ? e.getName() : name, key, id.getNamespace(), Platform.modName(id.getNamespace()), 0, 0,
                0, 0, false, ""));
        }
        return out;
    }

    @Override
    public List<Entry> effects() {
        List<Entry> out = new ArrayList<>();
        for (Potion p : ForgeRegistries.POTIONS) {
            ResourceLocation id = p.getRegistryName();
            if (id == null) continue;
            String key = p.getName();
            out.add(new Entry(Entry.EFFECT, id.toString(), tr(key), key, id.getNamespace(), Platform.modName(id.getNamespace()), p.isBadEffect() ? 1 : 0, 0, 0, 0,
                false, ""));
        }
        return out;
    }

    @Override
    public List<String> livingEntityIds() {
        List<String> out = new ArrayList<>();
        for (EntityEntry ee : ForgeRegistries.ENTITIES) {
            if (ee.getRegistryName() == null || ee.getEntityClass() == null) continue;
            if (EntityLivingBase.class.isAssignableFrom(ee.getEntityClass())) out.add(ee.getRegistryName().toString());
        }
        return out;
    }

    @Override
    public List<String> vanillaDamageIds() {
        List<String> out = new ArrayList<>();
        for (String t : VANILLA) out.add("minecraft:" + t);
        return out;
    }

    /** Every static DamageSource field of DamageSource (vanilla) with its exact properties, plus the other vanilla type names */
    @Override
    public List<Entry> damageTypeEntries() {
        List<Entry> out = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (java.lang.reflect.Field f : net.minecraft.util.DamageSource.class.getDeclaredFields()) {
            try {
                if (!java.lang.reflect.Modifier.isStatic(f.getModifiers()) || f.getType() != net.minecraft.util.DamageSource.class) continue;
                f.setAccessible(true);
                net.minecraft.util.DamageSource src = (net.minecraft.util.DamageSource) f.get(null);
                if (src == null) continue;
                String type = src.getDamageType();
                String id = Facts.TYPES.typeId(type, src.getClass(), true);
                if (!seen.add(id)) continue;
                int c = id.indexOf(':');
                String mod = c > 0 ? id.substring(0, c) : "minecraft";
                out.add(new Entry(Entry.DAMAGE, id, type, "", mod, Platform.modName(mod), Facts.sourceFlags(src), 0, 0, 0, false, ""));
            } catch (Throwable ignored) {
                // skip odd fields
            }
        }
        for (Entry e : Registries.super.damageTypeEntries()) if (seen.add(e.id)) out.add(e);
        return out;
    }

    /** DamageSource and its vanilla subclasses as mods reference them, and every mod file */
    @Override
    public DamageIdScanner.Input scanInput() {
        List<String> base = new ArrayList<>();
        for (Class<?> c : new Class<?>[] {net.minecraft.util.DamageSource.class, net.minecraft.util.EntityDamageSource.class,
            net.minecraft.util.EntityDamageSourceIndirect.class}) base.add(c.getName().replace('.', '/'));
        Map<File, String> files = new LinkedHashMap<>();
        for (ModContainer mc : Loader.instance().getActiveModList()) {
            String id = mc.getModId();
            if ("minecraft".equals(id) || "mcp".equals(id) || "FML".equals(id) || "forge".equals(id) || Platform.MODID.equals(id)) continue;
            File f = mc.getSource();
            if (f == null || !f.exists()) continue;
            try {
                files.putIfAbsent(f.getCanonicalFile(), id);
            } catch (Exception ignored) {
                // skip
            }
        }
        return new DamageIdScanner.Input(base, files, Loader.instance().getIndexedModList().keySet(), DamageIdScanner.OLD_FORGE_SETTERS);
    }

    /** Active potion effects of an entity */
    public static List<Entry> effects(EntityLivingBase entity) {
        List<Entry> out = new ArrayList<>();
        Collection<PotionEffect> list = entity.getActivePotionEffects();
        for (PotionEffect pe : list) {
            Potion p = pe.getPotion();
            ResourceLocation id = p.getRegistryName();
            String mod = id == null ? "minecraft" : id.getNamespace();
            boolean milk = false;
            StringBuilder cur = new StringBuilder();
            try {
                for (ItemStack s : pe.getCurativeItems()) {
                    if (s.isEmpty()) continue;
                    if (s.getItem() == net.minecraft.init.Items.MILK_BUCKET) milk = true;
                    if (cur.length() > 0) cur.append(", ");
                    cur.append(s.getDisplayName());
                }
            } catch (Throwable ignored) {
                // a mod returning odd curative items
            }
            out.add(new Entry(Entry.ACTIVE_EFFECT, id == null ? p.getName() : id.toString(), tr(p.getName()), p.getName(), mod, Platform.modName(mod),
                p.isBadEffect() ? 1 : 0, 0, pe.getAmplifier(), pe.getDuration(), milk, cur.toString()));
        }
        return out;
    }

    /** 2.0: every registered item with its kinds (pack editor item picker) */
    @Override
    public List<Entry> items() {
        List<Entry> out = new ArrayList<>();
        for (net.minecraft.item.Item it : ForgeRegistries.ITEMS) {
            try {
                ResourceLocation id = it.getRegistryName();
                if (id == null) continue;
                String name;
                try {
                    name = it.getItemStackDisplayName(new ItemStack(it));
                } catch (Throwable t) {
                    name = id.getPath();
                }
                out.add(new Entry(Entry.ITEM, id.toString(), name, "", id.getNamespace(), Platform.modName(id.getNamespace()), itemKind(it, id.toString()), 0, 0, 0, false, ""));
            } catch (Throwable ignored) {
                // skip odd items
            }
        }
        return out;
    }

    private static int itemKind(net.minecraft.item.Item it, String id) {
        int k = io.github.junjun1z.whathitme.core.data.EditorLists.itemKindFromId(id);
        if (it instanceof net.minecraft.item.ItemSword || it instanceof net.minecraft.item.ItemBow) k |= io.github.junjun1z.whathitme.core.data.EditorLists.ITEM_WEAPON;
        if (it instanceof net.minecraft.item.ItemAxe) k |= io.github.junjun1z.whathitme.core.data.EditorLists.ITEM_WEAPON;
        if (it instanceof net.minecraft.item.ItemTool || it instanceof net.minecraft.item.ItemHoe || it instanceof net.minecraft.item.ItemShears
            || it instanceof net.minecraft.item.ItemFishingRod) k |= io.github.junjun1z.whathitme.core.data.EditorLists.ITEM_TOOL;
        if (it instanceof net.minecraft.item.ItemArmor || it instanceof net.minecraft.item.ItemShield || it instanceof net.minecraft.item.ItemElytra) {
            k |= io.github.junjun1z.whathitme.core.data.EditorLists.ITEM_ARMOR;
        }
        if (it instanceof net.minecraft.item.ItemFood) k |= io.github.junjun1z.whathitme.core.data.EditorLists.ITEM_FOOD;
        if (it instanceof net.minecraft.item.ItemBlock) k |= io.github.junjun1z.whathitme.core.data.EditorLists.ITEM_BLOCK;
        return k;
    }

    /** 2.0: hostile (IMob), passive (other IAnimals), bosses (wither / dragon classes) */
    @Override
    public Map<String, Integer> mobKinds() {
        Map<String, Integer> out = new java.util.HashMap<>();
        for (EntityEntry e : ForgeRegistries.ENTITIES) {
            ResourceLocation id = e.getRegistryName();
            if (id == null) continue;
            int k = 0;
            try {
                Class<?> c = e.getEntityClass();
                if (net.minecraft.entity.monster.IMob.class.isAssignableFrom(c)) k |= io.github.junjun1z.whathitme.core.data.EditorLists.MOB_HOSTILE;
                else if (net.minecraft.entity.passive.IAnimals.class.isAssignableFrom(c)) k |= io.github.junjun1z.whathitme.core.data.EditorLists.MOB_PASSIVE;
                if (net.minecraft.entity.boss.EntityWither.class.isAssignableFrom(c) || net.minecraft.entity.boss.EntityDragon.class.isAssignableFrom(c)) {
                    k |= io.github.junjun1z.whathitme.core.data.EditorLists.MOB_BOSS;
                }
            } catch (Throwable ignored) {
                // class not loadable
            }
            out.put(id.toString(), k);
        }
        return out;
    }
}
