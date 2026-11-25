package io.github.junjun1z.whathitme.devtest;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.function.Supplier;

import io.github.junjun1z.whathitme.core.Platform;
import io.github.junjun1z.whathitme.core.client.ClientCore;
import io.github.junjun1z.whathitme.core.client.PackEditor;
import io.github.junjun1z.whathitme.devtest.DevPort.Act;

/**
 * QA script runner (mode "qa"): runs config/whathitme/qa.txt line by line. Lines: world NAME | connect | setup | mobs |
 * act ACT [amount] | cmd TEXT | say TEXT | wait TICKS | clear | expect TEXT | absent TEXT | count TEXT N | log | shot NAME |
 * respawn | dead | write REL|TEXT (\n = new line, path below the game dir) | delete REL | pack | packclose | pestatus |
 * info TEXT | serverinfo LIST N | death N (last death recap has N+ records) | filelines REL N | connected. Lines starting
 * with # are comments.
 */
final class QaPlan {

    private final SelfTest t;
    private final DevPort p;

    QaPlan(SelfTest t) {
        this.t = t;
        this.p = t.port;
    }

    void plan() {
        List<String> lines;
        try {
            lines = Files.readAllLines(new File(Platform.whmConfigDir(), "qa.txt").toPath(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            t.ok("qa.txt readable", false, e);
            return;
        }
        for (String raw : lines) {
            String l = raw.trim();
            if (l.isEmpty() || l.startsWith("#")) continue;
            int sp = l.indexOf(' ');
            String c = sp < 0 ? l : l.substring(0, sp);
            String a = sp < 0 ? "" : l.substring(sp + 1);
            step(c, a);
        }
        t.act(() -> t.info("final chat:\n" + t.chatText()));
    }

    private static List<String> list(String name) {
        io.github.junjun1z.whathitme.core.net.Packets.ServerInfo i = ClientCore.serverInfo;
        if (i == null) return null;
        switch (name) {
            case "templates": return i.templates;
            case "scriptVars": return i.scriptVars;
            default: return null;
        }
    }

    private static int infoList(String name) {
        List<String> l = list(name);
        return l == null ? -1 : l.size();
    }

    private static String lastOf(String name) {
        List<String> l = list(name);
        String s = l.get(l.size() - 1);
        return s.length() > 60 ? s.substring(0, 60) : s;
    }

    private static int lines(File f) {
        try {
            return f.isFile() ? Files.readAllLines(f.toPath(), StandardCharsets.UTF_8).size() : -1;
        } catch (Exception e) {
            return -1;
        }
    }

    private static int count(String text, String s) {
        int n = 0;
        for (int i = text.indexOf(s); i >= 0; i = text.indexOf(s, i + 1)) n++;
        return n;
    }

    private void step(String c, String a) {
        switch (c) {
            case "world":
                t.loadWorld(a);
                t.waitFor("server info received", () -> ClientCore.serverHasMod, 400);
                break;
            case "connect":
                t.waitFor("connected", p::connected, 2400);
                t.sleep(60);
                break;
            case "setup":
                t.srv(Act.SETUP);
                break;
            case "mobs":
                t.srv(Act.SPAWN_MOBS);
                t.sleep(60);
                break;
            case "act": {
                String[] x = a.split(" ");
                Act act = Act.valueOf(x[0]);
                float amount = x.length > 1 ? Float.parseFloat(x[1]) : 0f;
                t.srv(act, amount);
                break;
            }
            case "cmd":
                t.act(() -> p.command(a));
                break;
            case "say":
                t.act(() -> p.say(a));
                break;
            case "wait":
                t.sleep(Integer.parseInt(a));
                break;
            case "clear":
                t.clearChat();
                break;
            case "expect":
                t.waitFor("chat has \"" + a + "\"", () -> t.chatHas(a), 100);
                break;
            case "absent":
                t.check("chat lacks \"" + a + "\"", () -> !t.chatHas(a), (Supplier<?>) t::chatText);
                break;
            case "count": {
                int k = a.lastIndexOf(' ');
                String s = a.substring(0, k);
                int n = Integer.parseInt(a.substring(k + 1));
                t.check("chat has \"" + s + "\" " + n + "x", () -> count(t.chatText(), s) == n, (Supplier<?>) () -> count(t.chatText(), s) + "x: " + t.chatText());
                break;
            }
            case "log":
                t.act(() -> t.info("chat:\n" + t.chatText()));
                break;
            case "shot":
                t.sleep(4);
                t.screenshot("whm_qa_" + a);
                break;
            case "dead":
                t.waitFor("death screen", p::deathScreen, 200);
                break;
            case "respawn":
                t.waitFor("death screen", p::deathScreen, 200);
                t.act(p::respawn);
                t.waitFor("respawned", () -> !p.deathScreen() && p.health() > 0, 200);
                break;
            case "write": {
                int bar = a.indexOf('|');
                String rel = a.substring(0, bar);
                String text = a.substring(bar + 1).replace("\\n", "\n");
                t.act(() -> {
                    try {
                        File f = new File(p.gameDir(), rel);
                        f.getParentFile().mkdirs();
                        Files.write(f.toPath(), text.getBytes(StandardCharsets.UTF_8));
                    } catch (Exception e) {
                        t.ok("write " + rel, false, e);
                    }
                });
                break;
            }
            case "delete":
                t.act(() -> new File(p.gameDir(), a).delete());
                break;
            case "pack":
                t.act(() -> p.command("/whm pack" + (a.isEmpty() ? "" : " " + a)));
                t.waitFor("pack editor open", p::packEditorOpen, 100);
                t.waitFor("pack editor loaded", () -> PackEditor.current != null && PackEditor.current.loaded(), 100);
                break;
            case "packclose":
                t.act(p::closeScreen);
                t.sleep(5);
                break;
            case "pestatus":
                t.act(() -> {
                    PackEditor e = PackEditor.current;
                    t.info("editor open=" + p.packEditorOpen() + (e == null ? "" : " status=" + e.status() + " last=" + e.lastResult()));
                });
                break;
            case "pecat":
                t.waitFor("editor shows category " + a, () -> PackEditor.current != null && PackEditor.current.model().cat(a) != null, 60);
                break;
            case "info":
                t.act(() -> t.info(a));
                break;
            case "rules": {
                // rules N: the loaded pack (single player: shared with the integrated server) has N rules
                int n = Integer.parseInt(a.trim());
                t.waitFor("pack has " + n + " rules", () -> io.github.junjun1z.whathitme.core.config.WhmConfig.pack.rules.size() == n, 200);
                break;
            }
            case "pesel": {
                // pesel PATH N: the editor selects the category PATH, which shows N entries; logs how long the list takes
                String[] x = a.split(" ");
                int n = Integer.parseInt(x[1]);
                t.waitFor("editor knows category " + x[0], () -> PackEditor.current != null && PackEditor.current.model().cat(x[0]) != null, 200);
                t.act(() -> PackEditor.current.selectCategory(x[0]));
                t.waitFor("category " + x[0] + " shows " + n + " entries", () -> PackEditor.current.entries().size() == n, 200);
                t.act(() -> {
                    long t0 = System.nanoTime();
                    for (int i = 0; i < 20; i++) PackEditor.current.entries();
                    t.info("entries() of " + x[0] + ": " + (System.nanoTime() - t0) / 20000 + " us per call");
                });
                break;
            }
            case "pick": {
                // pick LIST [MOD] [KIND]: new entry in the selected category, match-key builder on list 0 damage / 1 mobs / 2 items / 3 dims
                String[] x = (a + "  ").split(" ", -1);
                int list = Integer.parseInt(x[0]);
                String mod = x.length > 1 ? x[1].replace('_', ' ') : "";
                int kind = x.length > 2 && !x[2].isEmpty() ? Integer.parseInt(x[2]) : -1;
                t.act(() -> {
                    PackEditor.current.newEntry();
                    PackEditor.current.openKeyBuilder();
                    PackEditor.current.keyBuilderShow(list, mod, kind);
                });
                t.sleep(10);
                t.act(() -> {
                    List<String> rows = PackEditor.current.keyBuilderRows();
                    t.info("picker " + a + ": " + rows.size() + " rows, first " + rows.subList(0, Math.min(8, rows.size())));
                });
                break;
            }
            case "peentry":
                // peentry N: selects entry N of the selected category (rule form)
                t.act(() -> PackEditor.current.selectEntry(PackEditor.current.entries().get(Integer.parseInt(a.trim()))));
                t.sleep(20);
                break;
            case "petab":
                // petab NAME: rules / templates / settings
                t.act(() -> PackEditor.current.selectTab(a.trim()));
                t.sleep(10);
                break;
            case "pickclose":
                t.act(() -> PackEditor.current.dialogCancel());
                t.sleep(5);
                break;
            case "serverinfo": {
                // serverinfo LIST N: the server info list (renames, hints, packRenames, packHints, ...) has N entries
                String[] x = a.split(" ");
                int n = Integer.parseInt(x[1]);
                t.waitFor("server info " + x[0] + " has " + n, () -> infoList(x[0]) == n, 200);
                t.act(() -> t.info("server info " + x[0] + ": " + infoList(x[0]) + (infoList(x[0]) > 0 ? ", last " + lastOf(x[0]) : "")));
                break;
            }
            case "death": {
                // death N: the client has a death recap with at least N records (logs its protocol 3 size)
                int n = Integer.parseInt(a.trim());
                t.waitFor("death recap with " + n + "+ records", () -> ClientCore.currentDeath != null && ClientCore.currentDeath.records.size() >= n, 200);
                t.act(() -> {
                    io.github.junjun1z.whathitme.core.data.Snapshot s = ClientCore.currentDeath;
                    io.github.junjun1z.whathitme.core.data.DamageRecord k = s == null ? null : s.key();
                    int bytes = s == null ? 0 : io.github.junjun1z.whathitme.core.net.Packets.encode(new io.github.junjun1z.whathitme.core.net.Packets.Recap(2, "", 0, 0, s, 3)).length;
                    t.info("death recap: " + (s == null ? 0 : s.records.size()) + " records, " + bytes + " bytes, key tip " + (k == null || k.mark == null ? -1 : k.mark.hint.length()) + " chars");
                });
                break;
            }
            case "filelines": {
                int k = a.lastIndexOf(' ');
                File f = new File(p.gameDir(), a.substring(0, k));
                int n = Integer.parseInt(a.substring(k + 1));
                t.waitFor(f.getName() + " has " + n + "+ lines", () -> lines(f) >= n, 200);
                t.act(() -> t.info(f.getName() + ": " + lines(f) + " lines"));
                break;
            }
            case "connected":
                t.check("still connected", p::connected, (Supplier<?>) t::chatText);
                break;
            default:
                t.ok("unknown qa line " + c, false, a);
        }
    }
}
