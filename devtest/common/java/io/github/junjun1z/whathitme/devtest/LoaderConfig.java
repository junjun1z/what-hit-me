package io.github.junjun1z.whathitme.devtest;

import java.lang.reflect.Method;
import java.util.Optional;

/**
 * Builds the screen the loader's config button would open, through the loader's own lookup (reflection, so one class
 * serves every version): Forge / NeoForge mod list extension points, Mod Menu, old Forge gui factories.
 */
final class LoaderConfig {

    private LoaderConfig() {}

    /** {screen or null, how it was found / why not} */
    static Object[] build(Object mc, Object parent) {
        StringBuilder why = new StringBuilder();
        // Mod Menu (Fabric)
        for (String c : new String[] {"com.terraformersmc.modmenu.ModMenu", "io.github.prospector.modmenu.ModMenu"}) {
            try {
                Class<?> mm = Class.forName(c);
                for (Method m : mm.getMethods()) {
                    if (m.getName().equals("getConfigScreen") && m.getParameterCount() == 2) return new Object[] {m.invoke(null, "whathitme", parent), "Mod Menu"};
                }
            } catch (ClassNotFoundException e) {
                // next
            } catch (Throwable t) {
                return new Object[] {null, "Mod Menu error: " + t};
            }
        }
        // Forge / NeoForge 1.14+: extension point of the mod container
        for (String ml : new String[] {"net.minecraftforge.fml.ModList", "net.neoforged.fml.ModList"}) {
            try {
                Class<?> mlc = Class.forName(ml);
                // Forge 26.x: static ModList methods (no get())
                Object list = null;
                try {
                    list = mlc.getMethod("get").invoke(null);
                } catch (NoSuchMethodException e) {
                    // static
                }
                Object cont = ((Optional<?>) mlc.getMethod("getModContainerById", String.class).invoke(list, "whathitme")).orElse(null);
                if (cont == null) return new Object[] {null, "no mod container"};
                for (String ext : new String[] {"net.neoforged.neoforge.client.gui.IConfigScreenFactory", "net.neoforged.neoforge.client.ConfigScreenHandler$ConfigScreenFactory",
                    "net.minecraftforge.client.ConfigScreenHandler$ConfigScreenFactory", "net.minecraftforge.client.ConfigGuiHandler$ConfigGuiFactory",
                    "net.minecraftforge.fmlclient.ConfigGuiHandler$ConfigGuiFactory", "net.minecraftforge.fml.ExtensionPoint"}) {
                    Class<?> ec;
                    try {
                        ec = Class.forName(ext);
                    } catch (ClassNotFoundException e) {
                        continue;
                    }
                    Object screen = fromExtension(cont, ec, mc, parent, why);
                    if (screen != null) return new Object[] {screen, ec.getSimpleName()};
                }
                return new Object[] {null, "no config extension " + why};
            } catch (ClassNotFoundException e) {
                // next
            } catch (Throwable t) {
                return new Object[] {null, "mod list error: " + t};
            }
        }
        // Forge 1.7.10 - 1.12.2: IModGuiFactory of the mod
        for (String pkg : new String[] {"net.minecraftforge.fml", "cpw.mods.fml"}) {
            try {
                Class<?> loader = Class.forName(pkg + ".common.Loader");
                Object inst = loader.getMethod("instance").invoke(null);
                Object cont = ((java.util.Map<?, ?>) loader.getMethod("getIndexedModList").invoke(inst)).get("whathitme");
                Class<?> h = Class.forName(pkg + ".client.FMLClientHandler");
                Object hi = h.getMethod("instance").invoke(null);
                Object factory = h.getMethod("getGuiFactoryFor", Class.forName(pkg + ".common.ModContainer")).invoke(hi, cont);
                if (factory == null) return new Object[] {null, "no gui factory"};
                for (Method m : factory.getClass().getMethods()) {
                    if (m.getName().equals("createConfigGui") && m.getParameterCount() == 1) {
                        Object s = m.invoke(factory, parent);
                        if (s != null) return new Object[] {s, "IModGuiFactory.createConfigGui"};
                    }
                }
                Class<?> main = (Class<?>) factory.getClass().getMethod("mainConfigGuiClass").invoke(factory);
                if (main == null) return new Object[] {null, "no config gui class"};
                Class<?> gs = Class.forName("net.minecraft.client.gui.GuiScreen");
                return new Object[] {main.getConstructor(gs).newInstance(parent), "IModGuiFactory.mainConfigGuiClass"};
            } catch (ClassNotFoundException e) {
                // next
            } catch (Throwable t) {
                return new Object[] {null, "gui factory error: " + t};
            }
        }
        return new Object[] {null, "Mod Menu not installed / no loader config entry"};
    }

    private static Object fromExtension(Object cont, Class<?> ec, Object mc, Object parent, StringBuilder why) {
        try {
            Object ext = null;
            // Forge 1.14.4 - 1.16.5: the key is the ExtensionPoint.CONFIGGUIFACTORY instance, not a class
            Object key = ec;
            try {
                key = ec.getField("CONFIGGUIFACTORY").get(null);
            } catch (NoSuchFieldException e) {
                // class key
            }
            for (Method m : cont.getClass().getMethods()) {
                if (m.getName().equals("getCustomExtension") && m.getParameterCount() == 1 && m.getParameterTypes()[0].isInstance(key)) {
                    Object o = m.invoke(cont, key);
                    ext = o instanceof Optional ? ((Optional<?>) o).orElse(null) : o;
                }
            }
            if (ext == null) return null;
            // Supplier<BiFunction<Minecraft, Screen, Screen>> (Forge 1.14.4 - 1.16.5)
            if (ext instanceof java.util.function.Supplier && !(ext instanceof java.util.function.BiFunction)) ext = ((java.util.function.Supplier<?>) ext).get();
            if (ext instanceof java.util.function.BiFunction) {
                @SuppressWarnings("unchecked")
                java.util.function.BiFunction<Object, Object, Object> f = (java.util.function.BiFunction<Object, Object, Object>) ext;
                return f.apply(mc, parent);
            }
            // record with a function (Forge ConfigScreenFactory / ConfigGuiFactory)
            for (Method m : ext.getClass().getMethods()) {
                if (m.getParameterCount() == 0 && java.util.function.BiFunction.class.isAssignableFrom(m.getReturnType())) {
                    @SuppressWarnings("unchecked")
                    java.util.function.BiFunction<Object, Object, Object> f = (java.util.function.BiFunction<Object, Object, Object>) m.invoke(ext);
                    return f.apply(mc, parent);
                }
            }
            // NeoForge IConfigScreenFactory: createScreen(ModContainer | Minecraft, Screen)
            for (Method m : ext.getClass().getMethods()) {
                if (!m.getName().equals("createScreen") || m.getParameterCount() != 2) continue;
                Object first = m.getParameterTypes()[0].isInstance(cont) ? cont : mc;
                if (!m.getParameterTypes()[0].isInstance(first)) continue;
                m.setAccessible(true);
                return m.invoke(ext, first, parent);
            }
            why.append(ext.getClass().getName()).append(' ');
        } catch (Throwable t) {
            why.append(t).append(' ');
        }
        return null;
    }
}
