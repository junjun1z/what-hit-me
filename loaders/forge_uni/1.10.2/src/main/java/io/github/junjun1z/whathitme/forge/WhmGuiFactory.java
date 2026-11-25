package io.github.junjun1z.whathitme.forge;

import java.util.Set;

import io.github.junjun1z.whathitme.core.client.ConfigEditor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraftforge.fml.client.IModGuiFactory;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/** The "Config" button of the Mods list: the core settings screen ({@link ConfigEditor}), same as /whm config. */
@SideOnly(Side.CLIENT)
public final class WhmGuiFactory implements IModGuiFactory {

    @Override
    public void initialize(Minecraft minecraftInstance) {}

    /** The settings screen in the screen host (Forge creates it through its GuiScreen parent constructor) */
    public static final class Screen extends GuiTemplateEditor {

        public Screen(GuiScreen parent) {
            super(parent, new ConfigEditor());
        }

        /** The hosted settings screen */
        public ConfigEditor config() {
            return (ConfigEditor) screen;
        }
    }

    @Override
    public Class<? extends GuiScreen> mainConfigGuiClass() {
        return Screen.class;
    }

    @Override
    public Set<RuntimeOptionCategoryElement> runtimeGuiCategories() {
        return null;
    }

    @Override
    public RuntimeOptionGuiHandler getHandlerFor(RuntimeOptionCategoryElement element) {
        return null;
    }
}
