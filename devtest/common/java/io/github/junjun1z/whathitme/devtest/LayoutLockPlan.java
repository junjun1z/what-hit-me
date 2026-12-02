package io.github.junjun1z.whathitme.devtest;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.function.Supplier;

import io.github.junjun1z.whathitme.core.Platform;
import io.github.junjun1z.whathitme.core.client.ClientCore;
import io.github.junjun1z.whathitme.core.client.DeathPanel;
import io.github.junjun1z.whathitme.core.config.WhmConfig;

/**
 * Layout locks on the death screen panel (mode "sp-layout"): with offsetX / offsetY / minimized locked by the pack the
 * panel cannot be dragged or minimized and the client file is not written; without the lock both work and are saved.
 */
final class LayoutLockPlan {

    private final SelfTest t;
    private final DevPort p;
    private final int[] start = new int[2];
    private final String[] before = new String[2];

    LayoutLockPlan(SelfTest t) {
        this.t = t;
        this.p = t.port;
    }

    private static File fixture() {
        return new File(Platform.whmConfigDir(), "pack/layoutlock/settings.json");
    }

    private static String read(File f) {
        try {
            return f.isFile() ? new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8) : "";
        } catch (Exception e) {
            return "";
        }
    }

    private static String cfgText() {
        return read(new File(Platform.whmConfigDir(), "whathitme-client.cfg"));
    }

    private static String changedText() {
        return read(new File(WhmConfig.cacheDir(), "changed-settings.json"));
    }

    private static Object field(String name) {
        try {
            Field f = DeathPanel.class.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(DeathPanel.INSTANCE);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static int px() {
        return (Integer) field("px");
    }

    private static int py() {
        return (Integer) field("py");
    }

    /** Right edge of the panel header in screen pixels */
    private static double right() {
        return px() + Math.round(DeathPanel.width() * (Float) field("sc")) - 3;
    }

    /** Presses on the header title, releases 60 / 40 pixels further (same tick: the real mouse does not interfere) */
    private void drag() {
        t.act(() -> {
            start[0] = px();
            start[1] = py();
            before[0] = cfgText();
            before[1] = changedText();
            double mx = px() + 8, my = py() + 4;
            DeathPanel.INSTANCE.mouseDown(0, mx, my);
            DeathPanel.INSTANCE.mouseUp(0, mx + 60, my + 40, 10000, 10000);
        });
        t.sleep(5);
    }

    private void clickMinimize() {
        t.act(() -> {
            DeathPanel.INSTANCE.mouseDown(0, right(), py() + 4);
            DeathPanel.INSTANCE.mouseUp(0, right(), py() + 4, 10000, 10000);
        });
        t.sleep(5);
    }

    private void die() {
        t.srv(DevPort.Act.HEAL);
        t.srv(DevPort.Act.VOID, 1000f);
        t.waitFor("death screen open", p::deathScreen, 200);
        t.sleep(20);
    }

    private void respawn() {
        t.act(p::respawn);
        t.waitFor("respawned", () -> p.health() > 0f && p.noScreen(), 200);
    }

    void plan() {
        t.loadWorld("whm_selftest");
        t.waitFor("server info received (server has the mod)", () -> ClientCore.serverHasMod, 400);
        t.srv(DevPort.Act.SETUP);
        t.act(() -> t.info("layout before: offsetX=" + WhmConfig.client.offsetX + " offsetY=" + WhmConfig.client.offsetY + " minimized=" + WhmConfig.client.minimized));
        // ---- locked by the pack
        t.act(() -> {
            try {
                File f = fixture();
                f.getParentFile().mkdirs();
                String json = "{\"settings\": {\"anchorPoint\": {\"value\": \"TOP_LEFT\", \"locked\": true}, \"offsetX\": {\"value\": 30, \"locked\": true},"
                    + " \"offsetY\": {\"value\": 20, \"locked\": true}, \"minimized\": {\"value\": false, \"locked\": true}}}";
                Files.write(f.toPath(), json.getBytes(StandardCharsets.UTF_8));
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        t.cmd("/whm reload", "reloaded", 60);
        t.waitFor("position and minimized locked", () -> WhmConfig.client.positionLocked() && WhmConfig.client.minimizedLocked(), 100);
        die();
        t.check("locked: panel at the pack position", () -> px() == 30 && py() == 20, (Supplier<?>) () -> px() + "," + py());
        drag();
        t.check("locked: drag does not move the panel", () -> px() == start[0] && py() == start[1], (Supplier<?>) () -> start[0] + "," + start[1] + " -> " + px() + "," + py());
        t.check("locked: offsets stay the pack values", () -> WhmConfig.client.offsetX == 30 && WhmConfig.client.offsetY == 20,
            (Supplier<?>) () -> WhmConfig.client.offsetX + "," + WhmConfig.client.offsetY);
        t.check("locked: client file not written by the drag", () -> cfgText().equals(before[0]) && changedText().equals(before[1]), null);
        t.act(() -> {
            before[0] = cfgText();
            before[1] = changedText();
        });
        clickMinimize();
        t.check("locked: no minimize", () -> !WhmConfig.client.minimized, null);
        t.check("locked: client file not written by the click", () -> cfgText().equals(before[0]) && changedText().equals(before[1]), null);
        t.screenshot("whm_selftest_layout_locked");
        respawn();
        // ---- unlocked: works as before
        t.act(() -> {
            fixture().delete();
            fixture().getParentFile().delete();
        });
        t.cmd("/whm reload", "reloaded", 60);
        t.waitFor("layout unlocked", () -> !WhmConfig.client.positionLocked() && !WhmConfig.client.minimizedLocked(), 100);
        die();
        drag();
        t.check("unlocked: drag moves the panel", () -> px() != start[0] || py() != start[1], (Supplier<?>) () -> start[0] + "," + start[1] + " -> " + px() + "," + py());
        t.check("unlocked: drag saved to the client file", () -> !cfgText().equals(before[0]) && cfgText().contains("I:offsetX=" + WhmConfig.client.offsetX),
            (Supplier<?>) () -> "offsetX=" + WhmConfig.client.offsetX);
        clickMinimize();
        t.check("unlocked: [-] minimizes", () -> WhmConfig.client.minimized, null);
        t.check("unlocked: minimized saved", () -> cfgText().contains("B:minimized=true"), null);
        clickMinimize();
        t.check("unlocked: [+] restores", () -> !WhmConfig.client.minimized, null);
        respawn();
        // ---- clean up
        t.act(() -> {
            for (String k : new String[] {"offsetX", "offsetY", "minimized"}) WhmConfig.client.reset(k);
        });
        t.check("clean after the layout plan", () -> WhmConfig.pack.settings.isEmpty() && !fixture().exists(), null);
    }
}
