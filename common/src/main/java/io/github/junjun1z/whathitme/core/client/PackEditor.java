package io.github.junjun1z.whathitme.core.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.IntPredicate;

import io.github.junjun1z.whathitme.core.Safe;
import io.github.junjun1z.whathitme.core.config.PackSettings;
import io.github.junjun1z.whathitme.core.config.Setting;
import io.github.junjun1z.whathitme.core.config.WhmConfig;
import io.github.junjun1z.whathitme.core.data.DamageRecord;
import io.github.junjun1z.whathitme.core.data.EditorLists;
import io.github.junjun1z.whathitme.core.data.Json;
import io.github.junjun1z.whathitme.core.data.MatchKey;
import io.github.junjun1z.whathitme.core.pack.PackBackend;
import io.github.junjun1z.whathitme.core.pack.PackClient;
import io.github.junjun1z.whathitme.core.pack.PackModel;
import io.github.junjun1z.whathitme.core.pack.PackModel.Cat;
import io.github.junjun1z.whathitme.core.pack.PackModel.Ent;
import io.github.junjun1z.whathitme.core.pack.PackModel.Node;
import io.github.junjun1z.whathitme.core.pack.PackPersonal;
import io.github.junjun1z.whathitme.core.rules.Conditions;
import io.github.junjun1z.whathitme.core.text.Fmt;
import io.github.junjun1z.whathitme.core.text.Msg;
import io.github.junjun1z.whathitme.core.text.Template;
import io.github.junjun1z.whathitme.core.text.TemplateVars;
import io.github.junjun1z.whathitme.core.text.TxtCodec;

/**
 * The in-game pack editor (/whm pack), What Hit Me? 2.0. Pack mode (operators): a Rules tab organised like FTB Quests
 * (category tree, rule list, rule form with "conditions met" / "not met" columns and a live preview), a Templates tab
 * (pack default of every output, locks) and a Settings tab (value and lock of every setting, command / personal /
 * template locks, template variables). Each confirmed edit goes to the server, which validates, writes and reloads the
 * pack. Personal mode edits the player's own names, tips and ignored keys, one entry per match key. Drawn with
 * {@link Gfx} through {@link Ui}; a version only needs the thin screen host of {@link CoreScreen}.
 */
public final class PackEditor implements CoreScreen {

    public static final String[] SERVER_TABS = {"rules", "templates", "settings"};
    public static final String[] PERSONAL_TABS = {"personal"};
    /** Groups of the Settings tab */
    public static final String[] GROUPS = {"display", "tracking", "layout", "templates", "commands", "personal"};
    private static final int M = 4;
    private static final int GAP = 2;
    /** Three panes from this width on, one pane with back navigation below */
    private static final int WIDE = 400;
    /** Two action columns from this form width on */
    private static final int TWO_COLS = 250;
    private static final int SROW = 14;

    /** The open editor (self-test), null when none */
    public static volatile PackEditor current;

    /** Section of a tab ("rules" for the personal entries too) */
    public static String section(String tab) {
        return "rules".equals(tab) || "personal".equals(tab) ? "rules" : "";
    }

    /** The actions of one branch of a rule ("then" or "else") */
    final class Branch {
        final TextField name = new TextField("");
        final TextField hint = new TextField("");
        final TextField dm = new TextField("");
        final TextField cooldown = new TextField("");
        final List<TextField> commands = new ArrayList<>();
        final Set<String> hide = new LinkedHashSet<>();
        /** 0 = not set, 1 = ignored, 2 = explicitly not ignored */
        int ignore;
        boolean once;
        Map<String, Object> orig = new LinkedHashMap<>();

        void load(Map<String, Object> b) {
            orig = new LinkedHashMap<>(b);
            name.setText(PackModel.str(b.get("name")));
            hint.setText(PackModel.str(b.get("hint")));
            dm.setText(PackModel.str(b.get("deathMessage")));
            for (Object h : b.get("hide") instanceof String ? Collections.singletonList(b.get("hide")) : Json.list(b.get("hide"))) hide.add(PackModel.str(h));
            Object ig = b.get("ignore");
            ignore = ig == null ? 0 : Json.bool(ig, false) ? 1 : 2;
            Map<String, Object> tr = Json.obj(b.get("triggers"));
            fill(commands, tr.get("commands"));
            once = Json.bool(tr.get("oncePerPlayer"), false);
            double cd = Json.num(tr.get("cooldownSeconds"), 0);
            cooldown.setText(cd == 0 ? "" : PackModel.str(tr.get("cooldownSeconds")));
        }

        List<TextField> fields() {
            List<TextField> out = new ArrayList<>(Arrays.asList(name, hint, dm, cooldown));
            out.addAll(commands);
            return out;
        }

        Map<String, Object> value(boolean personalMode) {
            Map<String, Object> m = new LinkedHashMap<>();
            if (personalMode) {
                put(m, "name", name.text);
                put(m, "hint", hint.text);
                if (ignore == 1) m.put("ignore", true);
                return m;
            }
            m.putAll(orig);
            put(m, "name", name.text);
            put(m, "hint", hint.text);
            put(m, "deathMessage", dm.text);
            if (ignore == 0) m.remove("ignore");
            else m.put("ignore", ignore == 1);
            putList(m, "hide", new ArrayList<Object>(hide));
            Map<String, Object> tr = new LinkedHashMap<>(Json.obj(m.get("triggers")));
            putList(tr, "commands", texts(commands));
            if (once) tr.put("oncePerPlayer", true);
            else tr.remove("oncePerPlayer");
            double cd = Json.num(cooldown.text.trim(), 0);
            if (cd > 0) tr.put("cooldownSeconds", (double) Math.round(cd));
            else tr.remove("cooldownSeconds");
            if (tr.containsKey("commands")) m.put("triggers", tr);
            else m.remove("triggers");
            return m;
        }

        boolean isEmpty(boolean personalMode) {
            return value(personalMode).isEmpty();
        }
    }

    /** One rule being edited */
    final class Draft {
        final String section;
        final Ent orig;
        final TextField key = new TextField("");
        final TextField memo = new TextField("");
        final List<TextField> ifs = new ArrayList<>();
        final List<TextField> anys = new ArrayList<>();
        final List<TextField> unlesses = new ArrayList<>();
        final Branch then = new Branch();
        final Branch otherwise = new Branch();
        boolean enabled = true;
        /** Saved form of the original (dirty check) */
        String base;

        Draft(String section, Ent orig) {
            this.section = section;
            this.orig = orig;
            if (orig != null) load(orig);
            memo.placeholder = tr("whathitme.pack.memo.placeholder");
            base = signature();
        }

        private void load(Ent e) {
            Map<String, Object> o = Json.obj(e.value);
            key.setText(PackModel.str(o.get("match")));
            memo.setText(PackModel.str(o.get("memo")));
            fill(ifs, o.get("if"));
            fill(anys, o.get("any"));
            fill(unlesses, o.get("unless"));
            then.load(Json.obj(o.get("then")));
            otherwise.load(Json.obj(o.get("else")));
            enabled = Json.bool(o.get("enabled"), true);
        }

        List<TextField> all() {
            List<TextField> out = new ArrayList<>(Arrays.asList(key, memo));
            out.addAll(ifs);
            out.addAll(anys);
            out.addAll(unlesses);
            out.addAll(then.fields());
            out.addAll(otherwise.fields());
            return out;
        }

        /** The form shows the two columns (a condition row exists, even an empty one) */
        boolean hasConds() {
            return !ifs.isEmpty() || !anys.isEmpty() || !unlesses.isEmpty();
        }

        /** The value sent to the server */
        Object value() {
            Map<String, Object> o = new LinkedHashMap<>();
            if (personal) {
                o.put("match", key.text.trim());
                o.put("then", then.value(true));
                return o;
            }
            Map<String, Object> old = orig == null ? new LinkedHashMap<String, Object>() : Json.obj(orig.value);
            o.put("match", key.text.trim());
            putList(o, "if", texts(ifs));
            putList(o, "any", texts(anys));
            putList(o, "unless", texts(unlesses));
            Map<String, Object> th = then.value(false);
            if (!th.isEmpty()) o.put("then", th);
            Map<String, Object> el = otherwise.value(false);
            if (!el.isEmpty()) o.put("else", el);
            // keys this editor does not know stay
            for (Map.Entry<String, Object> e : old.entrySet()) {
                String k = e.getKey();
                if (!Arrays.asList("match", "if", "any", "unless", "then", "else", "memo", "enabled").contains(k)
                    && !Arrays.asList(io.github.junjun1z.whathitme.core.rules.Rule.OLD_KEYS).contains(k)) o.put(k, e.getValue());
            }
            put(o, "memo", memo.text);
            if (!enabled) o.put("enabled", false);
            return o;
        }

        String signature() {
            return Json.write(value());
        }

        boolean dirty() {
            return orig == null || !signature().equals(base);
        }

        boolean readOnly() {
            return orig != null && orig.cat.readOnly() || selectedCat() != null && selectedCat().readOnly();
        }
    }

    private static void fill(List<TextField> into, Object v) {
        List<Object> l = v instanceof String ? Collections.singletonList(v) : Json.list(v);
        for (Object o : l) into.add(new TextField(PackModel.str(o)));
    }

    private static List<Object> texts(List<TextField> l) {
        List<Object> out = new ArrayList<>();
        for (TextField f : l) if (!f.text.trim().isEmpty()) out.add(f.text.trim());
        return out;
    }

    private static void put(Map<String, Object> o, String k, String v) {
        if (v == null || v.trim().isEmpty()) o.remove(k);
        else o.put(k, v);
    }

    private static void putList(Map<String, Object> o, String k, List<Object> v) {
        if (v.isEmpty()) o.remove(k);
        else o.put(k, v);
    }

    private boolean canPack;
    private PackBackend backend;
    private boolean personal;
    private final PackModel model = new PackModel();
    private List<Node> tree = new ArrayList<>();
    private String tab;
    /** Selected tree node: "cat:<path>" or "dir:<folder>" */
    private String selNode;
    private Draft draft;
    private int treeScroll;
    private int listScroll;
    private int formScroll;
    private int settingsScroll;
    private int templatesScroll;
    private final TextField search = new TextField("");
    private TextField focused;
    private Dialog dialog;
    private String status = "";
    private boolean statusOk = true;
    private long statusAt;
    private String banner = "";
    private final List<String> previewLines = new ArrayList<>();
    private String previewAs = "";
    private final TextField assume = new TextField("");
    private int pane;
    private TemplateEditor child;
    private boolean close;
    private boolean loaded;
    private boolean denied;
    private final Ui ui = new Ui();
    private int reqSeq;
    /** Drafts sent and not answered yet: req -> draft (restored when the server refuses it) */
    private final Map<String, Draft> pending = new HashMap<>();
    /** After the next state: select this entry (section, key or value JSON) */
    private String[] reselect;
    private final long opened = System.currentTimeMillis();
    private boolean blink;
    private List<String> tip;
    private int lastW = 400;
    private int lastH = 240;
    private Gfx lastG;
    /** Last result message (self-test) */
    private String lastResult = "";
    private volatile int results;
    /** Last "someone else changed ..." notice (self-test) */
    private volatile String lastNotice = "";
    private volatile int states;
    /** Settings tab: open groups, number fields per setting key */
    private final Set<String> expanded = new HashSet<>(Collections.singletonList("display"));
    private final Map<String, TextField> numberFields = new HashMap<>();

    /**
     * @param personalMode start in personal mode (also forced when the player may not edit the pack)
     */
    public PackEditor(boolean personalMode) {
        canPack = Safe.get("permission", () -> ClientCore.serverPackEditor() && ClientCore.op(), false);
        assume.placeholder = tr("whathitme.pack.assume.placeholder");
        search.placeholder = tr("whathitme.pack.search");
        start(personalMode || !canPack);
        current = this;
    }

    private void start(boolean personalMode) {
        personal = personalMode;
        backend = personal ? new PackPersonal() : new PackClient();
        backend.listen(this::onMessage);
        loaded = false;
        denied = false;
        draft = null;
        selNode = null;
        tab = personal ? "personal" : "rules";
        pane = personal ? 1 : 0;
        model.cats.clear();
        tree = new ArrayList<>();
        send(op("open"));
    }

    private static String tr(String key, Object... args) {
        return Msg.LOCAL.text(key, args);
    }

    // ------------------------------------------------------------ public API (self-test, hosts)

    public boolean personal() {
        return personal;
    }

    public boolean canEditPack() {
        return canPack;
    }

    public boolean loaded() {
        return loaded;
    }

    public boolean denied() {
        return denied;
    }

    public PackModel model() {
        return model;
    }

    public String tab() {
        return tab;
    }

    public String status() {
        return Fmt.strip(status);
    }

    public String lastResult() {
        return lastResult;
    }

    /** Number of results / states received (self-test waits on them) */
    public int results() {
        return results;
    }

    public String lastNotice() {
        return lastNotice;
    }

    public int states() {
        return states;
    }

    public String banner() {
        return Fmt.strip(banner);
    }

    public List<String> previewLines() {
        List<String> out = new ArrayList<>();
        for (String l : previewLines) out.add(Fmt.strip(l));
        return out;
    }

    /** Area of a clickable element of the last frame (self-test) */
    public int[] area(String id) {
        return ui.area(id);
    }

    public List<String> areaIds() {
        return ui.ids();
    }

    /** Clicks an element of the last frame by id (self-test); false when it was not shown */
    public boolean press(String id) {
        return Safe.get("pack editor", () -> ui.press(id), false);
    }

    public boolean dialogOpen() {
        return dialog != null;
    }

    public String dialogTitle() {
        return dialog == null ? "" : dialog.title;
    }

    public TemplateEditor child() {
        return child;
    }

    public boolean wantsClose() {
        return close;
    }

    public void closed() {
        if (child != null) child.closed();
        if (current == this) current = null;
        send(op("close"));
    }

    public void switchMode(boolean toPersonal) {
        if (toPersonal == personal || (!toPersonal && !canPack)) return;
        if (!confirmDraft()) return;
        send(op("close"));
        start(toPersonal);
    }

    public void selectTab(String t) {
        if (!Arrays.asList(tabs()).contains(t) || t.equals(tab)) return;
        if (!confirmDraft()) return;
        tab = t;
        draft = null;
        listScroll = 0;
        formScroll = 0;
        search.setText("");
        focused = null;
        if (pane == 2) pane = 1;
        if (!personal && "rules".equals(t) && selectedCat() == null) pane = 0;
    }

    public String[] tabs() {
        return personal ? PERSONAL_TABS : SERVER_TABS;
    }

    public Cat selectedCat() {
        if (personal) return model.cats.isEmpty() ? null : model.cats.get(0);
        return selNode != null && selNode.startsWith("cat:") ? model.cat(selNode.substring(4)) : null;
    }

    public String selectedFolder() {
        if (selNode != null && selNode.startsWith("dir:")) return selNode.substring(4);
        Cat c = selectedCat();
        return c == null || c.script ? "" : c.folder();
    }

    /** Selects a category (path) or folder ("dir:path") */
    public void selectNode(String id) {
        if (id == null || id.equals(selNode)) {
            if (id != null && id.startsWith("cat:")) pane = 1;
            return;
        }
        if (!confirmDraft()) return;
        selNode = id;
        draft = null;
        listScroll = 0;
        if (id.startsWith("cat:")) pane = 1;
    }

    public void selectCategory(String path) {
        selectNode("cat:" + path);
    }

    /** Entries of the selected category */
    public List<Ent> entries() {
        return PackModel.entries(selectedCat(), section(tab));
    }

    /** Selects an entry (saving the open one first) */
    public void selectEntry(Ent e) {
        if (e == null) return;
        if (draft != null && draft.orig != null && same(draft.orig, e)) {
            pane = 2;
            return;
        }
        if (!confirmDraft()) return;
        draft = new Draft(section(tab), e);
        formScroll = 0;
        focused = null;
        pane = 2;
        autoPreview();
    }

    private static boolean same(Ent a, Ent b) {
        return a.cat.path.equals(b.cat.path) && a.section.equals(b.section) && a.index == b.index
            && (a.key == null ? b.key == null : a.key.equals(b.key));
    }

    /** Starts a new entry in the selected category */
    public void newEntry() {
        Cat c = selectedCat();
        if (c == null || c.readOnly() || section(tab).isEmpty()) return;
        if (!confirmDraft()) return;
        draft = new Draft(section(tab), null);
        formScroll = 0;
        focused = draft.key;
        pane = 2;
        previewLines.clear();
    }

    public Draft draft() {
        return draft;
    }

    private Branch branch(String name) {
        if (draft == null) return null;
        return "else".equals(name) ? draft.otherwise : draft.then;
    }

    /**
     * Text fields of the open entry by name (self-test): key, memo, name, hint, dm, cooldown (the "then" branch) and
     * else.name, else.hint, else.dm, else.cooldown; "command" = death message (1.3 name)
     */
    public TextField field(String name) {
        if (draft == null) return null;
        Branch b = draft.then;
        String n = name;
        if (n.startsWith("else.")) {
            b = draft.otherwise;
            n = n.substring(5);
        }
        switch (n) {
            case "key":
                return draft.key;
            case "memo":
                return draft.memo;
            case "name":
                return b.name;
            case "hint":
                return b.hint;
            case "dm":
            case "command":
                return b.dm;
            case "cooldown":
                return b.cooldown;
            default:
                return null;
        }
    }

    /** Adds a condition to the open rule: list "if", "any" or "unless" */
    public void addCondition(String list, String cond) {
        if (draft == null) return;
        condList(list).add(new TextField(cond));
    }

    private List<TextField> condList(String list) {
        return "any".equals(list) ? draft.anys : "unless".equals(list) ? draft.unlesses : draft.ifs;
    }

    public void setHide(String field, boolean on) {
        setHide("then", field, on);
    }

    public void setHide(String branchName, String field, boolean on) {
        Branch b = branch(branchName);
        if (b == null) return;
        if (on) b.hide.add(field);
        else b.hide.remove(field);
    }

    public void setOnce(boolean on) {
        if (draft != null) draft.then.once = on;
    }

    /** Ignore of a branch: 0 not set, 1 ignored, 2 not ignored */
    public void setIgnore(String branchName, int v) {
        Branch b = branch(branchName);
        if (b != null) b.ignore = v;
    }

    public void addCommand(String branchName, String command) {
        Branch b = branch(branchName);
        if (b != null) b.commands.add(new TextField(command));
    }

    public void setRuleEnabled(boolean on) {
        if (draft != null) draft.enabled = on;
    }

    private String nextReq() {
        return "r" + (++reqSeq);
    }

    private Map<String, Object> op(String name) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("op", name);
        return m;
    }

    private void send(Map<String, Object> op) {
        Safe.run("pack editor send", () -> backend.send(op));
    }

    // ------------------------------------------------------------ saving

    /** Client checks of the open entry: null = fine, otherwise the first error */
    public String draftError() {
        if (draft == null) return null;
        if (draft.key.text.trim().isEmpty()) return tr("whathitme.pack.err.nomatch");
        // half-typed keys such as "a" never match: never save them (Enter, Esc, switching entries)
        if (MatchKey.invalid(draft.key.text.trim()) != null) return tr("whathitme.pack.err.badkey", draft.key.text.trim());
        if (personal && draft.then.isEmpty(true)) return tr("whathitme.pack.err.nothing");
        for (TextField f : condFields()) {
            String p = condProblem(f.text);
            if (p != null && p.startsWith("!")) return p.substring(1);
        }
        return null;
    }

    private List<TextField> condFields() {
        List<TextField> l = new ArrayList<>(draft.ifs);
        l.addAll(draft.anys);
        l.addAll(draft.unlesses);
        return l;
    }

    /** Saves the open entry when it changed (Done); false when it has an error */
    public boolean done() {
        if (draft == null || draft.readOnly()) return true;
        if (!draft.dirty()) return true;
        String err = draftError();
        if (err != null) {
            flash(err, false);
            return false;
        }
        Cat c = draft.orig != null ? draft.orig.cat : selectedCat();
        if (c == null) return true;
        Map<String, Object> o = op("entry.put");
        String req = nextReq();
        o.put("req", req);
        o.put("file", c.path);
        o.put("section", draft.section);
        Object value = draft.value();
        o.put("value", value);
        o.put("key", draft.key.text.trim());
        if (draft.orig != null) {
            if (personal) o.put("oldKey", PackModel.str(Json.obj(draft.orig.value).get("match")));
            else {
                o.put("index", draft.orig.index);
                o.put("expect", draft.orig.expect());
            }
        }
        pending.put(req, draft);
        reselect = new String[] {draft.section, null, Json.write(value)};
        send(o);
        draft.base = draft.signature();
        return true;
    }

    /** Saves a changed entry before moving on; false keeps the user where they are */
    private boolean confirmDraft() {
        if (draft == null || !draft.dirty() || draft.readOnly()) return true;
        if (draft.orig == null && draft.key.text.trim().isEmpty()) return true;
        return done();
    }

    public void revert() {
        if (draft == null) return;
        Ent o = draft.orig;
        draft = o == null ? null : new Draft(draft.section, o);
        focused = null;
    }

    public void deleteEntry() {
        if (draft == null || draft.orig == null || draft.readOnly()) return;
        Ent e = draft.orig;
        Map<String, Object> o = op("entry.delete");
        o.put("req", nextReq());
        o.put("file", e.cat.path);
        o.put("section", e.section);
        if (personal) o.put("key", PackModel.str(Json.obj(e.value).get("match")));
        else {
            o.put("index", e.index);
            o.put("expect", e.expect());
        }
        draft = null;
        pane = 1;
        send(o);
    }

    /** Moves the open entry up (-1) or down (+1) in its list (the list order is the priority) */
    public void moveEntry(int d) {
        if (personal || draft == null || draft.orig == null || draft.readOnly()) return;
        if (!done()) return;
        Ent e = draft.orig;
        List<Ent> all = PackModel.entries(e.cat, e.section);
        int i = -1;
        for (int k = 0; k < all.size(); k++) if (same(all.get(k), e)) i = k;
        if (i < 0 || i + d < 0 || i + d >= all.size()) return;
        Map<String, Object> o = op("entry.move");
        o.put("req", nextReq());
        o.put("file", e.cat.path);
        o.put("section", e.section);
        o.put("index", e.index);
        o.put("expect", e.expect());
        o.put("to", i + d);
        reselect = new String[] {e.section, null, Json.write(e.value)};
        send(o);
    }

    /** Moves the open entry to another category */
    public void transferEntry(String toPath) {
        if (personal || draft == null || draft.orig == null || draft.readOnly()) return;
        if (!done()) return;
        Ent e = draft.orig;
        Map<String, Object> o = op("entry.transfer");
        o.put("req", nextReq());
        o.put("file", e.cat.path);
        o.put("to", toPath);
        o.put("section", e.section);
        o.put("index", e.index);
        o.put("expect", e.expect());
        draft = null;
        selNode = "cat:" + toPath;
        reselect = new String[] {e.section, null, Json.write(e.value)};
        send(o);
    }

    public void undo() {
        Map<String, Object> o = op("undo");
        o.put("req", nextReq());
        draft = null;
        send(o);
    }

    // category / folder actions

    private void catOp(String name, Object... kv) {
        Map<String, Object> o = op(name);
        o.put("req", nextReq());
        for (int i = 0; i + 1 < kv.length; i += 2) o.put((String) kv[i], kv[i + 1]);
        send(o);
    }

    public void createCategory(String folder, String name) {
        String path = (folder.isEmpty() ? "" : folder + "/") + name.trim() + (name.trim().toLowerCase(Locale.ROOT).endsWith(".json") ? "" : ".json");
        catOp("cat.create", "path", path);
        selNode = "cat:" + path;
        pane = 1;
    }

    public void createFolder(String parent, String name) {
        String path = (parent.isEmpty() ? "" : parent + "/") + name.trim();
        catOp("dir.create", "path", path);
        selNode = "dir:" + path;
    }

    public void renameSelected(String newName) {
        Cat c = selectedCat();
        String n = newName.trim();
        if (c != null && !c.script) {
            String to = (c.folder().isEmpty() ? "" : c.folder() + "/") + n + (n.toLowerCase(Locale.ROOT).endsWith(".json") ? "" : ".json");
            catOp("cat.rename", "from", c.path, "to", to);
            selNode = "cat:" + to;
        } else if (selNode != null && selNode.startsWith("dir:")) {
            String from = selNode.substring(4);
            int i = from.lastIndexOf('/');
            String to = (i < 0 ? "" : from.substring(0, i + 1)) + n;
            catOp("dir.rename", "from", from, "to", to);
            selNode = "dir:" + to;
        }
    }

    /** Moves the selected category / folder into another folder ("" = pack root) */
    public void moveSelectedTo(String folder) {
        Cat c = selectedCat();
        if (c != null && !c.script) {
            String to = (folder.isEmpty() ? "" : folder + "/") + c.path.substring(c.path.lastIndexOf('/') + 1);
            if (to.equals(c.path)) return;
            catOp("cat.rename", "from", c.path, "to", to);
            selNode = "cat:" + to;
        } else if (selNode != null && selNode.startsWith("dir:")) {
            String from = selNode.substring(4);
            String to = (folder.isEmpty() ? "" : folder + "/") + from.substring(from.lastIndexOf('/') + 1);
            if (to.equals(from)) return;
            catOp("dir.rename", "from", from, "to", to);
            selNode = "dir:" + to;
        }
    }

    public void deleteSelected() {
        Cat c = selectedCat();
        if (c != null && !c.script) {
            catOp("cat.delete", "path", c.path);
            selNode = null;
            draft = null;
        } else if (selNode != null && selNode.startsWith("dir:")) {
            catOp("dir.delete", "path", selNode.substring(4));
            selNode = null;
        }
    }

    public void setEnabled(String path, boolean on) {
        catOp("cat.enabled", "path", path, "enabled", on);
    }

    public void setCategoryMemo(String path, String memo) {
        catOp("cat.memo", "path", path, "memo", memo);
    }

    /** Moves the selected tree node up (-1) / down (+1) among its siblings and stores the new load order */
    public void moveSelected(int d) {
        if (selNode == null) return;
        String parent;
        Object me;
        Cat c = selectedCat();
        if (c != null) {
            if (c.script) return;
            parent = c.folder();
            me = c;
        } else {
            String f = selNode.substring(4);
            int i = f.lastIndexOf('/');
            parent = i < 0 ? "" : f.substring(0, i);
            me = f;
        }
        List<Object> kids = new ArrayList<>(model.children(parent));
        int i = kids.indexOf(me);
        if (i < 0 || i + d < 0 || i + d >= kids.size()) return;
        Collections.swap(kids, i, i + d);
        List<String> order = model.treeOrder("", kids, parent);
        catOp("cat.order", "paths", new ArrayList<Object>(order));
    }

    // settings / locks / templates (2.0)

    private static Map<String, Object> change(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    /** Sends setting / lock / variable changes ({kind: setting|lock|variable, ...}) */
    public void sendSettings(List<Map<String, Object>> changes) {
        if (personal || changes.isEmpty()) return;
        catOp("settings.set", "changes", new ArrayList<Object>(changes));
    }

    /** The pack value of a setting (null = remove it) */
    public void setSettingValue(String key, String value) {
        Map<String, Object> c = change("kind", "setting", "key", key);
        c.put("value", value);
        sendSettings(Collections.singletonList(c));
    }

    public void setSettingLock(String key, boolean locked) {
        sendSettings(Collections.singletonList(change("kind", "setting", "key", key, "locked", locked)));
    }

    /** Lock of a command / personal feature / template output (group commands, personal, templates) */
    public void setLock(String group, String name, boolean on) {
        sendSettings(Collections.singletonList(change("kind", "lock", "group", group, "name", name, "on", on)));
    }

    /** Who may use a command: all, op, none (null = the default) */
    public void setCommandAccess(String name, String access) {
        Map<String, Object> c = change("kind", "command", "name", name);
        c.put("value", access);
        sendSettings(Collections.singletonList(c));
    }

    /** Label of a command access value */
    static String accessLabel(String access) {
        return tr("whathitme.pack.access." + access);
    }

    public void setVariableOff(String name, boolean off) {
        sendSettings(Collections.singletonList(change("kind", "variable", "name", name, "off", off)));
    }

    /** The pack default of an output (lines null = remove it) */
    public void setPackTemplate(String output, List<String> lines) {
        Map<String, Object> o = op("template.set");
        o.put("req", nextReq());
        o.put("output", output);
        o.put("lines", lines == null ? null : new ArrayList<Object>(lines));
        send(o);
    }

    /** Opens the template editor for the pack default of an output */
    public void editTemplate(String output) {
        Object[] cur = model.packTemplate(output);
        @SuppressWarnings("unchecked")
        List<String> lines = cur == null ? new ArrayList<String>() : (List<String>) cur[0];
        child = new TemplateEditor(output, lines, l -> setPackTemplate(output, l));
    }

    // 1.3 entries (2.0)

    public void legacyConvert() {
        catOp("legacy.convert");
    }

    public void legacyDelete() {
        catOp("legacy.delete");
    }

    /** Opens the confirmation of "Delete 1.3 entries" (self-test, screenshots) */
    public void openLegacyDelete() {
        dialog = new LegacyDialog(true);
    }

    public void openLegacyConvert() {
        dialog = new LegacyDialog(false);
    }

    // preview

    /** /whm test arguments for the open entry: damage id, entity, item, dimension from its match key */
    public String testArgs() {
        if (draft == null) return "";
        String key = draft.key.text.trim();
        if (key.isEmpty()) return "";
        String dmg = "";
        String ent = "-";
        String item = "-";
        String dim = "";
        MatchKey mk = MatchKey.parse(key);
        for (int i = 0; i < mk.size(); i++) {
            String v = mk.value(i);
            switch (mk.kind(i)) {
                case MatchKey.ITEM: item = v; break;
                case MatchKey.DIM: dim = v; break;
                case MatchKey.ENTITY: ent = v; break;
                default: if (dmg.isEmpty()) dmg = v;
            }
        }
        if (ent.indexOf('*') >= 0 || ent.indexOf('?') >= 0) ent = concrete(ent, model.mobs, "minecraft:zombie");
        if (dmg.isEmpty() || dmg.equals("*")) dmg = !ent.equals("-") ? "mob:" + ent : "minecraft:generic";
        else if (!ent.equals("-") && (dmg.indexOf('*') >= 0 || dmg.indexOf('?') >= 0) && WhmConfig.glob(dmg).matcher("mob:" + ent).matches()) dmg = "mob:" + ent;
        else dmg = concreteDamage(dmg);
        if (item.indexOf('*') >= 0 || item.indexOf('?') >= 0) item = concrete(item, model.items, "-");
        if (dim.indexOf('*') >= 0 || dim.indexOf('?') >= 0) dim = concrete(dim, model.dims, "");
        StringBuilder sb = new StringBuilder(dmg);
        boolean withDim = !dim.isEmpty();
        if (withDim || !item.equals("-")) sb.append(' ').append(ent).append(' ').append(item);
        else if (!ent.equals("-")) sb.append(' ').append(ent);
        if (withDim) sb.append(' ').append(dim);
        if (!personal && !previewAs.isEmpty()) sb.append(" --as ").append(previewAs);
        if (!personal) for (String a : assume.text.split("[ ,]+")) if (!a.trim().isEmpty()) sb.append(" --assume ").append(a.trim());
        return sb.toString();
    }

    private String concreteDamage(String pattern) {
        if (pattern.indexOf('*') < 0 && pattern.indexOf('?') < 0) return pattern;
        java.util.regex.Pattern p = WhmConfig.glob(pattern);
        for (String[] r : model.damage) if (p.matcher(r[0]).matches()) return r[0];
        for (String[] r : model.mobs) if (p.matcher("mob:" + r[0]).matches()) return "mob:" + r[0];
        return "minecraft:generic";
    }

    private static String concrete(String pattern, List<String[]> rows, String def) {
        if (pattern.indexOf('*') < 0 && pattern.indexOf('?') < 0) return pattern;
        java.util.regex.Pattern p = WhmConfig.glob(pattern);
        for (String[] r : rows) if (p.matcher(r[0]).matches()) return r[0];
        return def;
    }

    /** Runs /whm test for the open entry (the server's own code with --as / --assume) */
    public void runPreview() {
        String a = testArgs();
        if (a.isEmpty()) return;
        Map<String, Object> o = op("test");
        o.put("args", a);
        send(o);
    }

    private void autoPreview() {
        if (draft != null && draft.orig != null && !testArgs().isEmpty()) runPreview();
        else previewLines.clear();
    }

    // ------------------------------------------------------------ messages

    private void onMessage(Map<String, Object> m) {
        Safe.run("pack editor message", () -> message(m));
    }

    private void message(Map<String, Object> m) {
        String type = PackModel.str(m.get("type"));
        switch (type) {
            case "denied":
                if (!personal && !Safe.get("op level", () -> ClientCore.port.knowsOpLevel(), true)) {
                    // the client could not know: the server says no, so show the own lists
                    canPack = false;
                    start(true);
                    flash(tr("whathitme.pack.noperm"), false);
                    break;
                }
                denied = true;
                loaded = true;
                flash(tr("whathitme.error.noperm"), false);
                break;
            case "lists":
                model.lists(m);
                if (previewAs.isEmpty() && !model.players.isEmpty()) {
                    String me = Safe.get("player name", () -> ClientCore.port.playerName(), "");
                    previewAs = model.players.contains(me) ? me : model.players.get(0);
                }
                break;
            case "state":
                model.state(m);
                states++;
                tree = personal ? new ArrayList<Node>() : model.tree();
                loaded = true;
                Map<String, Object> notice = Json.obj(m.get("notice"));
                if (!notice.isEmpty()) {
                    String who = PackModel.str(notice.get("who"));
                    List<String> files = new ArrayList<>();
                    for (Object f : Json.list(notice.get("files"))) files.add(PackModel.str(f));
                    flash(tr("whathitme.pack.notice", who, String.join(", ", files)), true);
                    lastNotice = who + ": " + String.join(", ", files);
                    if (draft != null && draft.dirty() && draft.orig != null && files.contains(draft.orig.cat.path)) {
                        banner = tr("whathitme.pack.conflict", who);
                    }
                }
                resolveSelection();
                break;
            case "result": {
                boolean ok = Json.bool(m.get("ok"), false);
                List<Object> args = Json.list(m.get("args"));
                String text = tr(PackModel.str(m.get("key")), args.toArray());
                lastResult = (ok ? "ok: " : "error: ") + PackModel.str(m.get("key"));
                results++;
                flash(text, ok);
                String req = PackModel.str(m.get("req"));
                Draft d = pending.remove(req);
                if (!ok && d != null) {
                    draft = d;
                    draft.base = "";
                    reselect = null;
                }
                if (ok) banner = "";
                if (ok && d != null) autoPreviewLater = true;
                break;
            }
            case "test":
                previewLines.clear();
                for (Object l : Json.list(m.get("lines"))) previewLines.add(TxtCodec.read(l).toLegacy(Msg.LOCAL.lang()));
                break;
            default:
                break;
        }
    }

    private boolean autoPreviewLater;

    /** After a new state: keep the selected category / entry when it still exists */
    private void resolveSelection() {
        if (selNode != null && selNode.startsWith("cat:") && model.cat(selNode.substring(4)) == null) {
            boolean waiting = false;
            for (Draft d : pending.values()) if (d != null) waiting = true;
            if (!waiting) selNode = null;
        }
        Cat c = selectedCat();
        if (reselect != null && c != null && reselect[0].equals(section(tab))) {
            for (Ent e : PackModel.entries(c, reselect[0])) {
                if (reselect[2].equals(Json.write(e.value))) {
                    draft = new Draft(reselect[0], e);
                    break;
                }
            }
            reselect = null;
        } else if (draft != null && draft.orig != null) {
            // the entry may have changed on the server: reload it when the draft is clean
            Ent found = null;
            for (Ent e : PackModel.entries(model.cat(draft.orig.cat.path), draft.section)) if (same(e, draft.orig)) found = e;
            if (found == null && !draft.dirty()) draft = null;
            else if (found != null && !draft.dirty()) draft = new Draft(draft.section, found);
        }
        if (autoPreviewLater) {
            autoPreviewLater = false;
            autoPreview();
        }
    }

    private void flash(String text, boolean ok) {
        status = text;
        statusOk = ok;
        statusAt = System.currentTimeMillis();
    }

    // ------------------------------------------------------------ checks shown under the fields

    /** Why a typed key can never match ("!" + text, refused on save), null = it can match */
    public String keyInvalid(String key) {
        if (key.trim().isEmpty()) return null;
        String[] r = MatchKey.invalidPart(key);
        if (r == null) return null;
        if (r[0].equals("novalue")) return "!" + tr("whathitme.pack.warn.emptypart", r[1]);
        if (r[0].equals("nonamespace")) return "!" + tr("whathitme.pack.err.nonamespace", r[1], r[2]);
        return "!" + tr("whathitme.pack.err.badkey", key.trim());
    }

    /**
     * Problem of a match key while typing: "!" + why it can never match (error), or a warning (a "mod:" part, two damage
     * ids, a part that matches nothing the server listed); null = fine
     */
    public String keyProblem(String key) {
        if (key.trim().isEmpty()) return null;
        String bad = keyInvalid(key);
        if (bad != null) return bad;
        MatchKey mk = MatchKey.parse(key);
        boolean lists = !model.damage.isEmpty();
        int damageParts = 0;
        for (int i = 0; i < mk.size(); i++) {
            List<String[]> rows;
            String pat = mk.value(i);
            String t;
            switch (mk.kind(i)) {
                case MatchKey.ITEM: rows = model.items; t = "@item:" + pat; break;
                case MatchKey.DIM: rows = model.dims; t = "@dim:" + pat; break;
                case MatchKey.ENTITY: rows = model.mobs; t = "@" + pat; break;
                default: rows = null; t = pat; damageParts++;
            }
            if (pat.isEmpty()) return tr("whathitme.pack.warn.emptypart", t);
            if (rows == null && pat.toLowerCase(Locale.ROOT).startsWith("mod:")) {
                String m = pat.substring(4).replace("*", "").replace(":", "");
                return tr("whathitme.pack.warn.modprefix", m.isEmpty() ? "modid" : m);
            }
            if (damageParts > 1) return tr("whathitme.pack.warn.twodamage");
            if (!lists || pat.equals("*")) continue;
            java.util.regex.Pattern p = WhmConfig.glob(pat);
            boolean hit = false;
            if (rows != null) {
                if (rows.isEmpty()) continue;
                for (String[] r : rows) if (p.matcher(r[0]).matches() || mk.kind(i) == MatchKey.DIM && r[0].indexOf(':') >= 0
                    && p.matcher(r[0].substring(r[0].indexOf(':') + 1)).matches()) hit = true;
            } else {
                for (String[] r : model.damage) if (p.matcher(r[0]).matches()) hit = true;
                if (!hit) for (String[] r : model.mobs) if (p.matcher("mob:" + r[0]).matches()) hit = true;
            }
            if (!hit) return tr("whathitme.pack.warn.nomatch", t);
        }
        return null;
    }

    /** Problem of a condition: "!text" = error (refused), "text" = warning, null = fine */
    public String condProblem(String raw) {
        String c = raw.trim();
        if (c.isEmpty()) return null;
        if (c.startsWith("!")) c = c.substring(1).trim();
        int colon = c.indexOf(':');
        if (colon <= 0) return "!" + tr("whathitme.pack.err.condprefix", raw.trim());
        String prefix = c.substring(0, colon).toLowerCase(Locale.ROOT);
        String arg = c.substring(colon + 1).trim();
        if (!Conditions.known(prefix)) return "!" + tr("whathitme.pack.err.condunknown", prefix, String.join(", ", Conditions.prefixes()));
        if (arg.isEmpty()) return "!" + tr("whathitme.pack.err.condempty", raw.trim());
        if ("score".equals(prefix) && !arg.matches("[^<>=!]+(>=|<=|!=|>|<|=)\\s*-?\\d+")) return "!" + tr("whathitme.pack.err.score", arg);
        String problem = model.condProblems.get(prefix);
        if (problem != null && !problem.isEmpty()) return tr("whathitme.pack.warn.cond", prefix, problem);
        if ("script".equals(prefix) && model.hasLists) {
            boolean found = false;
            for (String s : model.conds.getOrDefault("script", Collections.<String>emptyList())) if (s.split("\t")[0].equals(arg)) found = true;
            if (!found) return tr("whathitme.pack.warn.script", arg);
        }
        return null;
    }

    /** Unknown or switched-off variables of a text (null = fine) */
    private String varProblem(String text) {
        java.util.Collection<String> u = Template.unknown(Collections.singletonList(text));
        if (!u.isEmpty()) return tr("whathitme.pack.warn.vars", String.join(", ", u));
        Set<String> off = new LinkedHashSet<>();
        for (Template.Placeholder p : Template.placeholders(text)) if (model.packSettings.variableOff(p.name)) off.add("{" + p.name + "}");
        return off.isEmpty() ? null : tr("whathitme.editor.offvars", String.join(", ", off));
    }

    /** Server warnings about the open entry ("file #n: ...") */
    private List<String> serverWarnings() {
        List<String> out = new ArrayList<>();
        if (personal || draft == null || draft.orig == null) return out;
        String file = draft.orig.cat.path.toLowerCase(Locale.ROOT);
        String tag = file + " #" + (draft.orig.index + 1);
        for (String w : model.warnings) {
            if (w.startsWith(tag + ":") || w.startsWith(tag + " ")) out.add(w.substring(file.length()).trim());
        }
        return out;
    }

    // ------------------------------------------------------------ input

    public boolean key(int key, boolean ctrl, boolean shift) {
        return Safe.get("pack editor", () -> keyImpl(key, ctrl, shift), false);
    }

    private boolean keyImpl(int key, boolean ctrl, boolean shift) {
        if (child != null) return child.key(key, ctrl, shift);
        if (dialog != null) return dialog.key(key, ctrl, shift);
        switch (key) {
            case TemplateEditor.K_ESCAPE:
                if (focused != null) {
                    blur();
                    return true;
                }
                if (confirmDraft()) close = true;
                return true;
            case TemplateEditor.K_ENTER:
                if (focused != null && numberKey(focused) != null) {
                    applyNumber(focused);
                    focused = null;
                    return true;
                }
                if (focused == assume) {
                    runPreview();
                    return true;
                }
                if (draft != null && focused != null && focused != search) {
                    done();
                    return true;
                }
                return true;
            case TemplateEditor.K_TAB: {
                List<TextField> order = new ArrayList<>(shownFields);
                if (order.isEmpty()) return true;
                int i = order.indexOf(focused);
                setFocus(order.get((i + (shift ? order.size() - 1 : 1)) % order.size()));
                return true;
            }
            case TemplateEditor.K_UP:
            case TemplateEditor.K_DOWN: {
                int d = key == TemplateEditor.K_UP ? -1 : 1;
                if (focused != null && focused.wrap && focused.moveLine(lastG, d, shift)) return true;
                if ((focused == null || focused == search) && "rules".equals(section(tab))) {
                    stepEntry(d);
                    return true;
                }
                return true;
            }
            default:
                return focused != null && focused.key(key, ctrl, shift);
        }
    }

    private final List<TextField> shownFields = new ArrayList<>();
    /** Form labels drawn in the current / last frame (self-test) */
    private List<String> frameLabels = new ArrayList<>();
    private List<String> lastLabels = new ArrayList<>();

    /** Plain form labels of the last frame (self-test: what the detail pane showed) */
    public List<String> shownLabels() {
        return new ArrayList<>(lastLabels);
    }

    /** Moves the focus; a number field of the Settings tab applies its value when it loses the focus */
    private void setFocus(TextField f) {
        if (focused != f && focused != null && numberKey(focused) != null) applyNumber(focused);
        focused = f;
    }

    private void blur() {
        setFocus(null);
    }

    private void stepEntry(int d) {
        List<Ent> list = filtered(entries());
        if (list.isEmpty()) return;
        int i = -1;
        if (draft != null && draft.orig != null) for (int k = 0; k < list.size(); k++) if (same(list.get(k), draft.orig)) i = k;
        int j = Math.max(0, Math.min(list.size() - 1, i + d));
        selectEntry(list.get(j));
    }

    public boolean typed(char c) {
        return Safe.get("pack editor", () -> {
            if (child != null) return child.typed(c);
            if (dialog != null) return dialog.typed(c);
            if (focused == null) return false;
            focused.typed(c);
            if (focused == search) {
                listScroll = 0;
                settingsScroll = 0;
            }
            return true;
        }, false);
    }

    public boolean mouseDown(int button, double x, double y, boolean shift) {
        return Safe.get("pack editor", () -> {
            if (child != null) return child.mouseDown(button, x, y, shift);
            if (button != 0) return false;
            TextField before = focused;
            boolean used = ui.click(x, y, shift);
            if (!used && dialog == null) blur();
            else if (before != null && focused != before && numberKey(before) != null) applyNumber(before);
            if (dialog != null && !used) return true;
            return used || before != focused;
        }, false);
    }

    public boolean scroll(double x, double y, double delta) {
        return Safe.get("pack editor", () -> {
            if (child != null) return child.scroll(x, y, delta);
            return ui.wheel(x, y, delta);
        }, false);
    }

    // ------------------------------------------------------------ drawing

    public void render(Gfx g, int w, int h, int mx, int my) {
        try {
            if (child != null) {
                child.render(g, w, h, mx, my);
                if (child.wantsClose()) {
                    child.closed();
                    child = null;
                }
                return;
            }
            renderImpl(g, w, h, mx, my);
        } catch (Throwable t) {
            Safe.warn("pack editor", t);
        }
    }

    private void renderImpl(Gfx g, int w, int h, int mx, int my) {
        lastW = w;
        lastH = h;
        lastG = g;
        ui.begin(g, mx, my);
        tip = null;
        shownFields.clear();
        lastLabels = frameLabels;
        frameLabels = new ArrayList<>();
        blink = ((System.currentTimeMillis() - opened) / 500) % 2 == 0;
        g.fill(0, 0, w, h, 0xC0101018);
        int x = M;
        int y = 3;
        if (canPack) {
            String lp = tr("whathitme.pack.mode.pack");
            String lm = tr("whathitme.pack.mode.personal");
            x += ui.tab("mode:pack", lp, x, y, ui.width(lp) + 10, !personal, () -> switchMode(false)) + GAP;
            x += ui.tab("mode:personal", lm, x, y, ui.width(lm) + 10, personal, () -> switchMode(true)) + GAP;
        }
        String title = Fmt.GOLD + tr(personal ? "whathitme.pack.title.personal" : "whathitme.pack.title");
        if (!model.editors.isEmpty()) title += Fmt.GRAY + "  " + tr("whathitme.pack.others", String.join(", ", model.editors));
        int tw = Math.min(ui.width(title), w - x - M - 4);
        if (tw > 30) ui.text(title, w - M - tw, y + 3, tw, 0xFFFFFF);
        y += Ui.BH + 3;
        List<String> ids = Arrays.asList(tabs());
        List<String> labels = new ArrayList<>();
        for (String t : ids) labels.add(tr("whathitme.pack.tab." + t));
        y = ui.tabs("tab:", ids, labels, ids.indexOf(tab), M, y, w - 2 * M, i -> selectTab(ids.get(i)));
        int bodyTop = y + 1;
        // bottom bar
        int btnY = h - Ui.BH - 3;
        int statusY = btnY - 11;
        int bodyBottom = statusY - 3;
        if (!loaded || denied) {
            String msg = denied ? tr("whathitme.error.noperm") : tr("whathitme.pack.loading");
            ui.text(Fmt.GRAY + msg, (w - ui.width(msg)) / 2, (bodyTop + bodyBottom) / 2, 0xFFFFFF);
        } else {
            if (!personal && !model.legacy.isEmpty()) bodyTop = renderLegacy(bodyTop, w, bodyBottom);
            if ("settings".equals(tab)) renderSettings(M, bodyTop, w - M, bodyBottom);
            else if ("templates".equals(tab)) renderTemplates(M, bodyTop, w - M, bodyBottom);
            else renderPanes(bodyTop, bodyBottom, w);
        }
        // status line
        String st;
        if (!status.isEmpty() && System.currentTimeMillis() - statusAt < 8000) st = (statusOk ? Fmt.GREEN : Fmt.RED) + status;
        else if (!banner.isEmpty()) st = Fmt.RED + banner;
        else st = Fmt.DARK_GRAY + tr(personal ? "whathitme.pack.hint.personal" : "rules".equals(tab) ? "whathitme.pack.hint" : "whathitme.pack.hint.tabs");
        ui.text(st, M, statusY, w - 2 * M, 0xFFFFFF);
        // bottom buttons, right aligned
        int bx = w - M;
        String lc = tr("whathitme.pack.close");
        int cw = ui.buttonWidth(lc);
        bx -= cw;
        ui.button("close", lc, bx, btnY, cw, true, () -> {
            if (confirmDraft()) close = true;
        });
        String lu = tr("whathitme.pack.undo");
        int uw = ui.buttonWidth(lu);
        bx -= GAP + uw;
        ui.button("undo", lu, bx, btnY, uw, model.canUndo, this::undo);
        if (dialog != null) {
            ui.clearAreas();
            // hover texts of the screen behind the dialog are not shown
            tip = null;
            // raised layer: 1.20 - 1.21.5 draw text slightly in front, so later fills at the same depth do not cover it
            g.push();
            g.translate(0, 0, 200f);
            g.fill(0, 0, w, h, 0x90000000);
            dialog.render(w, h);
            g.pop();
        }
        if (tip != null && !tip.isEmpty()) g.tooltip(tip, mx, my, w, h);
    }

    private void tooltip(String text) {
        if (text == null || text.isEmpty()) return;
        tip = new ArrayList<>();
        for (String part : text.split("\n")) tip.addAll(LegacyText.wrap(ui.g, part, Math.max(80, Math.min(220, lastW - 40))));
    }

    /** Small button with a hover description */
    private int small(String id, String label, String help, int x, int y, boolean enabled, Runnable r) {
        int bw = ui.buttonWidth(label);
        ui.button(id, label, x, y, bw, enabled, r);
        if (ui.hover(x, y, x + bw, y + Ui.BH)) tooltip(help);
        return bw;
    }

    // 1.3 banner

    /** Red box listing the files with 1.3 entries and the Convert / Delete buttons; returns the y below it */
    private int renderLegacy(int top, int w, int bottom) {
        int x0 = M;
        int x1 = w - M;
        List<String> lines = new ArrayList<>(LegacyText.wrap(ui.g, Fmt.RED + tr("whathitme.pack.legacy.banner"), x1 - x0 - 8, 2));
        int shown = Math.min(model.legacy.size(), lastH < 300 ? 2 : 4);
        for (int i = 0; i < shown; i++) {
            String[] f = model.legacy.get(i);
            lines.add(Fmt.WHITE + f[0] + Fmt.GRAY + ": " + f[1]);
        }
        if (model.legacy.size() > shown) lines.add(Fmt.GRAY + tr("whathitme.pack.legacy.more", model.legacy.size() - shown));
        int h = lines.size() * 10 + Ui.BH + 7;
        ui.fill(x0, top, x1, top + h, 0xFFAA2222);
        ui.fill(x0 + 1, top + 1, x1 - 1, top + h - 1, 0xF0301010);
        int y = top + 3;
        for (String l : lines) {
            ui.text(l, x0 + 4, y, x1 - x0 - 8, 0xFFFFFF);
            y += 10;
        }
        int bx = x0 + 4;
        String lc = tr("whathitme.pack.legacy.convert");
        String ld = tr("whathitme.pack.legacy.delete");
        int cw = Math.min(ui.buttonWidth(lc), (x1 - x0 - 10) / 2);
        int dw = Math.min(ui.buttonWidth(ld), (x1 - x0 - 10) / 2);
        ui.button("legacy.convert", lc, bx, y, cw, canPack, this::openLegacyConvert);
        if (ui.hover(bx, y, bx + cw, y + Ui.BH)) tooltip(tr("whathitme.pack.legacy.convert.tip"));
        bx += cw + GAP;
        ui.button("legacy.delete", ld, bx, y, dw, canPack, this::openLegacyDelete);
        if (ui.hover(bx, y, bx + dw, y + Ui.BH)) tooltip(tr("whathitme.pack.legacy.delete.tip"));
        return top + h + 2;
    }

    // panes of the Rules tab

    private void renderPanes(int top, int bottom, int w) {
        boolean wide = w >= WIDE;
        int avail = w - 2 * M;
        if (personal) {
            if (wide) {
                int listW = Math.max(130, Math.min(240, avail * 38 / 100));
                renderList(M, top, M + listW, bottom, false);
                renderDetail(M + listW + GAP, top, w - M, bottom, false);
            } else if (pane == 2 && draft != null) renderDetail(M, top, w - M, bottom, true);
            else renderList(M, top, w - M, bottom, false);
            return;
        }
        if (wide) {
            int treeW = Math.max(100, Math.min(160, avail * 22 / 100));
            int listW = Math.max(110, Math.min(220, avail * 27 / 100));
            renderTree(M, top, M + treeW, bottom);
            renderList(M + treeW + GAP, top, M + treeW + GAP + listW, bottom, false);
            renderDetail(M + treeW + GAP + listW + GAP, top, w - M, bottom, false);
            return;
        }
        if (pane == 2 && draft != null) renderDetail(M, top, w - M, bottom, true);
        else if (pane >= 1 && selectedCat() != null) renderList(M, top, w - M, bottom, true);
        else renderTree(M, top, w - M, bottom);
    }

    /** Header of a pane: title, optional back button; returns the y below */
    private int header(String title, int x0, int y, int x1, boolean back, Runnable onBack) {
        int x = x0 + 3;
        if (back) {
            x += ui.button("back", "<", x0 + 2, y + 1, 14, true, onBack) + 3;
        }
        ui.text(Fmt.GOLD + title, x, y + 3, x1 - x - 3, 0xFFFFFF);
        return y + Ui.BH + 3;
    }

    private void renderTree(int x0, int top, int x1, int bottom) {
        ui.panel(x0, top, x1, bottom);
        int y = header(tr("whathitme.pack.categories"), x0, top + 1, x1, false, null);
        // buttons at the bottom, wrapped
        String[][] b = {
            {"cat.new", "+", tr("whathitme.pack.btn.newcat")},
            {"dir.new", "+□", tr("whathitme.pack.btn.newdir")},
            {"node.rename", "✎", tr("whathitme.pack.btn.rename")},
            {"node.move", "⇨", tr("whathitme.pack.btn.move")},
            {"node.up", "↑", tr("whathitme.pack.btn.up")},
            {"node.down", "↓", tr("whathitme.pack.btn.down")},
            {"cat.memo", "M", tr("whathitme.pack.btn.memo")},
            {"node.delete", "✕", tr("whathitme.pack.btn.delete")}};
        Cat c = selectedCat();
        boolean nodeSel = selNode != null && (c == null || !c.script);
        boolean[] en = {true, true, nodeSel, nodeSel, nodeSel, nodeSel, c != null && !c.readOnly(), nodeSel};
        int per = Math.max(1, (x1 - x0 - 4) / 19);
        int rows = (b.length + per - 1) / per;
        int by = bottom - 2 - rows * (Ui.BH + 1);
        for (int i = 0; i < b.length; i++) {
            int bx = x0 + 2 + (i % per) * 19;
            int byy = by + (i / per) * (Ui.BH + 1);
            final String id = b[i][0];
            ui.button(id, b[i][1], bx, byy, 18, en[i], () -> treeAction(id));
            if (ui.hover(bx, byy, bx + 18, byy + Ui.BH)) tooltip(b[i][2]);
        }
        int listBottom = by - 2;
        List<Object[]> rowsList = new ArrayList<>();
        for (Node n : tree) rowsList.add(new Object[] {n});
        boolean head = false;
        for (Cat s : model.cats) {
            if (!s.script) continue;
            if (!head) {
                rowsList.add(new Object[] {"scripts"});
                head = true;
            }
            rowsList.add(new Object[] {new NodeRef(s)});
        }
        int fit = Math.max(1, (listBottom - y) / Ui.ROW);
        treeScroll = Math.max(0, Math.min(treeScroll, Math.max(0, rowsList.size() - fit)));
        ui.onWheel(x0, y, x1, listBottom, d -> treeScroll = Math.max(0, Math.min(Math.max(0, rowsList.size() - fit), treeScroll + d)));
        String section = section(tab);
        int ry = y;
        for (int i = treeScroll; i < rowsList.size() && i < treeScroll + fit; i++) {
            Object r = rowsList.get(i)[0];
            if ("scripts".equals(r)) {
                ui.text(Fmt.LIGHT_PURPLE + tr("whathitme.pack.scripts"), x0 + 4, ry + 2, x1 - x0 - 8, 0xFFFFFF);
                ry += Ui.ROW;
                continue;
            }
            Node n = r instanceof Node ? (Node) r : null;
            Cat cat = n != null ? n.cat : ((NodeRef) r).cat;
            String id = cat != null ? "cat:" + cat.path : n.id();
            int indent = x0 + 3 + (n == null ? 4 : n.depth * 8);
            boolean sel = id.equals(selNode);
            if (sel) ui.fill(x0 + 1, ry, x1 - 3, ry + Ui.ROW, 0x5055FFFF);
            else if (ui.hover(x0 + 1, ry, x1 - 3, ry + Ui.ROW)) ui.fill(x0 + 1, ry, x1 - 3, ry + Ui.ROW, 0x30FFFFFF);
            final String fid = id;
            ui.onClick("node:" + id, x0 + 1, ry, x1 - 3, ry + Ui.ROW, () -> selectNode(fid));
            if (cat == null) {
                ui.text(Fmt.GOLD + "▾ " + n.folder.substring(n.folder.lastIndexOf('/') + 1) + "/", indent, ry + 2, x1 - indent - 4, 0xFFFFFF);
            } else {
                int tx = indent;
                if (!cat.script && cat.content != null) {
                    final Cat fc = cat;
                    ui.checkbox("enable:" + cat.path, "", tx, ry, 12, cat.enabled, true, () -> setEnabled(fc.path, !fc.enabled));
                    if (ui.hover(tx, ry, tx + 11, ry + 10)) tooltip(tr("whathitme.pack.enabled.tip"));
                    tx += 13;
                }
                int n0 = PackModel.count(cat, section);
                String num = cat.loadPos > 0 ? Fmt.DARK_GRAY + "#" + cat.loadPos + " " : "";
                String color = cat.error != null ? Fmt.RED.toString() : cat.script ? Fmt.LIGHT_PURPLE.toString()
                    : !cat.enabled ? Fmt.DARK_GRAY.toString() : n0 == 0 ? Fmt.GRAY.toString() : Fmt.WHITE.toString();
                String label = num + color + (cat.script ? cat.path : cat.name()) + (cat.error != null ? " !" : "") + (n0 > 0 ? Fmt.DARK_GRAY + " (" + n0 + ")" : "")
                    + (cat.memo.isEmpty() ? "" : Fmt.DARK_AQUA + " ✎");
                ui.text(label, tx, ry + 2, x1 - tx - 5, 0xFFFFFF);
                if (ui.hover(x0 + 1, ry, x1 - 3, ry + Ui.ROW) && (cat.error != null || !cat.memo.isEmpty())) {
                    tooltip(cat.error != null ? Fmt.RED + cat.error : cat.memo);
                }
            }
            ry += Ui.ROW;
        }
        ui.scrollBar(x1 - 3, y, listBottom, treeScroll, fit, rowsList.size());
    }

    /** A script source in the tree */
    private static final class NodeRef {
        final Cat cat;

        NodeRef(Cat cat) {
            this.cat = cat;
        }
    }

    private void treeAction(String id) {
        Cat c = selectedCat();
        String folder = selectedFolder();
        switch (id) {
            case "cat.new":
                dialog = new PromptDialog(tr("whathitme.pack.dlg.newcat"), tr("whathitme.pack.dlg.newcat.label", folder.isEmpty() ? "pack/" : "pack/" + folder + "/"), "",
                    s -> createCategory(folder, s));
                break;
            case "dir.new":
                dialog = new PromptDialog(tr("whathitme.pack.dlg.newdir"), tr("whathitme.pack.dlg.newdir.label", folder.isEmpty() ? "pack/" : "pack/" + folder + "/"), "",
                    s -> createFolder(folder, s));
                break;
            case "node.rename": {
                String cur = c != null ? c.name() : selNode != null && selNode.startsWith("dir:") ? selNode.substring(selNode.lastIndexOf('/') + 1).replace("dir:", "") : "";
                dialog = new PromptDialog(tr("whathitme.pack.dlg.rename"), tr("whathitme.pack.dlg.rename.label"), cur, this::renameSelected);
                break;
            }
            case "node.move": {
                List<String> opts = new ArrayList<>();
                opts.add("");
                for (String d : model.dirs) if (selNode == null || !selNode.startsWith("dir:") || !(d + "/").startsWith(selNode.substring(4) + "/")) opts.add(d);
                List<String> labels = new ArrayList<>();
                for (String o : opts) labels.add(o.isEmpty() ? tr("whathitme.pack.root") : o + "/");
                dialog = new ChoiceDialog(tr("whathitme.pack.dlg.movefolder"), labels, null, i -> moveSelectedTo(opts.get(i)));
                break;
            }
            case "node.up":
                moveSelected(-1);
                break;
            case "node.down":
                moveSelected(1);
                break;
            case "cat.memo":
                if (c != null) {
                    final String path = c.path;
                    dialog = new PromptDialog(tr("whathitme.pack.dlg.memo", c.name()), tr("whathitme.pack.dlg.memo.label"), c.memo, s -> setCategoryMemo(path, s));
                    ((PromptDialog) dialog).allowEmpty = true;
                }
                break;
            case "node.delete": {
                String what = c != null ? c.path : selNode != null ? selNode.substring(4) + "/" : "";
                dialog = new ConfirmDialog(tr("whathitme.pack.dlg.delete"), tr(c != null ? "whathitme.pack.dlg.delete.cat" : "whathitme.pack.dlg.delete.dir", what),
                    this::deleteSelected);
                break;
            }
            default:
                break;
        }
    }

    private List<Ent> filtered(List<Ent> all) {
        String q = search.text.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return all;
        List<Ent> out = new ArrayList<>();
        for (Ent e : all) if (label(e).toLowerCase(Locale.ROOT).contains(q) || e.memo.toLowerCase(Locale.ROOT).contains(q)) out.add(e);
        return out;
    }

    /** One-line text of an entry in the list */
    String label(Ent e) {
        return labelOf(e.value);
    }

    /** "match [n?] → name" of a rule value (personal: the fields that are set) */
    String labelOf(Object value) {
        Map<String, Object> o = Json.obj(value);
        String s = PackModel.str(o.get("match"));
        if (s.isEmpty()) s = tr("whathitme.pack.newentry");
        int n = Json.list(o.get("if")).size() + Json.list(o.get("any")).size() + Json.list(o.get("unless")).size();
        if (n > 0) s += " [" + n + "?]";
        Map<String, Object> th = Json.obj(o.get("then"));
        Map<String, Object> el = Json.obj(o.get("else"));
        String name = PackModel.str(th.get("name"));
        if (name.isEmpty()) name = PackModel.str(el.get("name"));
        if (!name.isEmpty()) s += " → " + name;
        else if (!PackModel.str(th.get("hint")).isEmpty()) s += " → " + tr("whathitme.pack.f.hint");
        if (Json.bool(th.get("ignore"), false)) s += " ⊘";
        if (!Json.bool(o.get("enabled"), true)) s = Fmt.DARK_GRAY + s;
        return s;
    }

    private void renderList(int x0, int top, int x1, int bottom, boolean back) {
        ui.panel(x0, top, x1, bottom);
        Cat c = selectedCat();
        String title = personal ? tr("whathitme.pack.personal.title") : c == null ? tr("whathitme.pack.nocat") : (c.script ? c.path : c.name());
        int y = header(title, x0, top + 1, x1, back && !personal, () -> pane = 0);
        if (c == null) {
            for (String l : LegacyText.wrap(ui.g, Fmt.GRAY + tr("whathitme.pack.nocat.hint"), x1 - x0 - 8)) {
                ui.text(l, x0 + 4, y, 0xFFFFFF);
                y += 10;
            }
            return;
        }
        if (!c.memo.isEmpty()) {
            ui.text(Fmt.DARK_AQUA + "✎ " + c.memo, x0 + 4, y, x1 - x0 - 8, 0xFFFFFF);
            if (ui.hover(x0, y, x1, y + 9)) tooltip(c.memo);
            y += 10;
        }
        if (c.error != null) {
            for (String l : LegacyText.wrap(ui.g, Fmt.RED + tr("whathitme.pack.fileerror", c.error), x1 - x0 - 8, 3)) {
                ui.text(l, x0 + 4, y, 0xFFFFFF);
                y += 10;
            }
        } else if (c.script) {
            ui.text(Fmt.LIGHT_PURPLE + tr("whathitme.pack.readonly.script"), x0 + 4, y, x1 - x0 - 8, 0xFFFFFF);
            y += 10;
        } else if (!c.enabled) {
            ui.text(Fmt.GRAY + tr("whathitme.pack.disabled"), x0 + 4, y, x1 - x0 - 8, 0xFFFFFF);
            y += 10;
        }
        if (personal) {
            String locks = personalLockNote();
            if (locks != null) {
                for (String l : LegacyText.wrap(ui.g, Fmt.GOLD + locks, x1 - x0 - 8, 2)) {
                    ui.text(l, x0 + 4, y, 0xFFFFFF);
                    y += 10;
                }
            }
        }
        ui.field("search", search, x0 + 3, y, x1 - x0 - 6, focused == search, blink, null, () -> setFocus(search));
        y += Ui.BH + 2;
        boolean canAdd = !c.readOnly() && !(personal && allPersonalLocked());
        int by = bottom - Ui.BH - 2;
        int bx = x0 + 3;
        String addLabel = tr("whathitme.pack.add");
        if (ui.buttonWidth(addLabel) + (personal ? 0 : 2 * (Ui.BH + 4 + GAP)) > x1 - x0 - 8) addLabel = "+";
        bx += small("add", addLabel, tr("whathitme.pack.add.tip"), bx, by, canAdd, this::newEntry) + GAP;
        boolean entrySel = draft != null && draft.orig != null && !draft.readOnly();
        if (!personal) {
            bx += small("entry.up", "↑", tr("whathitme.pack.btn.entryup"), bx, by, entrySel, () -> moveEntry(-1)) + GAP;
            small("entry.down", "↓", tr("whathitme.pack.btn.entrydown"), bx, by, entrySel, () -> moveEntry(1));
        }
        int listBottom = by - 2;
        List<Ent> list = filtered(entries());
        int fit = Math.max(1, (listBottom - y) / Ui.ROW);
        listScroll = Math.max(0, Math.min(listScroll, Math.max(0, list.size() - fit)));
        ui.onWheel(x0, y, x1, listBottom, d -> listScroll = Math.max(0, Math.min(Math.max(0, list.size() - fit), listScroll + d)));
        if (list.isEmpty() && (draft == null || draft.orig != null)) ui.text(Fmt.DARK_GRAY + tr(search.text.isEmpty() ? "whathitme.pack.empty" : "whathitme.pack.nomatch"), x0 + 5, y + 2, x1 - x0 - 10, 0xFFFFFF);
        int ry = y;
        for (int i = listScroll; i < list.size() && i < listScroll + fit; i++) {
            Ent e = list.get(i);
            boolean sel = draft != null && draft.orig != null && same(draft.orig, e);
            boolean over = ui.hover(x0 + 1, ry, x1 - 3, ry + Ui.ROW);
            if (sel) ui.fill(x0 + 1, ry, x1 - 3, ry + Ui.ROW, 0x5055FFFF);
            else if (over) ui.fill(x0 + 1, ry, x1 - 3, ry + Ui.ROW, 0x30FFFFFF);
            // the open entry shows what is being typed
            String lab = sel ? labelOf(draft.value()) : label(e);
            String text = (c.script ? Fmt.LIGHT_PURPLE : Fmt.WHITE) + lab.replace('§', '&') + (e.memo.isEmpty() ? "" : Fmt.DARK_AQUA + " ✎");
            if (lab.startsWith(Fmt.DARK_GRAY.toString())) text = Fmt.DARK_GRAY + Fmt.strip(lab).replace('§', '&');
            ui.text(text, x0 + 4, ry + 2, x1 - x0 - 10, 0xFFFFFF);
            final Ent fe = e;
            ui.onClick("entry:" + i, x0 + 1, ry, x1 - 3, ry + Ui.ROW, () -> selectEntry(fe));
            if (over) tooltip(Fmt.strip(lab).replace('§', '&') + (e.memo.isEmpty() ? "" : "\n" + Fmt.DARK_AQUA + e.memo));
            ry += Ui.ROW;
        }
        if (draft != null && draft.orig == null && ry + Ui.ROW <= listBottom) {
            ui.fill(x0 + 1, ry, x1 - 3, ry + Ui.ROW, 0x5055FF55);
            String lab = draft.key.text.trim().isEmpty() ? tr("whathitme.pack.newentry") : Fmt.strip(labelOf(draft.value()));
            ui.text(Fmt.GREEN + lab.replace('§', '&'), x0 + 4, ry + 2, x1 - x0 - 10, 0xFFFFFF);
        }
        ui.scrollBar(x1 - 3, y, listBottom, listScroll, fit, list.size());
    }

    private static final String[] PERSONAL_LOCKS = {"renames", "hints", "ignore"};

    private boolean allPersonalLocked() {
        for (String l : PERSONAL_LOCKS) if (!ClientCore.personalLocked(l)) return false;
        return true;
    }

    /** "Locked by the modpack: names, tips" (null = nothing locked) */
    private String personalLockNote() {
        List<String> l = new ArrayList<>();
        for (String p : PERSONAL_LOCKS) if (ClientCore.personalLocked(p)) l.add(p);
        return l.isEmpty() ? null : tr("whathitme.pack.personal.locked", String.join(", ", l));
    }

    // detail form

    private int fy;
    private int fTop;
    private int fBottom;
    private int fx;
    private int fw;
    private int fTotal;

    private boolean fits(int h) {
        return fy >= fTop && fy + h <= fBottom;
    }

    private void fLabel(String s) {
        if (fits(10)) {
            ui.text(s, fx, fy + 1, fw, 0xFFFFFF);
            frameLabels.add(Fmt.strip(s));
        }
        fy += 10;
    }

    private void fWrap(String s) {
        for (String l : LegacyText.wrap(ui.g, s, fw)) fLabel(l);
    }

    /** Wrapped label with a hover description */
    private void fWrapTip(String s, String help) {
        int y0 = fy;
        fWrap(s);
        if (ui.hover(fx, Math.max(y0, fTop), fx + fw, Math.min(fy, fBottom))) tooltip(help);
    }

    /** One-line field with an optional helper button */
    private void fField(String id, TextField f, boolean vars, boolean ro, String helper, String helpTip, Runnable onHelper) {
        int hw = helper == null ? 0 : ui.buttonWidth(helper) + GAP;
        if (fits(Ui.BH)) {
            f.editable = !ro;
            ui.field(id, f, fx, fy, fw - hw, focused == f, blink, vars ? TemplateVars::isKnown : null, () -> setFocus(f));
            shownFields.add(f);
            if (helper != null) small(id + ".helper", helper, helpTip, fx + fw - hw + GAP, fy, !ro, onHelper);
        }
        fy += Ui.BH + 2;
    }

    /** Field that wraps its text and grows; drawn only when it is fully inside the form area */
    private void fWrapField(String id, TextField f, boolean vars, boolean ro, int width) {
        f.wrap = true;
        f.editable = !ro;
        int h = f.wrapHeight(ui.g, width);
        if (fits(h)) {
            ui.fieldWrap(id, f, fx, fy, width, focused == f, blink, vars ? TemplateVars::isKnown : null, () -> setFocus(f));
            shownFields.add(f);
        }
        fy += h + 2;
    }

    private void fProblem(String p) {
        if (p == null) return;
        boolean err = p.startsWith("!");
        fWrap((err ? Fmt.RED : Fmt.GOLD) + (err ? p.substring(1) : p));
    }

    private void renderDetail(int x0, int top, int x1, int bottom, boolean back) {
        ui.panel(x0, top, x1, bottom);
        if (draft == null) {
            int y = header(tr("whathitme.pack.detail"), x0, top + 1, x1, back, () -> pane = 1);
            String help = tr(personal ? "whathitme.pack.help.personal" : "whathitme.pack.help.rules");
            for (String l : LegacyText.wrap(ui.g, Fmt.GRAY + help, x1 - x0 - 8)) {
                if (y + 10 > bottom) break;
                ui.text(l, x0 + 4, y, 0xFFFFFF);
                y += 10;
            }
            return;
        }
        boolean ro = draft.readOnly();
        String title = draft.orig == null ? tr("whathitme.pack.newentry") : tr(personal ? "whathitme.pack.personal.entry" : "whathitme.pack.rule");
        int y = header(title + (ro ? Fmt.LIGHT_PURPLE + " (" + tr("whathitme.pack.readonly") + ")" : draft.dirty() ? Fmt.YELLOW + " *" : ""), x0, top + 1, x1, back, () -> {
            if (confirmDraft()) pane = 1;
        });
        // buttons at the bottom
        List<String[]> btns = new ArrayList<>();
        btns.add(new String[] {"done", tr("whathitme.pack.done"), String.valueOf(!ro && draft.dirty())});
        btns.add(new String[] {"revert", tr("whathitme.pack.revert"), String.valueOf(!ro && draft.dirty() && draft.orig != null)});
        btns.add(new String[] {"delete", tr("whathitme.pack.delete"), String.valueOf(!ro && draft.orig != null)});
        if (!personal) btns.add(new String[] {"transfer", tr("whathitme.pack.transfer"), String.valueOf(!ro && draft.orig != null)});
        int bx = x0 + 3;
        int rowsB = 1;
        for (String[] b : btns) {
            int bw = ui.buttonWidth(b[1]);
            if (bx > x0 + 3 && bx + bw > x1 - 3) {
                bx = x0 + 3;
                rowsB++;
            }
            bx += bw + GAP;
        }
        int by = bottom - 2 - rowsB * (Ui.BH + 1);
        bx = x0 + 3;
        int row = 0;
        for (String[] b : btns) {
            int bw = Math.min(ui.buttonWidth(b[1]), x1 - x0 - 6);
            if (bx > x0 + 3 && bx + bw > x1 - 3) {
                bx = x0 + 3;
                row++;
            }
            final String id = b[0];
            ui.button("d." + id, b[1], bx, by + row * (Ui.BH + 1), bw, Boolean.parseBoolean(b[2]), () -> detailAction(id));
            bx += bw + GAP;
        }
        int formBottom = by - 2;
        // form, scrollable
        fx = x0 + 4;
        fw = x1 - x0 - 10;
        fTop = y;
        fBottom = formBottom;
        fy = y - formScroll;
        int startY = fy;
        renderForm(ro);
        fTotal = fy - startY;
        int vis = fBottom - fTop;
        int maxScroll = Math.max(0, fTotal - vis);
        formScroll = Math.max(0, Math.min(formScroll, maxScroll));
        ui.onWheel(x0, fTop, x1, fBottom, d -> formScroll = Math.max(0, Math.min(Math.max(0, fTotal - (fBottom - fTop)), formScroll + d * 12)));
        if (maxScroll > 0) ui.scrollBar(x1 - 3, fTop, fBottom, formScroll, vis, fTotal);
    }

    private void renderForm(boolean ro) {
        Draft d = draft;
        if (!banner.isEmpty()) fWrap(Fmt.RED + banner);
        if (!personal) {
            if (fits(11)) {
                ui.checkbox("f.enabled", tr("whathitme.pack.f.enabled"), fx, fy, fw, d.enabled, !ro, () -> d.enabled = !d.enabled);
                if (ui.hover(fx, fy, fx + fw, fy + 10)) tooltip(tr("whathitme.pack.f.enabled.tip"));
            }
            fy += 13;
        }
        // match key
        fWrapTip(Fmt.GRAY + tr("whathitme.pack.f.match"), tr("whathitme.pack.f.match.tip"));
        fField("f.key", d.key, false, ro, tr("whathitme.pack.builder"), tr("whathitme.pack.builder.tip"), () -> dialog = new KeyDialog(d.key.text, s -> d.key.setText(s)));
        fProblem(keyProblem(d.key.text));
        if (personal) {
            renderPersonalFields(d, ro);
        } else {
            renderConditions(d, ro);
            renderActions(d, ro);
            fLabel(Fmt.GRAY + tr("whathitme.pack.f.memo"));
            fWrapField("f.memo", d.memo, false, ro, fw);
        }
        for (String w : serverWarnings()) fWrap(Fmt.GOLD + tr("whathitme.pack.server") + " " + w);
        String err = draftError();
        // an unusable key already shows why under the field
        if (err != null && d.dirty() && !(d.orig == null && d.key.text.isEmpty()) && keyInvalid(d.key.text) == null) fWrap(Fmt.RED + err);
        renderPreview(d);
    }

    private void renderConditions(Draft d, boolean ro) {
        fy += 2;
        fWrapTip(Fmt.GRAY + tr("whathitme.pack.f.conditions") + Fmt.DARK_GRAY + " " + tr("whathitme.pack.f.optional"), tr("whathitme.pack.f.conditions.tip"));
        String[][] lists = {{"if", "whathitme.pack.f.if"}, {"any", "whathitme.pack.f.any"}, {"unless", "whathitme.pack.f.unless"}};
        for (String[] l : lists) {
            List<TextField> fields = condList(l[0]);
            if (fields.isEmpty()) continue;
            fLabel(Fmt.DARK_GRAY + tr(l[1]));
            for (int i = 0; i < fields.size(); i++) {
                TextField f = fields.get(i);
                final int idx = i;
                if (fits(Ui.BH)) {
                    f.editable = !ro;
                    ui.field("cond:" + l[0] + ":" + i, f, fx, fy, fw - 16, focused == f, blink, null, () -> setFocus(f));
                    shownFields.add(f);
                    ui.button("conddel:" + l[0] + ":" + i, "✕", fx + fw - 14, fy, 14, !ro, () -> {
                        fields.remove(idx);
                        if (focused == f) focused = null;
                    });
                }
                fy += Ui.BH + 2;
                fProblem(condProblem(f.text));
            }
        }
        if (fits(Ui.BH)) {
            String la = tr("whathitme.pack.addcond");
            String lf = tr("whathitme.pack.addcond.free");
            int aw = Math.min(fw / 2, ui.buttonWidth(la));
            ui.button("condadd", la, fx, fy, aw, !ro, () -> dialog = new CondDialog((list, s) -> condList(list).add(new TextField(s))));
            ui.button("condfree", lf, fx + aw + GAP, fy, Math.min(fw - aw - GAP, ui.buttonWidth(lf)), !ro, () -> {
                TextField nf = new TextField("");
                d.ifs.add(nf);
                setFocus(nf);
            });
        }
        fy += Ui.BH + 4;
    }

    /** The action fields: one column without conditions, "conditions met" / "not met" columns with them */
    private void renderActions(Draft d, boolean ro) {
        if (!d.hasConds()) {
            fLabel(Fmt.GOLD + tr("whathitme.pack.f.actions"));
            renderBranch("then", d.then, fx, fw, ro);
            if (!d.otherwise.isEmpty(false)) fWrap(Fmt.GOLD + tr("whathitme.pack.warn.elseignored"));
            return;
        }
        if (fw >= TWO_COLS) {
            int colW = (fw - 6) / 2;
            int x0 = fx;
            int startY = fy;
            int w0 = fw;
            fLabel(Fmt.GREEN + tr("whathitme.pack.f.met"));
            renderBranch("then", d.then, x0, colW, ro);
            int endA = fy;
            fy = startY;
            fx = x0 + colW + 6;
            fw = colW;
            if (fits(10)) ui.text(Fmt.RED + tr("whathitme.pack.f.notmet"), fx, fy + 1, fw, 0xFFFFFF);
            fy += 10;
            renderBranch("else", d.otherwise, fx, colW, ro);
            int endB = fy;
            // a thin line between the columns
            int ly0 = Math.max(startY, fTop);
            int ly1 = Math.min(Math.max(endA, endB), fBottom);
            if (ly1 > ly0) ui.fill(x0 + colW + 2, ly0, x0 + colW + 3, ly1, 0x60FFFFFF);
            fx = x0;
            fw = w0;
            fy = Math.max(endA, endB);
            return;
        }
        fLabel(Fmt.GREEN + tr("whathitme.pack.f.met"));
        renderBranch("then", d.then, fx, fw, ro);
        fy += 2;
        fLabel(Fmt.RED + tr("whathitme.pack.f.notmet"));
        renderBranch("else", d.otherwise, fx, fw, ro);
    }

    /** One branch of a rule in a column x0 .. x0 + w */
    private void renderBranch(String b, Branch br, int x0, int w, boolean ro) {
        int ox = fx;
        int ow = fw;
        fx = x0;
        fw = w;
        String p = b + ".";
        String textTip = tr("whathitme.pack.f.text.tip");
        fWrapTip(Fmt.GRAY + tr("whathitme.pack.f.name"), textTip);
        fWrapField("f." + p + "name", br.name, true, ro, fw);
        fProblem(varProblem(br.name.text));
        fWrapTip(Fmt.GRAY + tr("whathitme.pack.f.hint"), textTip);
        fWrapField("f." + p + "hint", br.hint, true, ro, fw);
        fProblem(varProblem(br.hint.text));
        fWrapTip(Fmt.GRAY + tr("whathitme.pack.f.deathmessage"), tr("whathitme.pack.f.deathmessage.tip"));
        fWrapField("f." + p + "dm", br.dm, true, ro, fw);
        fProblem(varProblem(br.dm.text));
        // ignore: not set / yes / no
        if (fits(Ui.BH)) {
            String l = tr("whathitme.pack.f.ignore");
            ui.text(Fmt.GRAY + l, fx, fy + 3, Math.max(0, fw / 2), 0xFFFFFF);
            String v = tr("whathitme.pack.f.ignore." + (br.ignore == 1 ? "yes" : br.ignore == 2 ? "no" : "unset"));
            int lw = Math.min(fw / 2, ui.width(l) + 4);
            int bw = Math.min(fw - lw, ui.buttonWidth(v + " ▾"));
            ui.button("f." + p + "ignore", v + " ▾", fx + lw, fy, bw, !ro, () -> br.ignore = (br.ignore + 1) % 3);
            if (ui.hover(fx, fy, fx + lw + bw, fy + Ui.BH)) tooltip(tr("whathitme.pack.f.ignore.tip"));
        }
        fy += Ui.BH + 2;
        fWrapTip(Fmt.GRAY + tr("whathitme.pack.f.hide"), tr("whathitme.pack.f.hide.tip"));
        List<String> names = model.hide.isEmpty() ? Arrays.asList(io.github.junjun1z.whathitme.core.data.RuleMark.HIDE_NAMES) : model.hide;
        int colW = 0;
        for (String n : names) colW = Math.max(colW, ui.width(n) + 16);
        colW = Math.min(colW, fw);
        int cols = Math.max(1, fw / Math.max(1, colW));
        for (int i = 0; i < names.size(); i += cols) {
            if (fits(11)) {
                for (int k = 0; k < cols && i + k < names.size(); k++) {
                    String n = names.get(i + k);
                    ui.checkbox("f." + p + "hide:" + n, n, fx + k * colW, fy, colW, br.hide.contains(n), !ro, () -> {
                        if (br.hide.contains(n)) br.hide.remove(n);
                        else br.hide.add(n);
                    });
                }
            }
            fy += 12;
        }
        fWrapTip(Fmt.GRAY + tr("whathitme.pack.f.commands"), tr("whathitme.pack.f.commands.tip"));
        for (int i = 0; i < br.commands.size(); i++) {
            TextField f = br.commands.get(i);
            final int idx = i;
            int y0 = fy;
            fWrapField("f." + p + "cmd:" + i, f, true, ro, fw - 16);
            if (y0 >= fTop && y0 + Ui.BH <= fBottom) ui.button("f." + p + "cmddel:" + i, "✕", fx + fw - 14, y0, 14, !ro, () -> br.commands.remove(idx));
        }
        if (fits(Ui.BH)) {
            String l = tr("whathitme.pack.addcmd");
            ui.button("f." + p + "cmdadd", l, fx, fy, Math.min(fw, ui.buttonWidth(l)), !ro, () -> {
                TextField nf = new TextField("");
                br.commands.add(nf);
                setFocus(nf);
            });
        }
        fy += Ui.BH + 2;
        if (!br.commands.isEmpty()) {
            if (fits(11)) ui.checkbox("f." + p + "once", tr("whathitme.pack.f.once"), fx, fy, fw, br.once, !ro, () -> br.once = !br.once);
            fy += 12;
            fWrap(Fmt.GRAY + tr("whathitme.pack.f.cooldown"));
            fField("f." + p + "cooldown", br.cooldown, false, ro, null, null, null);
        }
        fx = ox;
        fw = ow;
    }

    /** Personal mode: name, tip, ignore of one match key (locked ones grey and read-only) */
    private void renderPersonalFields(Draft d, boolean ro) {
        Branch br = d.then;
        boolean ln = ClientCore.personalLocked("renames");
        boolean lh = ClientCore.personalLocked("hints");
        boolean li = ClientCore.personalLocked("ignore");
        String lock = " " + Fmt.GOLD + tr("whathitme.pack.lockedbypack");
        fWrap(Fmt.GRAY + tr("whathitme.pack.f.name") + (ln ? lock : ""));
        fWrapField("f.then.name", br.name, true, ro || ln, fw);
        fWrap(Fmt.GRAY + tr("whathitme.pack.f.hint") + (lh ? lock : ""));
        fWrapField("f.then.hint", br.hint, true, ro || lh, fw);
        if (fits(11)) ui.checkbox("f.then.ignore", tr("whathitme.pack.f.ignore.personal") + (li ? lock : ""), fx, fy, fw, br.ignore == 1, !ro && !li,
            () -> br.ignore = br.ignore == 1 ? 0 : 1);
        fy += 13;
    }

    /** "For this hit it becomes ..." with the rule each field comes from (the server's /whm test) */
    private void renderPreview(Draft d) {
        fy += 4;
        if (fits(1)) ui.fill(fx, fy, fx + fw, fy + 1, 0x60FFFFFF);
        fy += 3;
        fLabel(Fmt.GOLD + tr("whathitme.pack.preview.title"));
        if (fits(Ui.BH)) {
            int x = fx;
            int x1 = fx + fw;
            String run = tr("whathitme.pack.preview.run");
            int rw = Math.min(ui.buttonWidth(run), fw / 3);
            if (!personal) {
                String as = tr("whathitme.pack.preview.as");
                int aw0 = Math.min(ui.width(as), fw / 5);
                ui.text(Fmt.GRAY + as, x, fy + 3, aw0, 0xFFFFFF);
                x += aw0 + 3;
                String who = previewAs.isEmpty() ? "-" : previewAs;
                int bw = Math.min(Math.min(80, fw / 4), ui.buttonWidth(who + " ▾"));
                ui.button("p.as", who + " ▾", x, fy, bw, !model.players.isEmpty(), () -> dialog = new ChoiceDialog(tr("whathitme.pack.preview.as"), model.players, null, i -> {
                    previewAs = model.players.get(i);
                    runPreview();
                }));
                x += bw + GAP;
                int aw = Math.max(20, x1 - x - rw - GAP);
                ui.field("p.assume", assume, x, fy, aw, focused == assume, blink, null, () -> setFocus(assume));
                shownFields.add(assume);
                if (ui.hover(x, fy, x + aw, fy + Ui.BH)) tooltip(tr("whathitme.pack.assume.tip"));
                x += aw + GAP;
            }
            ui.button("p.run", run, x1 - rw, fy, rw, !testArgs().isEmpty(), this::runPreview);
        }
        fy += Ui.BH + 2;
        if (d.dirty() && d.orig != null) fWrap(Fmt.DARK_GRAY + tr("whathitme.pack.preview.saved"));
        if (testArgs().isEmpty()) fWrap(Fmt.DARK_GRAY + tr("whathitme.pack.preview.nokey"));
        else if (previewLines.isEmpty()) fWrap(Fmt.DARK_GRAY + tr("whathitme.pack.preview.empty"));
        for (String l : previewLines) {
            // chat separator lines are cut to the width instead of wrapping into a stub line
            String plain = Fmt.strip(l);
            if (plain.length() > 3 && plain.replace("=", "").isEmpty()) fLabel(LegacyText.trim(ui.g, l, fw));
            else fWrap(l);
        }
    }

    private void detailAction(String id) {
        switch (id) {
            case "done":
                done();
                break;
            case "revert":
                revert();
                break;
            case "delete": {
                dialog = new ConfirmDialog(tr("whathitme.pack.dlg.delentry"), tr("whathitme.pack.dlg.delentry.text", draft == null || draft.orig == null ? "" : Fmt.strip(label(draft.orig))),
                    this::deleteEntry);
                break;
            }
            case "transfer": {
                List<String> paths = new ArrayList<>();
                List<String> labels = new ArrayList<>();
                for (Cat c : model.files()) {
                    if (c.readOnly() || draft == null || draft.orig == null || c.path.equals(draft.orig.cat.path)) continue;
                    paths.add(c.path);
                    labels.add(c.path);
                }
                dialog = new ChoiceDialog(tr("whathitme.pack.dlg.transfer"), labels, null, i -> transferEntry(paths.get(i)));
                break;
            }
            default:
                break;
        }
    }

    // ------------------------------------------------------------ Settings tab

    /** Settings of a group (display, tracking, layout) */
    static List<Setting> groupSettings(String group) {
        List<Setting> out = new ArrayList<>();
        for (Setting s : WhmConfig.allSettings()) {
            String c = s.category;
            String g = WhmConfig.CAT_DISPLAY.equals(c) ? "display" : WhmConfig.CAT_LAYOUT.equals(c) ? "layout" : "tracking";
            if (g.equals(group)) out.add(s);
        }
        return out;
    }

    /** One row of the Settings tab: kind (group, setting, command, personal, output, varhead, var), group, name */
    private static final class SRow {
        final String kind;
        final String group;
        final String name;

        SRow(String kind, String group, String name) {
            this.kind = kind;
            this.group = group;
            this.name = name;
        }

        /** Lock key ({@link PackSettings#isLocked}), null = no lock */
        String lockKey() {
            switch (kind) {
                case "setting":
                    return name;
                case "personal":
                    return "personal." + name;
                case "output":
                    return "templates." + name;
                default:
                    return null;
            }
        }
    }

    private List<SRow> groupRows(String g) {
        List<SRow> out = new ArrayList<>();
        switch (g) {
            case "commands":
                for (String c : PackSettings.COMMANDS) out.add(new SRow("command", g, c));
                for (String c : PackSettings.FIXED_OP) out.add(new SRow("fixed", g, c));
                break;
            case "personal":
                for (String c : PackSettings.PERSONAL) out.add(new SRow("personal", g, c));
                break;
            case "templates":
                for (String o : Template.OUTPUTS) out.add(new SRow("output", g, o));
                break;
            default:
                for (Setting s : groupSettings(g)) out.add(new SRow("setting", g, s.key));
        }
        return out;
    }

    private String rowLabel(SRow r) {
        switch (r.kind) {
            case "command":
            case "fixed":
                return "/whm " + r.name;
            case "personal":
            case "output":
                return r.name;
            case "var":
                return "{" + r.name + "}";
            default:
                return r.name;
        }
    }

    private String rowHelp(SRow r) {
        switch (r.kind) {
            case "setting": {
                Setting s = WhmConfig.setting(r.name);
                return s == null ? "" : ConfigEditor.settingDesc(s) + "\n" + Fmt.GRAY + tr("whathitme.pack.set.default", s.def);
            }
            case "command":
                return ConfigEditor.commandDesc(r.name, tr("whathitme.pack.set.command.tip", r.name));
            case "fixed":
                return ConfigEditor.commandDesc(r.name, tr("whathitme.pack.access.fixed.tip"));
            case "personal":
                return tr("whathitme.pack.set.personal." + r.name) + "\n" + Fmt.GRAY + tr("whathitme.pack.set.personal.tip");
            case "output":
                return tr("whathitme.pack.set.output." + r.name) + "\n" + Fmt.GRAY + tr("whathitme.pack.set.output.tip");
            case "var":
                return TemplateEditor.describe(r.name);
            default:
                return "";
        }
    }

    private boolean matches(SRow r, String q) {
        return q.isEmpty() || r.name.toLowerCase(Locale.ROOT).contains(q) || rowLabel(r).toLowerCase(Locale.ROOT).contains(q);
    }

    /** The visible rows: group headers, then the rows of open groups (all matching rows while searching) */
    private List<SRow> settingRows() {
        String q = search.text.trim().toLowerCase(Locale.ROOT);
        List<SRow> out = new ArrayList<>();
        for (String g : GROUPS) {
            List<SRow> rows = groupRows(g);
            List<SRow> vars = new ArrayList<>();
            if ("templates".equals(g)) {
                for (String v : TemplateEditor.varItems()) if (!v.startsWith("#")) vars.add(new SRow("var", g, v));
            }
            List<SRow> hits = new ArrayList<>();
            for (SRow r : rows) if (matches(r, q)) hits.add(r);
            List<SRow> varHits = new ArrayList<>();
            for (SRow r : vars) if (matches(r, q)) varHits.add(r);
            if (!q.isEmpty() && hits.isEmpty() && varHits.isEmpty()) continue;
            out.add(new SRow("group", g, g));
            if (!q.isEmpty() || expanded.contains(g)) {
                out.addAll(hits);
                if (!varHits.isEmpty()) {
                    out.add(new SRow("varhead", g, "vars"));
                    out.addAll(varHits);
                }
            }
        }
        return out;
    }

    private boolean locked(SRow r) {
        String k = r.lockKey();
        return k != null && model.packSettings.isLocked(k);
    }

    /** Lock change of one row */
    private Map<String, Object> lockChange(SRow r, boolean on) {
        switch (r.kind) {
            case "setting":
                return change("kind", "setting", "key", r.name, "locked", on);
            case "command":
                return change("kind", "lock", "group", "commands", "name", r.name, "on", on);
            case "personal":
                return change("kind", "lock", "group", "personal", "name", r.name, "on", on);
            default:
                return change("kind", "lock", "group", "templates", "name", r.name, "on", on);
        }
    }

    /** Locks (or unlocks when everything is locked) every row of a group */
    public void lockGroup(String g) {
        if ("commands".equals(g)) return; // commands have an access choice per row
        List<SRow> rows = groupRows(g);
        boolean all = true;
        for (SRow r : rows) if (!locked(r)) all = false;
        List<Map<String, Object>> changes = new ArrayList<>();
        for (SRow r : rows) if (locked(r) == all) changes.add(lockChange(r, !all));
        sendSettings(changes);
    }

    public void toggleGroup(String g) {
        if (!expanded.remove(g)) expanded.add(g);
        settingsScroll = Math.max(0, settingsScroll);
    }

    public boolean groupOpen(String g) {
        return expanded.contains(g);
    }

    private String numberKey(TextField f) {
        for (Map.Entry<String, TextField> e : numberFields.entrySet()) if (e.getValue() == f) return e.getKey();
        return null;
    }

    private void applyNumber(TextField f) {
        String key = numberKey(f);
        if (key == null) return;
        PackSettings.Value v = model.packSettings.value(key);
        String cur = v == null || v.value == null ? "" : v.value;
        String t = f.text.trim();
        if (t.equals(cur)) return;
        setSettingValue(key, t.isEmpty() ? null : t);
    }

    private void renderSettings(int x0, int top, int x1, int bottom) {
        ui.panel(x0, top, x1, bottom);
        int y = header(tr("whathitme.pack.settings.title"), x0, top + 1, x1, false, null);
        for (String l : LegacyText.wrap(ui.g, Fmt.DARK_GRAY + tr("whathitme.pack.settings.help"), x1 - x0 - 8, 2)) {
            ui.text(l, x0 + 4, y, 0xFFFFFF);
            y += 10;
        }
        int lockX = x1 - 17;
        String lockHead = tr("whathitme.pack.set.lock");
        int sw = Math.max(40, x1 - x0 - 10 - Math.max(ui.width(lockHead), 20) - 6);
        ui.field("search", search, x0 + 3, y, sw, focused == search, blink, null, () -> setFocus(search));
        ui.text(Fmt.GRAY + lockHead, x1 - 4 - ui.width(lockHead), y + 3, 0xFFFFFF);
        y += Ui.BH + 3;
        List<SRow> rows = settingRows();
        int listTop = y;
        int fit = Math.max(1, (bottom - 2 - listTop) / SROW);
        settingsScroll = Math.max(0, Math.min(settingsScroll, Math.max(0, rows.size() - fit)));
        ui.onWheel(x0, listTop, x1, bottom, d -> settingsScroll = Math.max(0, Math.min(Math.max(0, rows.size() - fit), settingsScroll + d)));
        int ry = listTop;
        for (int i = settingsScroll; i < rows.size() && i < settingsScroll + fit; i++) {
            SRow r = rows.get(i);
            renderSettingRow(r, x0, ry, x1, lockX);
            ry += SROW;
        }
        ui.scrollBar(x1 - 3, listTop, bottom - 2, settingsScroll, fit, rows.size());
    }

    private void renderSettingRow(SRow r, int x0, int ry, int x1, int lockX) {
        boolean over = ui.hover(x0 + 1, ry, x1 - 3, ry + SROW);
        switch (r.kind) {
            case "group": {
                ui.fill(x0 + 1, ry, x1 - 3, ry + SROW - 1, over ? 0x50FFFFFF : 0x30FFFFFF);
                List<SRow> rows = groupRows(r.group);
                boolean cmds = "commands".equals(r.group);
                int n = 0;
                int total = 0;
                for (SRow x : rows) {
                    if (cmds) {
                        if (!"command".equals(x.kind)) continue;
                        total++;
                        if (model.packSettings.commandSet(x.name) || model.packSettings.condition("command." + x.name) != null) n++;
                    } else {
                        total++;
                        if (locked(x)) n++;
                    }
                }
                boolean open = expanded.contains(r.group) || !search.text.trim().isEmpty();
                String count = tr(cmds ? "whathitme.pack.set.changedcount" : "whathitme.pack.set.lockedcount", n, total);
                String label = Fmt.GOLD + (open ? "▾ " : "▸ ") + tr("whathitme.pack.set.group." + r.group) + Fmt.DARK_GRAY + "  " + count;
                ui.text(label, x0 + 4, ry + 3, lockX - x0 - 10, 0xFFFFFF);
                ui.onClick("sgroup:" + r.group, x0 + 1, ry, lockX - 2, ry + SROW, () -> toggleGroup(r.group));
                if (cmds) return;
                boolean all = n == rows.size();
                ui.checkbox("slockall:" + r.group, "", lockX, ry + 2, 12, all, true, () -> lockGroup(r.group));
                if (ui.hover(lockX, ry, lockX + 12, ry + SROW)) tooltip(tr(all ? "whathitme.pack.set.unlockall" : "whathitme.pack.set.lockall"));
                return;
            }
            case "varhead": {
                ui.text(Fmt.AQUA + tr("whathitme.pack.set.vars"), x0 + 10, ry + 3, x1 - x0 - 16, 0xFFFFFF);
                if (over) tooltip(tr("whathitme.pack.set.vars.tip"));
                return;
            }
            default:
                break;
        }
        if (over) ui.fill(x0 + 1, ry, x1 - 3, ry + SROW, 0x20FFFFFF);
        int labelX = x0 + 12;
        int valueRight = lockX - 4;
        int vx = valueRight;
        boolean isLocked = locked(r);
        // spec 8: display switches and command locks can depend on the player's progress
        String condKey = "setting".equals(r.kind) && "display".equals(r.group) ? r.name : "command".equals(r.kind) ? "command." + r.name : null;
        PackSettings.Cond cond = condKey == null ? null : model.packSettings.condition(condKey);
        if (r.lockKey() != null) {
            final boolean lk = isLocked;
            ui.checkbox("slock:" + r.lockKey(), "", lockX, ry + 2, 12, lk, cond == null, () -> sendSettings(Collections.singletonList(lockChange(r, !lk))));
            if (ui.hover(lockX, ry, lockX + 12, ry + SROW)) tooltip(tr(cond != null ? "whathitme.pack.set.condlock.tip" : lk ? "whathitme.pack.set.locked.tip" : "whathitme.pack.set.unlocked.tip"));
        }
        if (condKey != null) {
            String cl = cond == null ? "if" : "if " + (cond.conds.every().size());
            int cw = Math.max(14, ui.width(cl) + 6);
            valueRight -= cw;
            final String ck = condKey;
            ui.button("scond:" + condKey, (cond == null ? "" : Fmt.AQUA.toString()) + cl, valueRight, ry, cw, true, () -> dialog = new SettingCondDialog(ck));
            if (ui.hover(valueRight, ry, valueRight + cw, ry + Ui.BH)) tooltip(tr("whathitme.pack.set.cond.tip"));
            valueRight -= GAP;
            vx = valueRight;
        }
        String color = Fmt.WHITE.toString();
        if (cond != null) {
            String sum = tr("whathitme.pack.set.cond.summary");
            int sw = Math.min(ui.width(sum), Math.max(0, (valueRight - x0) / 3));
            vx = valueRight - sw;
            ui.text(Fmt.AQUA + sum, vx, ry + 3, sw, 0xFFFFFF);
            color = Fmt.AQUA.toString();
        } else if ("setting".equals(r.kind)) {
            vx = renderValue(r.name, x0, ry, valueRight);
            PackSettings.Value v = model.packSettings.value(r.name);
            if (v == null || v.value == null) color = Fmt.GRAY.toString();
        } else if ("command".equals(r.kind)) {
            String a = model.packSettings.access(r.name);
            String l = accessLabel(a) + " ▾";
            int bw = Math.min(ui.buttonWidth(l), Math.max(40, (valueRight - x0) / 2));
            vx = valueRight - bw;
            List<String> levels = PackSettings.levels(r.name);
            List<String> labels = new ArrayList<>();
            for (String lv : levels) labels.add(accessLabel(lv));
            ui.button("saccess:" + r.name, (model.packSettings.commandSet(r.name) ? "" : Fmt.GRAY.toString()) + l, vx, ry, bw, true,
                () -> dialog = new ChoiceDialog("/whm " + r.name, labels, null, i -> setCommandAccess(r.name, levels.get(i))));
            if (ui.hover(vx, ry, vx + bw, ry + Ui.BH)) tooltip(tr("whathitme.pack.access.tip", accessLabel(PackSettings.defaultAccess(r.name))));
            if (PackSettings.NONE.equals(a)) color = Fmt.YELLOW.toString();
            else if (PackSettings.OP.equals(a) && !PackSettings.ADMIN.contains(r.name)) color = Fmt.YELLOW.toString();
        } else if ("fixed".equals(r.kind)) {
            String l = tr("whathitme.pack.access.fixed");
            int fw = Math.min(ui.width(l), Math.max(40, (valueRight - x0) / 2));
            vx = valueRight - fw;
            ui.text(Fmt.DARK_GRAY + l, vx, ry + 3, fw, 0xFFFFFF);
            if (ui.hover(vx, ry, vx + fw, ry + SROW)) tooltip(tr("whathitme.pack.access.fixed.tip"));
            color = Fmt.GRAY.toString();
        } else if ("var".equals(r.kind)) {
            boolean off = model.packSettings.variableOff(r.name);
            String l = tr(off ? "whathitme.pack.off" : "whathitme.pack.on");
            int cw = 12 + ui.width(l) + 3;
            vx = valueRight - cw;
            ui.checkbox("svar:" + r.name, l, vx, ry + 2, cw, !off, true, () -> setVariableOff(r.name, !off));
            if (off) color = Fmt.DARK_GRAY.toString();
        }
        if (cond == null && isLocked && !"setting".equals(r.kind)) color = Fmt.YELLOW.toString();
        ui.text(color + rowLabel(r), labelX, ry + 3, Math.max(0, vx - labelX - 4), 0xFFFFFF);
        if (ui.hover(labelX, ry, vx - 2, ry + SROW)) tooltip(rowHelp(r));
    }

    /** Value control of a setting row, right aligned at x1; returns its left edge */
    private int renderValue(String key, int x0, int ry, int x1) {
        Setting s = WhmConfig.setting(key);
        if (s == null) return x1;
        PackSettings.Value v = model.packSettings.value(key);
        boolean set = v != null && v.value != null;
        String cur = set ? v.value : s.def;
        int x = x1;
        if (set) {
            x -= 12;
            ui.button("sclear:" + key, "↺", x, ry, 12, true, () -> setSettingValue(key, null));
            if (ui.hover(x, ry, x + 12, ry + Ui.BH)) tooltip(tr("whathitme.pack.set.clear", s.def));
            x -= GAP;
        }
        switch (s.type) {
            case BOOLEAN: {
                boolean on = Boolean.parseBoolean(cur);
                String l = tr(on ? "whathitme.pack.on" : "whathitme.pack.off");
                int cw = 12 + ui.width(l) + 3;
                x -= cw;
                ui.checkbox("sval:" + key, (set ? "" : Fmt.GRAY.toString()) + l, x, ry + 2, cw, on, true, () -> setSettingValue(key, String.valueOf(!on)));
                return x;
            }
            case STRING:
                if (s.valid != null && s.valid.length > 0) {
                    String l = cur + " ▾";
                    int bw = Math.min(ui.buttonWidth(l), Math.max(30, (x1 - x0) / 3));
                    x -= bw;
                    List<String> valid = Arrays.asList(s.valid);
                    ui.button("sval:" + key, l, x, ry, bw, true, () -> dialog = new ChoiceDialog(key, valid, null, i -> setSettingValue(key, valid.get(i))));
                    return x;
                }
                // fall through: free text
            default: {
                TextField f = numberFields.get(key);
                if (f == null) {
                    f = new TextField("");
                    numberFields.put(key, f);
                }
                if (focused != f) {
                    f.setText(set ? cur : "");
                }
                f.placeholder = s.def;
                int fw0 = Math.min(56, Math.max(30, (x1 - x0) / 5));
                x -= fw0;
                final TextField ff = f;
                ui.field("sval:" + key, f, x, ry, fw0, focused == f, blink, null, () -> setFocus(ff));
                shownFields.add(f);
                if (ui.hover(x, ry, x + fw0, ry + Ui.BH)) {
                    tooltip(s.type == Setting.Type.STRING ? tr("whathitme.pack.set.default", s.def)
                        : tr("whathitme.pack.settings.range", Json.str(s.min, ""), Json.str(s.max, ""), s.def));
                }
                return x;
            }
        }
    }

    /** Scrolls the Settings tab so the row of a key is the first one (self-test, screenshots) */
    public void scrollSettingsTo(String key) {
        List<SRow> rows = settingRows();
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).name.equals(key) && !"group".equals(rows.get(i).kind)) settingsScroll = i;
    }

    /** Number field of a setting (self-test) */
    public TextField settingField(String key) {
        return numberFields.get(key);
    }

    // ------------------------------------------------------------ Templates tab

    private void renderTemplates(int x0, int top, int x1, int bottom) {
        ui.panel(x0, top, x1, bottom);
        int y = header(tr("whathitme.pack.templates.title"), x0, top + 1, x1, false, null);
        for (String l : LegacyText.wrap(ui.g, Fmt.DARK_GRAY + tr("whathitme.pack.templates.help"), x1 - x0 - 8, 3)) {
            ui.text(l, x0 + 4, y, 0xFFFFFF);
            y += 10;
        }
        int lockX = x1 - 17;
        String lockHead = tr("whathitme.pack.set.lock");
        ui.text(Fmt.GRAY + lockHead, x1 - 4 - ui.width(lockHead), y, 0xFFFFFF);
        y += 11;
        int rowH = 25;
        int listTop = y;
        int fit = Math.max(1, (bottom - 2 - listTop) / rowH);
        int total = Template.OUTPUTS.length;
        templatesScroll = Math.max(0, Math.min(templatesScroll, Math.max(0, total - fit)));
        ui.onWheel(x0, listTop, x1, bottom, d -> templatesScroll = Math.max(0, Math.min(Math.max(0, total - fit), templatesScroll + d)));
        int ry = listTop;
        for (int i = templatesScroll; i < total && i < templatesScroll + fit; i++) {
            String o = Template.OUTPUTS[i];
            if (ui.hover(x0 + 1, ry, x1 - 3, ry + rowH - 1)) ui.fill(x0 + 1, ry, x1 - 3, ry + rowH - 1, 0x20FFFFFF);
            boolean lk = model.packSettings.templateLocked(o);
            ui.checkbox("tlock:" + o, "", lockX, ry + 2, 12, lk, true, () -> setLock("templates", o, !lk));
            if (ui.hover(lockX, ry, lockX + 12, ry + 12)) tooltip(tr("whathitme.pack.set.output.tip"));
            Object[] cur = model.packTemplate(o);
            String le = tr("whathitme.pack.templates.edit");
            String lr = tr("whathitme.pack.templates.reset");
            int ew = ui.buttonWidth(le);
            int rw = ui.buttonWidth(lr);
            int bx = lockX - 4 - rw;
            ui.button("treset:" + o, lr, bx, ry, rw, cur != null, () -> setPackTemplate(o, null));
            if (ui.hover(bx, ry, bx + rw, ry + Ui.BH)) tooltip(tr("whathitme.pack.templates.reset.tip"));
            bx -= GAP + ew;
            ui.button("tedit:" + o, le, bx, ry, ew, true, () -> editTemplate(o));
            ui.text((lk ? Fmt.YELLOW : Fmt.GOLD) + tr("whathitme.editor.out." + o), x0 + 5, ry + 3, Math.max(0, bx - x0 - 9), 0xFFFFFF);
            String src;
            if (cur == null) src = Fmt.DARK_GRAY + tr("whathitme.pack.templates.builtin");
            else {
                @SuppressWarnings("unchecked")
                List<String> lines = (List<String>) cur[0];
                src = Fmt.GRAY + tr("whathitme.pack.templates.from", cur[1], lines.size());
            }
            if (lk) src += Fmt.YELLOW + "  " + tr("whathitme.pack.templates.locked");
            ui.text(src, x0 + 5, ry + 14, Math.max(0, lockX - x0 - 9), 0xFFFFFF);
            ry += rowH;
        }
        ui.scrollBar(x1 - 3, listTop, bottom - 2, templatesScroll, fit, total);
    }

    // ------------------------------------------------------------ dialogs

    /** A modal box in the middle of the screen */
    abstract class Dialog {
        final String title;
        TextField focus;
        int x0;
        int y0;
        int x1;
        int y1;

        Dialog(String title) {
            this.title = title;
        }

        /** Preferred size */
        int prefW() {
            return 300;
        }

        int prefH() {
            return 120;
        }

        void render(int w, int h) {
            int dw = Math.min(w - 8, prefW());
            int dh = Math.min(h - 8, prefH());
            x0 = (w - dw) / 2;
            y0 = (h - dh) / 2;
            x1 = x0 + dw;
            y1 = y0 + dh;
            ui.fill(x0 - 1, y0 - 1, x1 + 1, y1 + 1, 0xFFC0A040);
            ui.fill(x0, y0, x1, y1, 0xF0181822);
            ui.text(Fmt.GOLD + title, x0 + 5, y0 + 4, dw - 10, 0xFFFFFF);
            ui.onClick("dlg.blocker", 0, 0, w, h, () -> {});
            ui.onClick("dlg.body", x0, y0, x1, y1, () -> focus = null);
            body(x0 + 5, y0 + 16, x1 - 5, y1 - Ui.BH - 6);
            // OK / Cancel
            String ok = okLabel();
            int cw = ui.buttonWidth(tr("whathitme.pack.cancel"));
            ui.button("dlg.cancel", tr("whathitme.pack.cancel"), x1 - 5 - cw, y1 - Ui.BH - 4, cw, true, this::cancel);
            if (ok != null) {
                int ow = Math.min(ui.buttonWidth(ok), dw - cw - 14);
                ui.button("dlg.ok", ok, x1 - 5 - cw - GAP - ow, y1 - Ui.BH - 4, ow, okEnabled(), this::ok);
            }
        }

        String okLabel() {
            return tr("whathitme.pack.ok");
        }

        boolean okEnabled() {
            return true;
        }

        abstract void body(int x0, int y0, int x1, int y1);

        void ok() {
            dialog = null;
        }

        void cancel() {
            dialog = back;
        }

        /** Dialog shown again after this one (a picker opened from another dialog), null = none */
        Dialog back;

        boolean key(int key, boolean ctrl, boolean shift) {
            if (key == TemplateEditor.K_ESCAPE) {
                cancel();
                return true;
            }
            if (key == TemplateEditor.K_ENTER) {
                if (okLabel() != null && okEnabled()) ok();
                return true;
            }
            return focus != null && focus.key(key, ctrl, shift);
        }

        boolean typed(char c) {
            if (focus == null) return false;
            focus.typed(c);
            changed();
            return true;
        }

        void changed() {}

        void field(String id, TextField f, int x, int y, int w) {
            ui.field(id, f, x, y, w, focus == f, blink, null, () -> focus = f);
        }
    }

    final class PromptDialog extends Dialog {
        final String label;
        final TextField input;
        final Consumer<String> done;
        boolean allowEmpty;

        PromptDialog(String title, String label, String initial, Consumer<String> done) {
            super(title);
            this.label = label;
            this.input = new TextField(initial);
            this.done = done;
            focus = input;
        }

        @Override
        int prefH() {
            return 74;
        }

        @Override
        boolean okEnabled() {
            return allowEmpty || !input.text.trim().isEmpty();
        }

        @Override
        void body(int x0, int y0, int x1, int y1) {
            ui.text(Fmt.GRAY + label, x0, y0 + 2, x1 - x0, 0xFFFFFF);
            field("dlg.input", input, x0, y0 + 13, x1 - x0);
        }

        @Override
        void ok() {
            dialog = null;
            done.accept(input.text.trim());
        }
    }

    final class ConfirmDialog extends Dialog {
        final String text;
        final Runnable yes;

        ConfirmDialog(String title, String text, Runnable yes) {
            super(title);
            this.text = text;
            this.yes = yes;
        }

        @Override
        int prefH() {
            return 80;
        }

        @Override
        void body(int x0, int y0, int x1, int y1) {
            int y = y0 + 2;
            for (String l : LegacyText.wrap(ui.g, Fmt.WHITE + text, x1 - x0)) {
                if (y + 9 > y1) break;
                ui.text(l, x0, y, 0xFFFFFF);
                y += 10;
            }
        }

        @Override
        void ok() {
            dialog = null;
            yes.run();
        }
    }

    /** Convert / delete the 1.3 entries: the files and keys, what happens, OK runs it on the server */
    final class LegacyDialog extends Dialog {
        final boolean delete;
        final ListBox box;

        LegacyDialog(boolean delete) {
            super(tr(delete ? "whathitme.pack.legacy.delete.title" : "whathitme.pack.legacy.convert.title"));
            this.delete = delete;
            List<String[]> rows = new ArrayList<>();
            for (String[] f : model.legacy) rows.add(new String[] {f[0], f[1]});
            box = new ListBox("legacy", rows);
        }

        @Override
        int prefW() {
            return 340;
        }

        @Override
        int prefH() {
            return 190;
        }

        @Override
        String okLabel() {
            return tr(delete ? "whathitme.pack.legacy.delete.ok" : "whathitme.pack.legacy.convert.ok");
        }

        @Override
        void body(int x0, int y0, int x1, int y1) {
            int y = y0;
            List<String> top = LegacyText.wrap(ui.g, Fmt.WHITE + tr(delete ? "whathitme.pack.legacy.delete.text" : "whathitme.pack.legacy.convert.text"), x1 - x0, 3);
            for (String l : top) {
                ui.text(l, x0, y, 0xFFFFFF);
                y += 10;
            }
            List<String> warn = LegacyText.wrap(ui.g, (delete ? Fmt.RED : Fmt.GOLD) + tr(delete ? "whathitme.pack.legacy.delete.warn" : "whathitme.pack.legacy.convert.warn"), x1 - x0, 2);
            int listBottom = y1 - warn.size() * 10 - 2;
            box.render(this, x0, y + 1, x1, Math.max(y + 12, listBottom), i -> {}, false);
            int wy = Math.max(y + 14, listBottom + 2);
            for (String l : warn) {
                ui.text(l, x0, wy, 0xFFFFFF);
                wy += 10;
            }
        }

        @Override
        void ok() {
            dialog = null;
            if (delete) legacyDelete();
            else legacyConvert();
        }
    }

    /** A searchable, scrollable list of rows {label, detail} */
    final class ListBox {
        final List<String[]> rows;
        final TextField filter = new TextField("");
        int scroll;
        int selected = -1;
        final String id;
        /** Extra filter by row index (filter buttons), null = none */
        IntPredicate keep;

        ListBox(String id, List<String[]> rows) {
            this.id = id;
            this.rows = rows;
            filter.placeholder = tr("whathitme.pack.search");
        }

        List<Integer> visible() {
            String q = filter.text.trim().toLowerCase(Locale.ROOT);
            List<Integer> out = new ArrayList<>();
            for (int i = 0; i < rows.size(); i++) {
                if (keep != null && !keep.test(i)) continue;
                String[] r = rows.get(i);
                if (q.isEmpty()) out.add(i);
                else {
                    boolean hit = false;
                    for (int k = 0; k < Math.min(2, r.length); k++) if (r[k] != null && r[k].toLowerCase(Locale.ROOT).contains(q)) hit = true;
                    if (hit) out.add(i);
                }
            }
            return out;
        }

        /** Draws the filter field and the list; pick: called with the row index on a click */
        void render(Dialog d, int x0, int y0, int x1, int y1, Consumer<Integer> pick, boolean withFilter) {
            int y = y0;
            if (withFilter) {
                d.field(id + ".filter", filter, x0, y, x1 - x0);
                y += Ui.BH + 2;
            }
            list(x0, y, x1, y1, pick);
        }

        void list(int x0, int y, int x1, int y1, Consumer<Integer> pick) {
            ui.fill(x0, y, x1, y1, 0x60000000);
            List<Integer> vis = visible();
            int fit = Math.max(1, (y1 - y - 2) / Ui.ROW);
            scroll = Math.max(0, Math.min(scroll, Math.max(0, vis.size() - fit)));
            ui.onWheel(x0, y, x1, y1, dd -> scroll = Math.max(0, Math.min(Math.max(0, vis.size() - fit), scroll + dd)));
            int ry = y + 1;
            for (int k = scroll; k < vis.size() && k < scroll + fit; k++) {
                int i = vis.get(k);
                String[] r = rows.get(i);
                boolean over = ui.hover(x0, ry, x1 - 3, ry + Ui.ROW);
                if (i == selected) ui.fill(x0, ry, x1 - 3, ry + Ui.ROW, 0x5055FFFF);
                else if (over) ui.fill(x0, ry, x1 - 3, ry + Ui.ROW, 0x30FFFFFF);
                String main = Fmt.WHITE + r[0];
                String extra = r.length > 1 && r[1] != null && !r[1].isEmpty() ? Fmt.DARK_GRAY + "  " + r[1] : "";
                ui.text(main + extra, x0 + 3, ry + 2, x1 - x0 - 8, 0xFFFFFF);
                ui.onClick(id + ":" + k, x0, ry, x1 - 3, ry + Ui.ROW, () -> {
                    selected = i;
                    pick.accept(i);
                });
                ry += Ui.ROW;
            }
            if (vis.isEmpty()) ui.text(Fmt.DARK_GRAY + tr("whathitme.pack.nomatch"), x0 + 3, y + 3, x1 - x0 - 6, 0xFFFFFF);
            ui.scrollBar(x1 - 3, y + 1, y1 - 1, scroll, fit, vis.size());
        }
    }

    final class ChoiceDialog extends Dialog {
        final ListBox box;
        final Consumer<Integer> pick;

        ChoiceDialog(String title, List<String> labels, List<String> details, Consumer<Integer> pick) {
            super(title);
            List<String[]> rows = new ArrayList<>();
            for (int i = 0; i < labels.size(); i++) rows.add(new String[] {labels.get(i), details == null ? "" : details.get(i)});
            box = new ListBox("choice", rows);
            this.pick = pick;
            focus = box.filter;
        }

        @Override
        int prefH() {
            return 200;
        }

        @Override
        String okLabel() {
            return null;
        }

        @Override
        void body(int x0, int y0, int x1, int y1) {
            box.render(this, x0, y0, x1, y1, i -> {
                dialog = null;
                pick.accept(i);
            }, box.rows.size() > 6);
        }
    }

    /** One list of the match-key picker: rows {id, name, mod, flags}, the part of the key it fills, its filter kinds */
    final class PickList {
        final String id;
        final List<String[]> raw;
        final ListBox box;
        /** Filter names and their bits (empty = no kind filter) */
        final String[] kinds;
        final int[] bits;
        int kind = -1;
        String mod = "";

        PickList(String id, List<String[]> raw, String[] kinds, int[] bits) {
            this.id = id;
            this.raw = raw;
            this.kinds = kinds;
            this.bits = bits;
            List<String[]> rows = new ArrayList<>();
            for (String[] r : raw) rows.add(new String[] {r[0], (r[1].isEmpty() || r[1].equals(r[0]) ? "" : r[1]) + (r[2].isEmpty() ? "" : " [" + r[2] + "]")});
            box = new ListBox("k" + id, rows);
            box.keep = i -> {
                String[] r = raw.get(i);
                if (!mod.isEmpty() && !mod.equals(r[2])) return false;
                if (kind < 0) return true;
                int f = (int) Json.num(r.length > 3 ? r[3] : "0", 0);
                return (f & bits[kind]) != 0;
            };
        }

        List<String> mods() {
            Set<String> s = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
            for (String[] r : raw) if (!r[2].isEmpty()) s.add(r[2]);
            return new ArrayList<>(s);
        }
    }

    /** Match-key builder: damage id, mob, item and dimension from the server's lists with filters, wildcards */
    final class KeyDialog extends Dialog {
        final Consumer<String> done;
        final PickList[] lists;
        int at;
        boolean modMenu;
        ListBox modBox;
        final TextField dmg = new TextField("");
        final TextField ent = new TextField("");
        final TextField item = new TextField("");
        final TextField dim = new TextField("");
        final TextField result = new TextField("");

        KeyDialog(String initial, Consumer<String> done) {
            super(tr("whathitme.pack.builder.title"));
            this.done = done;
            lists = new PickList[] {
                new PickList("damage", model.damage, new String[] {"fire", "magic", "explosion", "projectile", "bypass"},
                    new int[] {DamageRecord.FIRE, DamageRecord.MAGIC, DamageRecord.EXPLOSION, DamageRecord.PROJECTILE, DamageRecord.BYPASS_ARMOR}),
                new PickList("mobs", model.mobs, EditorLists.MOB_KINDS,
                    new int[] {EditorLists.MOB_BOSS, EditorLists.MOB_HOSTILE, EditorLists.MOB_NEUTRAL, EditorLists.MOB_PASSIVE}),
                new PickList("items", model.items, EditorLists.ITEM_KINDS,
                    new int[] {EditorLists.ITEM_WEAPON, EditorLists.ITEM_ARMOR, EditorLists.ITEM_TOOL, EditorLists.ITEM_FOOD, EditorLists.ITEM_BLOCK}),
                new PickList("dims", model.dims, new String[0], new int[0])};
            MatchKey mk = MatchKey.parse(initial);
            for (int i = 0; i < mk.size(); i++) {
                String v = mk.value(i);
                switch (mk.kind(i)) {
                    case MatchKey.ITEM: item.setText(v); break;
                    case MatchKey.DIM: dim.setText(v); break;
                    case MatchKey.ENTITY: ent.setText(v); break;
                    default: if (dmg.text.isEmpty()) dmg.setText(v);
                }
            }
            dmg.placeholder = tr("whathitme.pack.builder.dmg");
            ent.placeholder = tr("whathitme.pack.builder.ent");
            item.placeholder = tr("whathitme.pack.builder.item");
            dim.placeholder = tr("whathitme.pack.builder.dim");
            focus = lists[0].box.filter;
            build();
        }

        PickList cur() {
            return lists[at];
        }

        TextField part() {
            return at == 0 ? dmg : at == 1 ? ent : at == 2 ? item : dim;
        }

        void build() {
            StringBuilder sb = new StringBuilder();
            if (!dmg.text.trim().isEmpty()) sb.append(dmg.text.trim());
            if (!ent.text.trim().isEmpty()) sb.append(sb.length() == 0 ? "*@" : "@").append(ent.text.trim());
            if (!item.text.trim().isEmpty()) sb.append(sb.length() == 0 ? "" : " ").append("@item:").append(item.text.trim());
            if (!dim.text.trim().isEmpty()) sb.append(sb.length() == 0 ? "" : " ").append("@dim:").append(dim.text.trim());
            result.setText(sb.toString());
        }

        /** Shows another list (damage 0, mobs 1, items 2, dimensions 3) */
        void show(int i) {
            at = i;
            modMenu = false;
            focus = cur().box.filter;
        }

        /** Mod filter of the shown list ("" = all) */
        void setMod(String mod) {
            cur().mod = mod;
            cur().box.scroll = 0;
            modMenu = false;
            focus = cur().box.filter;
        }

        /** Kind filter of the shown list (-1 = all) */
        void setKind(int k) {
            cur().kind = k;
            cur().box.scroll = 0;
        }

        @Override
        int prefW() {
            return 380;
        }

        @Override
        int prefH() {
            return 300;
        }

        @Override
        void changed() {
            if (focus != result) build();
        }

        @Override
        boolean key(int key, boolean ctrl, boolean shift) {
            if (key == TemplateEditor.K_ESCAPE && modMenu) {
                modMenu = false;
                return true;
            }
            boolean r = super.key(key, ctrl, shift);
            if (dialog == this && focus != null && focus != result && key != TemplateEditor.K_ENTER) build();
            return r;
        }

        @Override
        void body(int x0, int y0, int x1, int y1) {
            // list tabs
            int x = x0;
            int y = y0;
            String[] names = {"damage", "mobs", "items", "dims"};
            for (int i = 0; i < names.length; i++) {
                String l = tr("whathitme.pack.builder." + names[i]);
                int bw = Math.min(ui.width(l) + 10, (x1 - x0) / 4 - GAP);
                final int idx = i;
                ui.tab("kb." + names[i], l, x, y, bw, at == i, () -> show(idx));
                x += bw + GAP;
            }
            y += Ui.BH + 3;
            PickList pl = cur();
            // search + mod filter
            String ml = (pl.mod.isEmpty() ? tr("whathitme.pack.builder.allmods") : pl.mod) + " ▾";
            int mw = Math.min(ui.buttonWidth(ml), (x1 - x0) / 3);
            field("kb.filter", pl.box.filter, x0, y, x1 - x0 - mw - GAP);
            ui.button("kb.modfilter", ml, x1 - mw, y, mw, true, () -> {
                modMenu = !modMenu;
                if (modMenu) {
                    List<String[]> rows = new ArrayList<>();
                    rows.add(new String[] {tr("whathitme.pack.builder.allmods"), ""});
                    for (String m : pl.mods()) rows.add(new String[] {m, ""});
                    modBox = new ListBox("kbmod", rows);
                    focus = modBox.filter;
                }
            });
            y += Ui.BH + 2;
            // kind filter buttons
            if (pl.kinds.length > 0) {
                int bx = x0;
                List<String> labels = new ArrayList<>();
                labels.add(tr("whathitme.pack.builder.kind.all"));
                for (String k : pl.kinds) labels.add(tr("whathitme.pack.builder.kind." + k));
                for (int i = 0; i < labels.size(); i++) {
                    String l = labels.get(i);
                    int bw = Math.min(ui.width(l) + 8, x1 - x0);
                    if (bx > x0 && bx + bw > x1) {
                        bx = x0;
                        y += Ui.BH + 1;
                    }
                    final int k = i - 1;
                    ui.tab("kb.kind:" + (k < 0 ? "all" : pl.kinds[k]), l, bx, y, bw, pl.kind == k, () -> setKind(k));
                    bx += bw + 1;
                }
                y += Ui.BH + 2;
            }
            int partsH = 3 * (Ui.BH + 2) + 32;
            int listBottom = Math.max(y + 24, y1 - partsH);
            if (modMenu && modBox != null) {
                modBox.render(this, x0, y, x1, listBottom, i -> setMod(i == 0 ? "" : modBox.rows.get(i)[0]), true);
            } else if (pl.raw.isEmpty()) {
                ui.fill(x0, y, x1, listBottom, 0x60000000);
                int ty = y + 3;
                for (String l : LegacyText.wrap(ui.g, Fmt.GRAY + tr("whathitme.pack.builder.nolist"), x1 - x0 - 8, 3)) {
                    ui.text(l, x0 + 4, ty, 0xFFFFFF);
                    ty += 10;
                }
            } else {
                pl.box.list(x0, y, x1, listBottom, i -> {
                    part().setText(pl.raw.get(i)[0]);
                    build();
                });
            }
            y = listBottom + 2;
            // wildcard buttons for the selected row's mod
            int bx = x0;
            int sel = pl.box.selected;
            String selId = sel >= 0 && sel < pl.raw.size() ? pl.raw.get(sel)[0] : "";
            // nothing picked in the filtered list: the mod of the mod filter (its first row)
            if (!pl.mod.isEmpty()) {
                List<Integer> vis = pl.box.visible();
                if (!vis.isEmpty() && !vis.contains(sel)) selId = pl.raw.get(vis.get(0))[0];
            }
            String mod = selId.indexOf(':') > 0 ? selId.substring(0, selId.indexOf(':')) : "";
            final String fmod = mod;
            bx += ui.button("kb.any", "*", bx, y, 16, true, () -> {
                part().setText("*");
                build();
            }) + GAP;
            String lm = fmod.isEmpty() ? tr("whathitme.pack.builder.modall") : fmod + ":*";
            int lmw = Math.min(ui.buttonWidth(lm), (x1 - x0) / 3);
            bx += ui.button("kb.mod", lm, bx, y, lmw, !fmod.isEmpty(), () -> {
                part().setText(fmod + ":*");
                build();
            }) + GAP;
            String lmob = "mob:" + (fmod.isEmpty() || at != 1 ? "*" : fmod + ":*");
            int lmobw = Math.min(ui.buttonWidth(lmob), (x1 - x0) / 4);
            bx += ui.button("kb.mobany", lmob, bx, y, lmobw, true, () -> {
                dmg.setText(lmob);
                build();
            }) + GAP;
            String lc = tr("whathitme.pack.builder.clear");
            ui.button("kb.clear", lc, bx, y, Math.min(ui.buttonWidth(lc), Math.max(10, x1 - bx)), true, () -> {
                dmg.setText("");
                ent.setText("");
                item.setText("");
                dim.setText("");
                build();
            });
            y += Ui.BH + 2;
            int hw = (x1 - x0 - GAP) / 2;
            field("kb.dmg", dmg, x0, y, hw);
            field("kb.ent", ent, x0 + hw + GAP, y, hw);
            y += Ui.BH + 2;
            field("kb.item", item, x0, y, hw);
            field("kb.dim", dim, x0 + hw + GAP, y, hw);
            y += Ui.BH + 2;
            ui.text(Fmt.GRAY + tr("whathitme.pack.builder.result") + " " + Fmt.AQUA + result.text, x0, y + 1, x1 - x0, 0xFFFFFF);
            // why the built key can never match, while typing
            String bad = keyInvalid(result.text);
            if (bad != null) {
                int ly = y + 11;
                for (String l : LegacyText.wrap(ui.g, Fmt.RED + bad.substring(1), x1 - x0, 2)) {
                    ui.text(l, x0, ly, x1 - x0, 0xFFFFFF);
                    ly += 10;
                }
            }
        }

        /** Why the built key can never match (self-test), null = it can match */
        String problem() {
            String bad = keyInvalid(result.text);
            return bad == null ? null : bad.substring(1);
        }

        @Override
        boolean okEnabled() {
            return !result.text.trim().isEmpty();
        }

        @Override
        void ok() {
            dialog = null;
            done.accept(result.text.trim());
        }
    }

    /** Condition picker: prefix, value from the server's lists (or typed), negation, score comparison, list */
    final class CondDialog extends Dialog {
        final BiConsumer<String, String> done;
        final List<String> prefixes = new ArrayList<>(Conditions.prefixes());
        int prefix;
        boolean negate;
        final TextField value = new TextField("");
        final TextField number = new TextField("1");
        int op;
        final String[] ops = {">=", ">", "<=", "<", "=", "!="};
        /** Condition list: if (all of), any (one of), unless (none of) */
        String list = "if";
        ListBox box;

        CondDialog(BiConsumer<String, String> done) {
            super(tr("whathitme.pack.cond.title"));
            this.done = done;
            value.placeholder = tr("whathitme.pack.cond.value");
            pick(0);
        }

        void pick(int i) {
            prefix = i;
            List<String[]> rows = new ArrayList<>();
            for (String s : model.conds.getOrDefault(prefixes.get(i), Collections.<String>emptyList())) {
                String[] p = s.split("\t", 2);
                rows.add(new String[] {p[0], p.length > 1 ? p[1] : ""});
            }
            box = new ListBox("cv", rows);
            focus = box.filter;
        }

        String result() {
            String p = prefixes.get(prefix);
            String v = value.text.trim();
            if (v.isEmpty()) return "";
            if ("score".equals(p)) v = v + ops[op] + number.text.trim();
            return (negate ? "!" : "") + p + ":" + v;
        }

        @Override
        int prefW() {
            return 360;
        }

        @Override
        int prefH() {
            return 260;
        }

        @Override
        boolean okEnabled() {
            return !result().isEmpty();
        }

        @Override
        void body(int x0, int y0, int x1, int y1) {
            int listW = Math.min(100, (x1 - x0) / 3);
            int bottomH = (Ui.BH + 2) * 3 + 12;
            ui.fill(x0, y0, x0 + listW, y1 - bottomH, 0x60000000);
            int ry = y0 + 1;
            for (int i = 0; i < prefixes.size(); i++) {
                if (ry + Ui.ROW > y1 - bottomH) break;
                String p = prefixes.get(i);
                String problem = model.condProblems.get(p);
                boolean bad = problem != null && !problem.isEmpty();
                boolean sel = i == prefix;
                if (sel) ui.fill(x0, ry, x0 + listW, ry + Ui.ROW, 0x5055FFFF);
                else if (ui.hover(x0, ry, x0 + listW, ry + Ui.ROW)) ui.fill(x0, ry, x0 + listW, ry + Ui.ROW, 0x30FFFFFF);
                ui.text((bad ? Fmt.DARK_GRAY : Fmt.WHITE) + p, x0 + 3, ry + 2, listW - 6, 0xFFFFFF);
                final int idx = i;
                ui.onClick("cp:" + p, x0, ry, x0 + listW, ry + Ui.ROW, () -> pick(idx));
                if (ui.hover(x0, ry, x0 + listW, ry + Ui.ROW)) tooltip(bad ? problem : tr("whathitme.pack.cond.help." + p));
                ry += Ui.ROW;
            }
            int x = x0 + listW + 4;
            box.render(this, x, y0, x1, y1 - bottomH, i -> value.setText(box.rows.get(i)[0]), true);
            int y = y1 - bottomH + 2;
            String p = prefixes.get(prefix);
            String neg = tr("whathitme.pack.cond.negate");
            int nw = Math.min(12 + ui.width(neg) + 3, (x1 - x0) / 3);
            ui.checkbox("cp.negate", neg, x0, y + 2, nw, negate, true, () -> negate = !negate);
            int vx = x0 + nw + 4;
            if ("score".equals(p)) {
                int vw = Math.max(40, (x1 - vx) - 70);
                field("cp.value", value, vx, y, vw);
                ui.button("cp.op", ops[op], vx + vw + GAP, y, 20, true, () -> op = (op + 1) % ops.length);
                field("cp.number", number, vx + vw + GAP + 22, y, x1 - (vx + vw + GAP + 22));
            } else {
                field("cp.value", value, vx, y, x1 - vx);
            }
            y += Ui.BH + 2;
            // which list the condition goes to
            int bx = x0;
            for (String l : new String[] {"if", "any", "unless"}) {
                String lab = tr("whathitme.pack.cond.list." + l);
                int bw = Math.min(ui.width(lab) + 10, (x1 - x0) / 3 - GAP);
                ui.tab("cp.list:" + l, lab, bx, y, bw, list.equals(l), () -> list = l);
                bx += bw + GAP;
            }
            y += Ui.BH + 2;
            String problem = model.condProblems.get(p);
            String res = result();
            ui.text(Fmt.GRAY + tr("whathitme.pack.builder.result") + " " + Fmt.AQUA + (res.isEmpty() ? "-" : res)
                + (problem != null && !problem.isEmpty() ? Fmt.GOLD + "  " + problem : ""), x0, y + 1, x1 - x0, 0xFFFFFF);
        }

        @Override
        void ok() {
            dialog = back;
            done.accept(list, result());
        }
    }

    /** Unlock conditions of a display switch or command lock (spec 8): conditions, met / not met state, message */
    final class SettingCondDialog extends Dialog {
        final String key;
        final boolean command;
        final List<TextField> conds = new ArrayList<>();
        final List<String> lists = new ArrayList<>();
        /** Value when met / not met: 0 not set, 1 on, 2 off (display switches); commands: index in the access levels */
        int value;
        int elseValue;
        final List<String> levels;
        boolean locked;
        boolean elseLocked;
        final TextField message = new TextField("");
        final boolean existed;

        SettingCondDialog(String key) {
            super(tr("whathitme.pack.set.cond.title", key));
            this.key = key;
            this.command = key.startsWith("command.");
            levels = command ? PackSettings.levels(key.substring(8)) : java.util.Collections.<String>emptyList();
            PackSettings.Cond c = model.packSettings.condition(key);
            existed = c != null;
            message.placeholder = tr("whathitme.pack.set.cond.message.placeholder");
            if (c != null) {
                for (io.github.junjun1z.whathitme.core.rules.Condition x : c.conds.all) add("if", x.raw);
                for (io.github.junjun1z.whathitme.core.rules.Condition x : c.conds.any) add("any", x.raw);
                for (io.github.junjun1z.whathitme.core.rules.Condition x : c.conds.unless) add("unless", x.raw);
                value = command ? levelIndex(c.value, 0) : tri(c.value);
                elseValue = command ? levelIndex(c.elseValue, levels.size() - 1) : tri(c.elseValue);
                locked = c.locked;
                elseLocked = c.elseLocked;
                message.setText(c.message == null ? "" : c.message);
            } else if (command) {
                // typical use: nobody may use the command until the condition is met
                value = 0;
                elseValue = levels.size() - 1;
            } else {
                value = 1;
                locked = true;
                elseValue = 2;
                elseLocked = true;
            }
        }

        private int tri(String v) {
            return v == null ? 0 : Boolean.parseBoolean(v) ? 1 : 2;
        }

        private int levelIndex(String v, int def) {
            int i = v == null ? -1 : levels.indexOf(v);
            return i < 0 ? def : i;
        }

        void add(String list, String text) {
            lists.add(list);
            conds.add(new TextField(text));
        }

        @Override
        int prefW() {
            return 340;
        }

        @Override
        int prefH() {
            return 250;
        }

        @Override
        boolean okEnabled() {
            for (TextField f : conds) if (!f.text.trim().isEmpty()) return true;
            return false;
        }

        Map<String, Object> rule() {
            Map<String, Object> o = new LinkedHashMap<>();
            for (String l : new String[] {"if", "any", "unless"}) {
                List<Object> v = new ArrayList<>();
                for (int i = 0; i < conds.size(); i++) if (lists.get(i).equals(l) && !conds.get(i).text.trim().isEmpty()) v.add(conds.get(i).text.trim());
                if (!v.isEmpty()) o.put(l, v);
            }
            if (command) o.put("value", levels.get(value));
            else if (value != 0) o.put("value", value == 1);
            if (!command && locked) o.put("locked", true);
            Map<String, Object> els = new LinkedHashMap<>();
            if (command) els.put("value", levels.get(elseValue));
            else if (elseValue != 0) els.put("value", elseValue == 1);
            if (!command && elseLocked) els.put("locked", true);
            if (!els.isEmpty()) o.put("else", els);
            if (!message.text.trim().isEmpty()) o.put("message", message.text.trim());
            return o;
        }

        private int stateRow(String id, String label, int x0, int y, int x1, int v, boolean lk, java.util.function.IntConsumer setV, Runnable toggleLock) {
            int lw = Math.min(ui.width(label) + 4, (x1 - x0) / 3);
            ui.text(label, x0, y + 3, lw, 0xFFFFFF);
            int x = x0 + lw;
            if (command) {
                String vl = accessLabel(levels.get(v)) + " ▾";
                int bw = Math.min(ui.buttonWidth(vl), x1 - x);
                ui.button(id + ".value", vl, x, y, bw, true, () -> setV.accept((v + 1) % levels.size()));
                return y + Ui.BH + 2;
            }
            String vl = tr("whathitme.pack.set.cond.value." + (v == 1 ? "on" : v == 2 ? "off" : "unset")) + " ▾";
            int bw = Math.min(ui.buttonWidth(vl), (x1 - x) / 2);
            ui.button(id + ".value", vl, x, y, bw, true, () -> setV.accept((v + 1) % 3));
            x += bw + 4;
            ui.checkbox(id + ".locked", tr("whathitme.pack.set.lock"), x, y + 2, Math.max(12, x1 - x), lk, true, toggleLock);
            return y + Ui.BH + 2;
        }

        @Override
        void body(int x0, int y0, int x1, int y1) {
            int y = y0;
            for (String l : LegacyText.wrap(ui.g, Fmt.GRAY + tr(command ? "whathitme.pack.set.cond.help.cmd" : "whathitme.pack.set.cond.help"), x1 - x0, 2)) {
                ui.text(l, x0, y, 0xFFFFFF);
                y += 10;
            }
            int bottomH = 3 * (Ui.BH + 2) + 12;
            int condBottom = y1 - bottomH - Ui.BH - 4;
            for (int i = 0; i < conds.size(); i++) {
                if (y + Ui.BH > condBottom) break;
                final int idx = i;
                String lab = tr("whathitme.pack.cond.list." + lists.get(i));
                int lw = Math.min(ui.width(lab) + 4, (x1 - x0) / 4);
                ui.text(Fmt.DARK_GRAY + lab, x0, y + 3, lw, 0xFFFFFF);
                field("scd.cond:" + i, conds.get(i), x0 + lw, y, x1 - x0 - lw - 16);
                ui.button("scd.del:" + i, "✕", x1 - 14, y, 14, true, () -> {
                    if (focus == conds.get(idx)) focus = null;
                    conds.remove(idx);
                    lists.remove(idx);
                });
                y += Ui.BH + 2;
            }
            String la = tr("whathitme.pack.addcond");
            String lf = tr("whathitme.pack.addcond.free");
            int aw = Math.min(ui.buttonWidth(la), (x1 - x0) / 2);
            final SettingCondDialog me = this;
            ui.button("scd.add", la, x0, y, aw, true, () -> {
                CondDialog cd = new CondDialog((list, c) -> add(list, c));
                cd.back = me;
                dialog = cd;
            });
            ui.button("scd.free", lf, x0 + aw + GAP, y, Math.min(ui.buttonWidth(lf), x1 - x0 - aw - GAP), true, () -> {
                add("if", "");
                focus = conds.get(conds.size() - 1);
            });
            y = Math.max(y + Ui.BH + 4, y1 - bottomH);
            y = stateRow("scd.met", Fmt.GREEN + tr("whathitme.pack.f.met"), x0, y, x1, value, locked, v -> value = v, () -> locked = !locked);
            y = stateRow("scd.notmet", Fmt.RED + tr("whathitme.pack.f.notmet"), x0, y, x1, elseValue, elseLocked, v -> elseValue = v, () -> elseLocked = !elseLocked);
            String ml = tr("whathitme.pack.set.cond.message");
            int mw = Math.min(ui.width(ml) + 4, (x1 - x0) / 3);
            ui.text(Fmt.GRAY + ml, x0, y + 3, mw, 0xFFFFFF);
            field("scd.message", message, x0 + mw, y, x1 - x0 - mw);
            if (existed) {
                String lr = tr("whathitme.pack.set.cond.remove");
                int rw = Math.min(ui.buttonWidth(lr), (x1 - x0) / 3);
                ui.button("scd.remove", lr, x0, this.y1 - Ui.BH - 4, rw, true, () -> {
                    dialog = null;
                    setSettingCondition(key, null);
                });
            }
        }

        @Override
        void ok() {
            dialog = null;
            setSettingCondition(key, rule());
        }
    }

    /** Unlock conditions of a display switch or "command.&lt;name&gt;" (rule null = remove them) */
    public void setSettingCondition(String key, Map<String, Object> rule) {
        Map<String, Object> c = change("kind", "condition", "key", key);
        c.put("rule", rule);
        sendSettings(Collections.singletonList(c));
    }

    /** Opens the unlock condition dialog of a row (self-test, screenshots) */
    public void openSettingCondition(String key) {
        dialog = new SettingCondDialog(key);
    }

    // ------------------------------------------------------------ self-test helpers

    /** Opens the condition picker (self-test, screenshots); the condition goes to the chosen list */
    public void openConditionPicker() {
        if (draft != null) dialog = new CondDialog((list, s) -> condList(list).add(new TextField(s)));
    }

    /** Opens the match-key builder for the key of the open entry (self-test, screenshots) */
    public void openKeyBuilder() {
        if (draft != null) {
            final Draft d = draft;
            dialog = new KeyDialog(d.key.text, s -> d.key.setText(s));
        }
    }

    /** In the open match-key builder: show list i (0 damage, 1 mobs, 2 items, 3 dimensions), mod and kind filter */
    public void keyBuilderShow(int list, String mod, int kind) {
        if (!(dialog instanceof KeyDialog)) return;
        KeyDialog k = (KeyDialog) dialog;
        k.show(list);
        k.setMod(mod == null ? "" : mod);
        k.setKind(kind);
    }

    /** Ids the open match-key builder lists with its filters (self-test) */
    public List<String> keyBuilderRows() {
        List<String> out = new ArrayList<>();
        if (!(dialog instanceof KeyDialog)) return out;
        PickList pl = ((KeyDialog) dialog).cur();
        for (int i : pl.box.visible()) out.add(pl.raw.get(i)[0]);
        return out;
    }

    /** Text field of the shown list in the open match-key builder, null without one (self-test) */
    public TextField keyBuilderPart() {
        return dialog instanceof KeyDialog ? ((KeyDialog) dialog).part() : null;
    }

    /** Result line of the open match-key builder, null without one (self-test) */
    public String keyBuilderResult() {
        return dialog instanceof KeyDialog ? ((KeyDialog) dialog).result.text : null;
    }

    /** Why the result of the open match-key builder can never match, null = fine or no builder (self-test) */
    public String keyBuilderProblem() {
        return dialog instanceof KeyDialog ? ((KeyDialog) dialog).problem() : null;
    }

    /** Picks a row of the open match-key builder by id (self-test) */
    public void keyBuilderPick(String id) {
        if (!(dialog instanceof KeyDialog)) return;
        KeyDialog k = (KeyDialog) dialog;
        PickList pl = k.cur();
        for (int i = 0; i < pl.raw.size(); i++) {
            if (pl.raw.get(i)[0].equals(id)) {
                pl.box.selected = i;
                k.part().setText(id);
                k.build();
                return;
            }
        }
    }

    public void openTreeAction(String id) {
        treeAction(id);
    }

    /** Types into the focused field of the open dialog (self-test) */
    public void dialogType(String s) {
        if (dialog == null) return;
        for (char c : s.toCharArray()) dialog.typed(c);
    }

    public void dialogOk() {
        if (dialog != null && dialog.okLabel() != null && dialog.okEnabled()) dialog.ok();
    }

    public void dialogCancel() {
        if (dialog != null) dialog.cancel();
    }

    /** Picks row i of the list of an open choice dialog (self-test) */
    public void dialogPick(String label) {
        if (dialog instanceof ChoiceDialog) {
            ChoiceDialog c = (ChoiceDialog) dialog;
            for (int i = 0; i < c.box.rows.size(); i++) {
                if (c.box.rows.get(i)[0].equals(label)) {
                    dialog = null;
                    c.pick.accept(i);
                    return;
                }
            }
        }
    }

    /** The rule form always shows the preview in 2.0 (kept for the self-test) */
    public void togglePreview(boolean on) {}

    public void setPreviewAs(String player, String assumeText) {
        previewAs = player == null ? "" : player;
        assume.setText(assumeText == null ? "" : assumeText);
    }

    /** The open rule has a condition row (two action columns) */
    public boolean draftHasConditions() {
        return draft != null && draft.hasConds();
    }

    /** The list text of the open entry as it is typed (self-test) */
    public String draftLabel() {
        return draft == null ? "" : Fmt.strip(labelOf(draft.value()));
    }

    /** Scrolls the rule form (self-test screenshots) */
    public void scrollForm(int px) {
        formScroll = Math.max(0, px);
    }

    /** Number of pixels the form needs in the last frame (layout checks) */
    public int formHeight() {
        return fTotal;
    }

    /** The visible pane in narrow windows (0 tree, 1 list, 2 detail) */
    public int pane() {
        return pane;
    }
}
