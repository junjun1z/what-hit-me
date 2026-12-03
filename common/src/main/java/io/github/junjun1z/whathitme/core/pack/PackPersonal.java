package io.github.junjun1z.whathitme.core.pack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import io.github.junjun1z.whathitme.core.Safe;
import io.github.junjun1z.whathitme.core.client.ClientCore;
import io.github.junjun1z.whathitme.core.cmd.Completion;
import io.github.junjun1z.whathitme.core.cmd.TestPreview;
import io.github.junjun1z.whathitme.core.config.Setting;
import io.github.junjun1z.whathitme.core.config.WhmConfig;
import io.github.junjun1z.whathitme.core.data.Entry;
import io.github.junjun1z.whathitme.core.data.Json;
import io.github.junjun1z.whathitme.core.data.SearchEngine;
import io.github.junjun1z.whathitme.core.text.Msg;
import io.github.junjun1z.whathitme.core.text.Txt;
import io.github.junjun1z.whathitme.core.text.TxtCodec;

/**
 * Personal mode: the player's own renameMap, hintMap and ignoredDamageIds (whathitme-client.cfg) shown as one category,
 * edited with the same operations as the pack. No permission needed, nothing is sent to the server.
 */
public final class PackPersonal implements PackBackend {

    /** Name of the single category */
    public static final String FILE = "whathitme-client.cfg";

    private Consumer<Map<String, Object>> listener;
    private final Deque<String[][]> undo = new ArrayDeque<>();

    @Override
    public boolean personal() {
        return true;
    }

    @Override
    public void listen(Consumer<Map<String, Object>> l) {
        listener = l;
    }

    private void reply(Map<String, Object> m) {
        if (listener != null) listener.accept(m);
    }

    private static final Setting[] LISTS = {WhmConfig.RENAME, WhmConfig.HINT, WhmConfig.IGNORED};

    private static String[][] snapshot() {
        String[][] s = new String[3][];
        for (int i = 0; i < 3; i++) s[i] = WhmConfig.client.list(LISTS[i]);
        return s;
    }

    /** The three lists: rename map, hint map (key -&gt; text), ignored keys */
    private static Map<String, String>[] maps() {
        String[][] s = snapshot();
        @SuppressWarnings("unchecked")
        Map<String, String>[] out = new Map[3];
        for (int i = 0; i < 3; i++) {
            out[i] = new LinkedHashMap<>();
            for (String line : s[i]) {
                if (i == 2) {
                    if (!line.trim().isEmpty()) out[i].put(line.trim(), "");
                    continue;
                }
                int eq = line.indexOf('=');
                if (eq > 0) out[i].put(line.substring(0, eq).trim(), line.substring(eq + 1).trim());
            }
        }
        return out;
    }

    /** 2.0: the client lists as rules (one per match key: name, hint, ignore), first seen key first */
    static Map<String, Object> content() {
        Map<String, String>[] m = maps();
        java.util.Set<String> keys = new java.util.LinkedHashSet<>();
        for (Map<String, String> x : m) keys.addAll(x.keySet());
        List<Object> rules = new ArrayList<>();
        for (String k : keys) {
            Map<String, Object> then = new LinkedHashMap<>();
            if (m[0].containsKey(k)) then.put("name", m[0].get(k));
            if (m[1].containsKey(k)) then.put("hint", m[1].get(k));
            if (m[2].containsKey(k)) then.put("ignore", true);
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("match", k);
            r.put("then", then);
            rules.add(r);
        }
        Map<String, Object> root = new LinkedHashMap<>();
        if (!rules.isEmpty()) root.put("rules", rules);
        return root;
    }

    /** Personal lock names of the three lists */
    private static final String[] LOCKS = {"renames", "hints", "ignore"};

    /** Writes the lists back; lists the pack locked keep their stored lines */
    private static void store(Map<String, String>[] m) {
        for (int i = 0; i < 3; i++) {
            if (ClientCore.personalLocked(LOCKS[i])) continue;
            List<String> lines = new ArrayList<>();
            for (Map.Entry<String, String> e : m[i].entrySet()) lines.add(i == 2 ? e.getKey() : e.getKey() + " = " + e.getValue());
            WhmConfig.client.setList(LISTS[i], lines);
        }
    }

    /** Puts / renames a key in a map keeping its place (value null = remove) */
    private static void putKeep(Map<String, String> m, String oldKey, String key, String value) {
        Map<String, String> out = new LinkedHashMap<>();
        boolean placed = false;
        for (Map.Entry<String, String> e : m.entrySet()) {
            if (oldKey != null && e.getKey().equals(oldKey)) {
                if (value != null) out.put(key, value);
                placed = true;
            } else if (!e.getKey().equals(key)) out.put(e.getKey(), e.getValue());
            else if (value != null) {
                out.put(key, value);
                placed = true;
            }
        }
        if (!placed && value != null) out.put(key, value);
        m.clear();
        m.putAll(out);
    }

    private static void restore(String[][] s) {
        for (int i = 0; i < 3; i++) WhmConfig.client.setList(LISTS[i], Arrays.asList(s[i]));
    }

    static Map<String, Object> state(boolean canUndo) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("type", "state");
        List<Object> files = new ArrayList<>();
        Map<String, Object> f = new LinkedHashMap<>();
        f.put("path", FILE);
        f.put("order", 0);
        f.put("enabled", true);
        f.put("memo", "");
        f.put("content", content());
        files.add(f);
        m.put("files", files);
        m.put("loaded", new ArrayList<Object>(java.util.Collections.singletonList(FILE)));
        m.put("canUndo", canUndo);
        return m;
    }

    static Map<String, Object> lists() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("type", "lists");
        List<Object> damage = new ArrayList<>();
        List<Object> mobs = new ArrayList<>();
        List<Entry> all = Safe.get("catalog", () -> SearchEngine.all(ClientCore.CATALOG, ClientCore.port.registries()), new ArrayList<Entry>());
        Map<String, Integer> kinds = Safe.get("mob kinds", () -> ClientCore.port.registries().mobKinds(), new java.util.HashMap<String, Integer>());
        for (Entry e : all) {
            List<Object> row = new ArrayList<Object>(Arrays.asList(e.id, e.name == null ? "" : e.name, e.modName == null ? "" : e.modName));
            if (e.type == Entry.DAMAGE) {
                row.add((double) (e.flags & io.github.junjun1z.whathitme.core.data.DamageRecord.PROPERTY_MASK));
                damage.add(row);
            } else if (e.type == Entry.MOB) {
                Integer k = kinds.get(e.id);
                row.add((double) io.github.junjun1z.whathitme.core.data.EditorLists.mobKind(e.id, k == null ? 0 : k));
                mobs.add(row);
            }
        }
        m.put("damage", damage);
        m.put("mobs", mobs);
        m.put("items", PackStore.items(Safe.get("items", () -> ClientCore.port.registries().items(), new ArrayList<Entry>())));
        return m;
    }

    @Override
    public void send(Map<String, Object> op) {
        String o = Json.str(op.get("op"), "");
        String req = Json.str(op.get("req"), "");
        try {
            switch (o) {
                case "open":
                    reply(lists());
                    reply(state(!undo.isEmpty()));
                    return;
                case "state":
                    reply(state(!undo.isEmpty()));
                    return;
                case "close":
                    return;
                case "test": {
                    String[] a = Completion.args(Json.str(op.get("args"), ""));
                    String[] full = new String[a.length + 1];
                    full[0] = "test";
                    System.arraycopy(a, 0, full, 1, a.length);
                    List<Object> lines = new ArrayList<>();
                    String name = Safe.get("player name", () -> ClientCore.port.playerName(), "");
                    for (Txt t : TestPreview.lines(Msg.LOCAL, ClientCore.formatter(), TestPreview.Args.parse(full), null, name.isEmpty() ? "Player" : name,
                        null, "", 20f, null)) lines.add(TxtCodec.write(t));
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("type", "test");
                    m.put("lines", lines);
                    reply(m);
                    return;
                }
                case "undo": {
                    if (undo.isEmpty()) throw new PackStore.Fail("whathitme.pack.err.noundo");
                    restore(undo.pop());
                    done(req, "whathitme.pack.undone");
                    return;
                }
                default:
                    break;
            }
            String section = Json.str(op.get("section"), "");
            if (!"rules".equals(section)) throw new PackStore.Fail("whathitme.pack.err.section", section);
            Map<String, String>[] m = maps();
            String key = op.get("key") == null ? null : Json.str(op.get("key"), "").trim();
            String oldKey = op.get("oldKey") == null ? null : Json.str(op.get("oldKey"), "").trim();
            switch (o) {
                case "entry.put": {
                    if (key == null || key.isEmpty()) throw new PackStore.Fail("whathitme.pack.err.empty");
                    if (key.length() > PackStore.MAX_KEY || key.indexOf('=') >= 0 || io.github.junjun1z.whathitme.core.data.MatchKey.invalid(key) != null) {
                        throw new PackStore.Fail("whathitme.pack.err.badkey", key);
                    }
                    boolean exists = false;
                    for (Map<String, String> x : m) if (x.containsKey(key)) exists = true;
                    if (exists && (oldKey == null || !oldKey.equals(key))) throw new PackStore.Fail("whathitme.pack.err.exists", key);
                    Map<String, Object> then = Json.obj(Json.obj(op.get("value")).get("then"));
                    String name = Json.str(then.get("name"), "");
                    String hint = Json.str(then.get("hint"), "");
                    if (name.length() > PackStore.MAX_STRING || hint.length() > PackStore.MAX_STRING) throw new PackStore.Fail("whathitme.pack.err.toolong", String.valueOf(PackStore.MAX_STRING));
                    boolean ignore = Json.bool(then.get("ignore"), false);
                    putKeep(m[0], oldKey, key, name.trim().isEmpty() ? null : name);
                    putKeep(m[1], oldKey, key, hint.trim().isEmpty() ? null : hint);
                    putKeep(m[2], oldKey, key, ignore ? "" : null);
                    break;
                }
                case "entry.delete":
                    if (key == null) throw new PackStore.Fail("whathitme.pack.err.gone");
                    for (Map<String, String> x : m) x.remove(key);
                    break;
                default:
                    throw new PackStore.Fail("whathitme.pack.err.personal");
            }
            String[][] before = snapshot();
            store(m);
            undo.push(before);
            while (undo.size() > PackStore.MAX_UNDO) undo.removeLast();
            done(req, o.equals("entry.delete") ? "whathitme.pack.deleted" : o.equals("entry.move") ? "whathitme.pack.moved" : "whathitme.pack.saved");
        } catch (PackStore.Fail f) {
            Map<String, Object> r = PackStore.result(false, f.key, f.args);
            r.put("req", req);
            reply(r);
        } catch (RuntimeException e) {
            Safe.warn("pack editor (personal)", e);
            Map<String, Object> r = PackStore.result(false, "whathitme.pack.err.io", String.valueOf(e.getMessage()));
            r.put("req", req);
            reply(r);
        }
    }

    private void done(String req, String key) {
        Map<String, Object> r = PackStore.result(true, key, FILE);
        r.put("req", req);
        reply(r);
        reply(state(!undo.isEmpty()));
    }
}
