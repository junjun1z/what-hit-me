package io.github.junjun1z.whathitme.mc;

import io.github.junjun1z.whathitme.core.client.ConfigEditor;
import net.minecraft.client.gui.screens.Screen;

/** /whm config and the loader's config button: the core settings screen ({@link ConfigEditor}) in the screen host */
public final class ConfigScreen1194 extends TemplateEditorScreen1194 {

    public ConfigScreen1194(Screen parent) {
        super(parent, new ConfigEditor());
    }

    /** The hosted settings screen */
    public ConfigEditor config() {
        return (ConfigEditor) screen;
    }
}
