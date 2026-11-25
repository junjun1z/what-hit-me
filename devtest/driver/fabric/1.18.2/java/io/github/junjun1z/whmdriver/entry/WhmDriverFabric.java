package io.github.junjun1z.whmdriver.entry;

import java.io.File;

import io.github.junjun1z.whmdriver.DriverPlan;
import io.github.junjun1z.whmdriver.DriverPort;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.TextComponent;

/** Development only: the Fabric 1.18.2 part of the "client without What Hit Me?" driver ({@link DriverPlan}). */
public class WhmDriverFabric implements ClientModInitializer, DriverPort {

    private DriverPlan plan;

    @Override
    public void onInitializeClient() {
        String mode = DriverPlan.mode(FabricLoader.getInstance().getConfigDir().toFile());
        if (mode == null) return;
        if (FabricLoader.getInstance().isModLoaded("whathitme") && !mode.contains("oldmod")) {
            System.out.println("WHMDRIVER: What Hit Me? is installed here, this test needs a client without it");
            return;
        }
        plan = new DriverPlan(this, mode);
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            pollChat();
            plan.tick();
        });
    }

    /** Chat lines already seen (the chat keeps the newest line first) */
    private Object newest;

    /** Fabric API for 1.18.2 has no chat events: hands the chat lines added since the last tick to the plan */
    @SuppressWarnings("unchecked")
    private void pollChat() {
        if (mc().gui == null) return;
        java.util.List<net.minecraft.client.GuiMessage<net.minecraft.network.chat.Component>> all = null;
        for (java.lang.reflect.Field f : net.minecraft.client.gui.components.ChatComponent.class.getDeclaredFields()) {
            java.lang.reflect.Type t = f.getGenericType();
            if (!java.util.List.class.isAssignableFrom(f.getType()) || !(t instanceof java.lang.reflect.ParameterizedType)) continue;
            java.lang.reflect.Type el = ((java.lang.reflect.ParameterizedType) t).getActualTypeArguments()[0];
            if (el instanceof java.lang.reflect.ParameterizedType
                && ((java.lang.reflect.ParameterizedType) el).getActualTypeArguments()[0] == net.minecraft.network.chat.Component.class) {
                try {
                    f.setAccessible(true);
                    all = (java.util.List<net.minecraft.client.GuiMessage<net.minecraft.network.chat.Component>>) f.get(mc().gui.getChat());
                } catch (Exception ignored) {
                    // next field
                }
            }
        }
        if (all == null || all.isEmpty()) return;
        java.util.List<String> fresh = new java.util.ArrayList<>();
        for (net.minecraft.client.GuiMessage<net.minecraft.network.chat.Component> m : new java.util.ArrayList<>(all)) {
            if (m == newest) break;
            fresh.add(0, m.getMessage().getString());
        }
        newest = all.get(0);
        for (String s : fresh) plan.onChat(s);
    }

    private static Minecraft mc() {
        return Minecraft.getInstance();
    }

    @Override
    public String disconnectReason() {
        Object s = mc().screen;
        if (!(s instanceof net.minecraft.client.gui.screens.DisconnectedScreen)) return "";
        StringBuilder sb = new StringBuilder();
        for (java.lang.reflect.Field f : net.minecraft.client.gui.screens.DisconnectedScreen.class.getDeclaredFields()) {
            if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
            try {
                f.setAccessible(true);
                Object v = f.get(s);
                if (v instanceof net.minecraft.network.chat.Component) sb.append(((net.minecraft.network.chat.Component) v).getString()).append(' ');
            } catch (Throwable ignored) {
                // next field
            }
        }
        String r = sb.toString().trim();
        return r.isEmpty() ? "?" : r;
    }

    @Override
    public String mcVersion() {
        return net.minecraft.SharedConstants.getCurrentVersion().getName();
    }

    @Override
    public File gameDir() {
        return mc().gameDirectory;
    }

    @Override
    public boolean connected() {
        return mc().player != null && mc().getConnection() != null;
    }

    @Override
    public boolean deathScreen() {
        return mc().screen instanceof DeathScreen;
    }

    @Override
    public void respawn() {
        mc().player.respawn();
        mc().setScreen(null);
    }

    @Override
    public void say(String text) {
        Screen s = new Screen(TextComponent.EMPTY) {};
        s.init(mc(), 320, 240);
        s.sendMessage(text, false);
    }

    @Override
    public void quit() {
        mc().stop();
    }
}
