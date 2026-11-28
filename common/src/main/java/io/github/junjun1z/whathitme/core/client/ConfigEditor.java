package io.github.junjun1z.whathitme.core.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import io.github.junjun1z.whathitme.core.Safe;
import io.github.junjun1z.whathitme.core.config.PackSettings;
import io.github.junjun1z.whathitme.core.config.Setting;
import io.github.junjun1z.whathitme.core.config.WhmConfig;
import io.github.junjun1z.whathitme.core.data.Json;
import io.github.junjun1z.whathitme.core.text.Fmt;
import io.github.junjun1z.whathitme.core.text.Msg;

/**
 * /whm config, What Hit Me? 2.0: the player's own settings in the look of the Settings tab of /whm pack. Groups
 * (display, tracking, layout, read-only command / personal locks, world / server file), one row per setting with its
 * value control and a reset to the modpack default. Rows the modpack locked are grey and read-only ("locked by the
 * modpack"); rows with unlock conditions show the value the server decided for the player. Changes are saved at once.
 * The same screen is opened by the loader's config button; Templates... and Pack editor... open their editors inside.
 */
public final class ConfigEditor implements CoreScreen {

    /** Groups in display order */
    public static final String[] GROUPS = {"display", "tracking", "layout", "commands", "personal", "server"};
    private static final int M = 4;
    private static final int GAP = 2;
    private static final int SROW = 14;

    /** The screen drawn last and not closed (self-test), null when none */
    public static volatile ConfigEditor current;

    /** One row: kind group, setting, command, personal, note; base = file of a setting row */
    static final class Row {
        final String kind;
        final String group;
        final String key;
        final WhmConfig.Base base;

        Row(String kind, String group, String key, WhmConfig.Base base) {
            this.kind = kind;
            this.group = group;
            this.key = key;
            this.base = base;
        }

        /** Field / area id part: "key" for the personal file, "common:key" for the world / server file */
        String id() {
            if ("command".equals(kind) || "personal".equals(kind)) return kind + "." + key;
            return base != null && base == WhmConfig.common ? "common:" + key : key;
        }
    }

    private final Ui ui = new Ui();
    private final TextField search = new TextField("");
    private final Map<String, TextField> fields = new HashMap<>();
    private final Set<String> expanded = new HashSet<>(Arrays.asList("display"));
    private TextField focused;
    private CoreScreen child;
    private boolean close;
    private int scroll;
    private int fitNow = 1;
    private Gfx lastG;
    private int lastW;
    private int lastH;
    private final long opened = System.currentTimeMillis();
    private boolean blink;
    private List<String> tip;
    private String status = "";
    private boolean statusOk = true;
    private long statusAt;
    /** Open choice list: row id and values, null = none */
    private Row choiceRow;
    private List<String> choiceValues;

    public ConfigEditor() {
        search.placeholder = tr("whathitme.pack.search");
    }

    private static String tr(String key, Object... args) {
        return Msg.LOCAL.text(key, args);
    }

    /** Description of a setting in the game language (the English file comment when not translated) */
    public static String settingDesc(Setting s) {
        String k = "whathitme.setting." + s.key;
        return Msg.LOCAL.has(k) ? tr(k) : s.comment;
    }

    /** Help line of a lockable command, then the given lock line */
    static String commandDesc(String cmd, String lockLine) {
        String k = "whathitme.help." + cmd;
        return Msg.LOCAL.has(k) ? "/whm " + cmd + " " + tr(k) + "\n" + Fmt.GRAY + lockLine : lockLine;
    }

    // ------------------------------------------------------------ state

    /** World / server file rows can be changed: single player (operator) or a server without the mod (own fallback) */
    static boolean commonEditable() {
        ClientPort p = ClientCore.port;
        if (p == null) return false;
        if (!ClientCore.serverHasMod) return true;
        return Safe.get("singleplayer", p::isSingleplayer, false) && ClientCore.op();
    }

    /** The world / server file on this client is the one in use (not a dedicated server with the mod) */
    static boolean commonLocal() {
        ClientPort p = ClientCore.port;
        return p != null && (!ClientCore.serverHasMod || Safe.get("singleplayer", p::isSingleplayer, false));
    }

    private static boolean locked(Row r) {
        if ("setting".equals(r.kind)) return r.base.lockedByPack(r.key);
        if ("command".equals(r.kind)) return WhmConfig.settings().commandLocked(r.key);
        if ("personal".equals(r.kind)) return WhmConfig.settings().personalLocked(r.key);
        return false;
    }

    /** TRUE / FALSE = decided by the player's progress (met / not met), null = no conditions */
    private static Boolean progress(Row r) {
        if ("setting".equals(r.kind)) return r.base == WhmConfig.client ? r.base.progress(r.key) : null;
        if ("command".equals(r.kind)) return WhmConfig.settings().progress("command." + r.key);
        return null;
    }

    private static boolean editable(Row r) {
        if (!"setting".equals(r.kind) || locked(r) || progress(r) != null) return false;
        return r.base != WhmConfig.common || commonEditable();
    }

    /**
     * State of the row of a key ("common:key" = world / server file, "command.name", "personal.name"): "locked", "progress" (not met yet), "unlocked"
     * (conditions met), "editable", "readonly"; null when there is no such row
     */
    public String rowState(String key) {
        Row r = find(key);
        if (r == null) return null;
        Boolean pr = progress(r);
        if (locked(r) && pr == null) return "locked";
        if (pr != null) return pr ? "unlocked" : "progress";
        return editable(r) ? "editable" : "readonly";
    }

    private Row find(String id) {
        for (String g : GROUPS) for (Row r : groupRows(g)) if (!"note".equals(r.kind) && r.id().equals(id)) return r;
        return null;
    }

    // ------------------------------------------------------------ rows

    private static List<Setting> fileSettings(WhmConfig.Base b, String group) {
        List<Setting> out = new ArrayList<>();
        if (b == null) return out;
        for (Setting s : b.settings()) {
            if (s.isList()) continue;
            String c = s.category;
            String g = WhmConfig.CAT_DISPLAY.equals(c) ? "display" : WhmConfig.CAT_LAYOUT.equals(c) ? "layout" : "tracking";
            if (group == null || g.equals(group)) out.add(s);
        }
        return out;
    }

    List<Row> groupRows(String g) {
        List<Row> out = new ArrayList<>();
        switch (g) {
            case "commands":
                for (String c : PackSettings.COMMANDS) {
                    // operator-only commands are not shown to other players
                    if (PackSettings.OP.equals(WhmConfig.settings().access(c)) && !ClientCore.op()) continue;
                    out.add(new Row("command", g, c, null));
                }
                break;
            case "personal":
                for (String c : PackSettings.PERSONAL) out.add(new Row("personal", g, c, null));
                break;
            case "server":
                if (!commonLocal()) out.add(new Row("note", g, "remote", null));
                else for (Setting s : fileSettings(WhmConfig.common, null)) out.add(new Row("setting", g, s.key, WhmConfig.common));
                break;
            default:
                for (Setting s : fileSettings(WhmConfig.client, g)) out.add(new Row("setting", g, s.key, WhmConfig.client));
        }
        return out;
    }

    private String rowLabel(Row r) {
        switch (r.kind) {
            case "command":
                return "/whm " + r.key;
            case "personal":
                return r.key;
            case "note":
                return tr("whathitme.config.server.remote");
            default:
                return r.key;
        }
    }

    private String rowHelp(Row r) {
        switch (r.kind) {
            case "setting": {
                Setting s = r.base.byKey().get(r.key);
                if (s == null) return "";
                String h = settingDesc(s) + "\n" + Fmt.GRAY + tr("whathitme.pack.set.default", s.def);
                if (r.base.packHasValue(s)) h += "\n" + Fmt.GRAY + tr("whathitme.config.packvalue", r.base.packDefault(s));
                return h;
            }
            case "command":
                return commandDesc(r.key, tr("whathitme.config.command.tip", r.key));
            case "personal":
                return tr("whathitme.pack.set.personal." + r.key) + "\n" + Fmt.GRAY + tr("whathitme.pack.set.personal.tip");
            case "note":
                return tr("whathitme.config.server.remote");
            default:
                return "";
        }
    }

    private boolean matches(Row r, String q) {
        return q.isEmpty() || r.key.toLowerCase(Locale.ROOT).contains(q) || rowLabel(r).toLowerCase(Locale.ROOT).contains(q);
    }

    /** Visible rows: group headers, then the rows of open groups (every matching row while searching) */
    List<Row> rows() {
        String q = search.text.trim().toLowerCase(Locale.ROOT);
        List<Row> out = new ArrayList<>();
        for (String g : GROUPS) {
            List<Row> hits = new ArrayList<>();
            for (Row r : groupRows(g)) if (matches(r, q)) hits.add(r);
            if (!q.isEmpty() && hits.isEmpty()) continue;
            out.add(new Row("group", g, g, null));
            if (!q.isEmpty() || expanded.contains(g)) out.addAll(hits);
        }
        return out;
    }

    // ------------------------------------------------------------ changes

    private void flash(String text, boolean ok) {
        status = text;
        statusOk = ok;
        statusAt = System.currentTimeMillis();
    }

    /** Stores a value of a setting row (key or "common:key"), as the controls do; false when refused */
    public boolean setValue(String id, String value) {
        Row r = find(id);
        return r != null && apply(r, value);
    }

    private boolean apply(Row r, String value) {
        if (!editable(r)) {
            flash(tr(progress(r) != null ? "whathitme.config.progress" : "whathitme.config.locked", r.key), false);
            return false;
        }
        String res;
        if (r.base == WhmConfig.common && ClientCore.serverHasMod) {
            // single player: the integrated server saves it and sends the new switches
            Setting s = r.base.byKey().get(r.key);
            if (s == null || WhmConfig.normalize(s, value) == null) res = "invalid";
            else {
                ClientCore.port.sendServerCommand("whm config " + r.key + " " + WhmConfig.normalize(s, value));
                res = null;
            }
        } else res = call(() -> r.base.set(r.key, value));
        if (res == null) {
            flash(tr("whathitme.config.set", r.key, WhmConfig.normalize(r.base.byKey().get(r.key), value)), true);
            return true;
        }
        flash(tr("progress".equals(res) ? "whathitme.config.progress" : "locked".equals(res) ? "whathitme.config.locked" : "whathitme.config.invalid", r.key, value), false);
        return false;
    }

    /** Runs a config change: null = done, otherwise the refusal ("invalid" on an error) */
    private static String call(java.util.function.Supplier<String> change) {
        try {
            return change.get();
        } catch (RuntimeException e) {
            Safe.warn("config screen", e);
            return "invalid";
        }
    }

    /** Back to the modpack default (or the built-in default) of a setting row; false when refused */
    public boolean reset(String id) {
        Row r = find(id);
        if (r == null || !editable(r)) return false;
        Setting s = r.base.byKey().get(r.key);
        if (r.base == WhmConfig.common && ClientCore.serverHasMod) return apply(r, r.base.packDefault(s));
        String res = call(() -> r.base.reset(r.key));
        if (res != null) return false;
        TextField f = fields.get(r.id());
        if (f != null && focused == f) focused = null;
        flash(tr("whathitme.config.set", r.key, r.base.get(r.key)), true);
        return true;
    }

    private void applyField(TextField f) {
        for (Map.Entry<String, TextField> e : fields.entrySet()) {
            if (e.getValue() != f) continue;
            Row r = find(e.getKey());
            if (r == null) return;
            String cur = r.base.get(r.key);
            String t = f.text.trim();
            if (t.isEmpty() || t.equals(cur)) return;
            apply(r, t);
            return;
        }
    }

    private boolean isValueField(TextField f) {
        return f != null && fields.containsValue(f);
    }

    private void setFocus(TextField f) {
        if (focused != f && isValueField(focused)) applyField(focused);
        focused = f;
    }

    // ------------------------------------------------------------ public API (self-test, hosts)

    public boolean wantsClose() {
        return close;
    }

    public void closed() {
        if (isValueField(focused)) applyField(focused);
        focused = null;
        if (child != null) child.closed();
        child = null;
        if (current == this) current = null;
    }

    /** The template editor or pack editor opened from this screen, null when none */
    public CoreScreen child() {
        return child;
    }

    /** In a world the version opens the editor as its own screen over this one (Esc comes back), else inside this screen */
    private static boolean viaPort(java.util.function.Predicate<ClientPort> open) {
        ClientPort p = ClientCore.port;
        return p != null && Safe.get("connected", p::connected, false) && Safe.get("open editor", () -> open.test(p), false);
    }

    /** "Templates...": the template editor */
    public void openTemplates() {
        setFocus(null);
        if (!viaPort(ClientPort::openTemplateEditor)) child = new TemplateEditor();
    }

    /** "Pack editor...": pack mode for operators of a server with the mod, otherwise the personal lists */
    public void openPackEditor() {
        setFocus(null);
        if (!viaPort(p -> p.openPackEditor(false))) child = new PackEditor(false);
    }

    public void toggleGroup(String g) {
        if (!expanded.remove(g)) expanded.add(g);
    }

    public boolean groupOpen(String g) {
        return expanded.contains(g);
    }

    public void expandAll() {
        expanded.addAll(Arrays.asList(GROUPS));
    }

    /** Scrolls so the row of a key is the first one */
    public void scrollTo(String id) {
        List<Row> rows = rows();
        for (int i = 0; i < rows.size(); i++) if (!"group".equals(rows.get(i).kind) && rows.get(i).id().equals(id)) scroll = i;
    }

    /** Value field of a number / text row (null until it was drawn) */
    public TextField field(String id) {
        return fields.get(id);
    }

    public void focusField(String id) {
        TextField f = fields.get(id);
        if (f != null) setFocus(f);
    }

    /** Frames drawn so far (self-test: the screen is really shown) */
    public int frames() {
        return frames;
    }

    private int frames;

    public String status() {
        return Fmt.strip(status);
    }

    public int[] area(String id) {
        return ui.area(id);
    }

    public List<String> areaIds() {
        return ui.ids();
    }

    /** Clicks an element of the last frame by id; false when it was not shown */
    public boolean press(String id) {
        return ui.press(id);
    }

    public String searchText() {
        return search.text;
    }

    public void setSearch(String q) {
        search.text = q;
        search.cursor = search.anchor = q.length();
        scroll = 0;
    }

    public boolean choiceOpen() {
        return choiceRow != null;
    }

    // ------------------------------------------------------------ input

    public boolean key(int key, boolean ctrl, boolean shift) {
        return Safe.get("config screen", () -> keyImpl(key, ctrl, shift), false);
    }

    private boolean keyImpl(int key, boolean ctrl, boolean shift) {
        if (child != null) return child.key(key, ctrl, shift);
        if (choiceRow != null) {
            if (key == TemplateEditor.K_ESCAPE) choiceRow = null;
            return true;
        }
        switch (key) {
            case TemplateEditor.K_ESCAPE:
                if (focused != null) {
                    setFocus(null);
                    return true;
                }
                close = true;
                return true;
            case TemplateEditor.K_ENTER:
                if (isValueField(focused)) {
                    applyField(focused);
                    focused = null;
                }
                return true;
            case TemplateEditor.K_TAB: {
                List<TextField> order = new ArrayList<>();
                order.add(search);
                for (Row r : rows()) {
                    TextField f = fields.get(r.id());
                    if (f != null && "setting".equals(r.kind)) order.add(f);
                }
                int i = order.indexOf(focused);
                setFocus(order.get((i + (shift ? order.size() - 1 : 1) + order.size()) % order.size()));
                return true;
            }
            case TemplateEditor.K_UP:
            case TemplateEditor.K_DOWN: {
                int d = key == TemplateEditor.K_UP ? -1 : 1;
                if (focused != null && focused.wrap && focused.moveLine(lastG, d, shift)) return true;
                scroll = Math.max(0, Math.min(maxScroll(), scroll + d));
                return true;
            }
            default:
                return focused != null && focused.key(key, ctrl, shift);
        }
    }

    public boolean typed(char c) {
        return Safe.get("config screen", () -> {
            if (child != null) return child.typed(c);
            if (choiceRow != null || focused == null) return false;
            focused.typed(c);
            if (focused == search) scroll = 0;
            return true;
        }, false);
    }

    public boolean mouseDown(int button, double x, double y, boolean shift) {
        return Safe.get("config screen", () -> {
            if (child != null) return child.mouseDown(button, x, y, shift);
            if (button != 0) return false;
            TextField before = focused;
            boolean used = ui.click(x, y, shift);
            if (!used && choiceRow == null) setFocus(null);
            else if (before != null && focused != before && isValueField(before)) applyField(before);
            return used || before != focused;
        }, false);
    }

    public boolean scroll(double x, double y, double delta) {
        return Safe.get("config screen", () -> {
            if (child != null) return child.scroll(x, y, delta);
            return ui.wheel(x, y, delta);
        }, false);
    }

    // ------------------------------------------------------------ drawing

    public void render(Gfx g, int w, int h, int mx, int my) {
        // shown again after an editor opened over it
        current = this;
        frames++;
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
            Safe.warn("config screen", t);
        }
    }

    private void tooltip(String text) {
        if (text == null || text.isEmpty()) return;
        tip = new ArrayList<>();
        for (String part : text.split("\n")) tip.addAll(LegacyText.wrap(ui.g, part, Math.max(80, Math.min(220, lastW - 40))));
    }

    private void renderImpl(Gfx g, int w, int h, int mx, int my) {
        lastG = g;
        lastW = w;
        lastH = h;
        ui.begin(g, mx, my);
        tip = null;
        blink = ((System.currentTimeMillis() - opened) / 500) % 2 == 0;
        g.fill(0, 0, w, h, 0xC0101018);
        // header: title left, Templates... / Pack editor... right (wrapped below the title when narrow)
        int y = 3;
        String lt = tr("whathitme.config.templates");
        String lp = tr("whathitme.config.packeditor");
        int tw = Math.min(ui.buttonWidth(lt), (w - 2 * M - GAP) / 2);
        int pw = Math.min(ui.buttonWidth(lp), (w - 2 * M - GAP) / 2);
        String title = Fmt.GOLD + tr("whathitme.config.title");
        int titleW = ui.width(title);
        boolean oneLine = M + titleW + 8 + pw + GAP + tw + M <= w;
        int by = oneLine ? y : y + Ui.BH + 2;
        ui.text(title, M, y + 3, oneLine ? titleW : w - 2 * M, 0xFFFFFF);
        ui.button("templates", lt, w - M - tw, by, tw, true, this::openTemplates);
        if (ui.hover(w - M - tw, by, w - M, by + Ui.BH)) tooltip(tr("whathitme.config.templates.tip"));
        ui.button("pack", lp, w - M - tw - GAP - pw, by, pw, true, this::openPackEditor);
        if (ui.hover(w - M - tw - GAP - pw, by, w - M - tw - GAP, by + Ui.BH)) tooltip(tr("whathitme.config.packeditor.tip"));
        int top = by + Ui.BH + 3;
        int btnY = h - Ui.BH - 3;
        int statusY = btnY - 11;
        int bottom = statusY - 3;
        renderList(M, top, w - M, bottom);
        // status line and Done
        String st;
        if (!status.isEmpty() && System.currentTimeMillis() - statusAt < 8000) st = (statusOk ? Fmt.GREEN : Fmt.RED) + status;
        else st = Fmt.DARK_GRAY + tr("whathitme.config.hint");
        ui.text(st, M, statusY, w - 2 * M, 0xFFFFFF);
        String ld = tr("whathitme.config.done");
        int dw = ui.buttonWidth(ld);
        ui.button("done", ld, w - M - dw, btnY, dw, true, () -> {
            setFocus(null);
            close = true;
        });
        if (choiceRow != null) renderChoice(w, h);
        if (tip != null && !tip.isEmpty()) g.tooltip(tip, mx, my, w, h);
    }

    private int tagWidth(int rowW) {
        int tw = 0;
        for (String k : new String[] {"whathitme.config.tag.locked", "whathitme.config.tag.progress", "whathitme.config.tag.unlocked"}) {
            tw = Math.max(tw, ui.width(tr(k)));
        }
        return Math.max(14, Math.min(tw, rowW * 30 / 100));
    }

    private int maxScroll() {
        return Math.max(0, rowsCache - fitNow);
    }

    private int rowsCache;

    private void renderList(int x0, int top, int x1, int bottom) {
        ui.panel(x0, top, x1, bottom);
        int y = top + 3;
        int helpTop = y;
        List<String> help = LegacyText.wrap(ui.g, Fmt.DARK_GRAY + tr("whathitme.config.help"), x1 - x0 - 8, lastH < 300 ? 1 : 2);
        for (String l : help) {
            ui.text(l, x0 + 4, y, 0xFFFFFF);
            y += 10;
        }
        // cut on small screens: the whole text on hover
        if (help.size() < LegacyText.wrap(ui.g, tr("whathitme.config.help"), x1 - x0 - 8).size() && ui.hover(x0, helpTop, x1, y)) tooltip(tr("whathitme.config.help"));
        ui.field("search", search, x0 + 3, y, x1 - x0 - 6, focused == search, blink, null, () -> setFocus(search));
        y += Ui.BH + 3;
        List<Row> rows = rows();
        rowsCache = rows.size();
        int listTop = y;
        int rowW = x1 - x0 - 6;
        int tagW = tagWidth(rowW);
        // rows from the scroll index while they fit (rows with a wrapped text field are taller)
        int avail = bottom - 2 - listTop;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, rows.size() - 1)));
        // keep the last page full
        int need = 0;
        int lastFirst = rows.size();
        while (lastFirst > 0 && need + rowHeight(rows.get(lastFirst - 1), x0, x1, tagW) <= avail) need += rowHeight(rows.get(--lastFirst), x0, x1, tagW);
        scroll = Math.min(scroll, lastFirst);
        int ry = listTop;
        int shown = 0;
        for (int i = scroll; i < rows.size(); i++) {
            Row r = rows.get(i);
            int rh = rowHeight(r, x0, x1, tagW);
            if (ry + rh > bottom - 2) break;
            renderRow(r, x0, ry, x1, tagW, rh);
            ry += rh;
            shown++;
        }
        fitNow = Math.max(1, shown);
        int maxS = lastFirst;
        ui.onWheel(x0, listTop, x1, bottom, d -> scroll = Math.max(0, Math.min(maxS, scroll + d)));
        ui.scrollBar(x1 - 3, listTop, bottom - 2, scroll, fitNow, rows.size());
    }

    /** Free text settings get a wrapping field */
    private static boolean freeText(Setting s) {
        return s != null && s.type == Setting.Type.STRING && (s.valid == null || s.valid.length == 0);
    }

    private int textFieldWidth(int x0, int x1) {
        return Math.max(40, (x1 - x0) * 40 / 100);
    }

    private int rowHeight(Row r, int x0, int x1, int tagW) {
        if (!"setting".equals(r.kind)) return SROW;
        Setting s = r.base.byKey().get(r.key);
        if (!freeText(s) || !editable(r)) return SROW;
        TextField f = valueField(r, s);
        return Math.max(SROW, f.wrapHeight(ui.g, textFieldWidth(x0, x1)) + 1);
    }

    private TextField valueField(Row r, Setting s) {
        TextField f = fields.get(r.id());
        if (f == null) {
            f = new TextField("");
            f.wrap = freeText(s);
            fields.put(r.id(), f);
        }
        if (focused != f) {
            String v = r.base.get(r.key);
            f.text = v == null ? "" : v;
            f.cursor = f.anchor = f.text.length();
        }
        f.placeholder = s.def;
        return f;
    }

    private void renderRow(Row r, int x0, int ry, int x1, int tagW, int rh) {
        boolean over = ui.hover(x0 + 1, ry, x1 - 3, ry + rh);
        if ("group".equals(r.kind)) {
            ui.fill(x0 + 1, ry, x1 - 3, ry + SROW - 1, over ? 0x50FFFFFF : 0x30FFFFFF);
            List<Row> rows = groupRows(r.group);
            int n = 0;
            for (Row x : rows) if (locked(x) && progress(x) == null) n++;
            boolean open = expanded.contains(r.group) || !search.text.trim().isEmpty();
            String label = Fmt.GOLD + (open ? "▾ " : "▸ ") + groupLabel(r.group);
            if (n > 0) label += Fmt.DARK_GRAY + "  " + tr("whathitme.config.lockedcount", n);
            ui.text(label, x0 + 4, ry + 3, x1 - x0 - 10, 0xFFFFFF);
            ui.onClick("group:" + r.group, x0 + 1, ry, x1 - 3, ry + SROW, () -> toggleGroup(r.group));
            if (over && "server".equals(r.group)) tooltip(tr("whathitme.config.group.server.tip"));
            return;
        }
        if (over) ui.fill(x0 + 1, ry, x1 - 3, ry + rh, 0x20FFFFFF);
        int labelX = x0 + 12;
        if ("note".equals(r.kind)) {
            ui.text(Fmt.GRAY + rowLabel(r), labelX, ry + 3, x1 - labelX - 6, 0xFFFFFF);
            if (over) tooltip(rowHelp(r));
            return;
        }
        int tagX = x1 - 5 - tagW;
        int valueRight = tagX - 8;
        boolean isLocked = locked(r);
        Boolean pr = progress(r);
        boolean edit = editable(r);
        // right column: state tag or the reset button
        String tag = null;
        String tagTip = null;
        if (pr != null) {
            tag = Fmt.AQUA + tr(pr ? "whathitme.config.tag.unlocked" : "whathitme.config.tag.progress");
            tagTip = tr("whathitme.config.tag.progress.tip");
        } else if (isLocked) {
            tag = Fmt.GRAY + tr("whathitme.config.tag.locked");
            tagTip = tr("whathitme.config.tag.locked.tip");
        } else if ("setting".equals(r.kind) && !edit) {
            tag = Fmt.DARK_GRAY + tr("whathitme.config.tag.oponly");
            tagTip = tr("whathitme.config.tag.oponly.tip");
        } else if ("command".equals(r.kind) && PackSettings.OP.equals(WhmConfig.settings().access(r.key))) {
            tag = Fmt.DARK_GRAY + tr("whathitme.config.tag.oponly");
            tagTip = tr("whathitme.config.tag.oponly.cmd.tip");
        } else if (!"setting".equals(r.kind)) {
            tag = Fmt.GREEN + tr("whathitme.config.tag.available");
        }
        if (tag != null) {
            ui.text(tag, tagX, ry + 3, tagW, 0xFFFFFF);
            if (tagTip != null && ui.hover(tagX, ry, x1 - 3, ry + SROW)) tooltip(tagTip);
        }
        int vx = valueRight;
        String color = Fmt.WHITE.toString();
        if ("setting".equals(r.kind)) {
            Setting s = r.base.byKey().get(r.key);
            if (s == null) return;
            if (edit && r.base.userChose(s) && (!WhmConfig.same(s, r.base.get(r.key), r.base.packDefault(s)) || r.base.packHasValue(s))) {
                ui.button("reset:" + r.id(), "↺", tagX, ry, 12, true, () -> reset(r.id()));
                if (ui.hover(tagX, ry, tagX + 12, ry + Ui.BH)) {
                    tooltip(tr(r.base.packHasValue(s) ? "whathitme.config.reset.pack" : "whathitme.config.reset.builtin", r.base.packDefault(s)));
                }
            }
            vx = renderValue(r, s, x0, ry, valueRight, edit, pr != null);
            if (!edit) color = pr != null ? Fmt.AQUA.toString() : Fmt.GRAY.toString();
        } else if (isLocked || pr != null && !pr) {
            color = Fmt.GRAY.toString();
        }
        ui.text(color + rowLabel(r), labelX, ry + 3, Math.max(0, vx - labelX - 4), 0xFFFFFF);
        if (ui.hover(labelX, ry, vx - 2, ry + rh)) tooltip(rowHelp(r));
    }

    private String groupLabel(String g) {
        return "server".equals(g) ? tr("whathitme.config.group.server") : tr("whathitme.pack.set.group." + g);
    }

    /** Value control (editable) or value text, right aligned at x1; returns its left edge */
    private int renderValue(Row r, Setting s, int x0, int ry, int x1, boolean edit, boolean byProgress) {
        String cur = r.base.get(r.key);
        if (cur == null) cur = "";
        String id = "val:" + r.id();
        int x = x1;
        if (!edit) {
            String shown = s.type == Setting.Type.BOOLEAN ? tr(Boolean.parseBoolean(cur) ? "whathitme.pack.on" : "whathitme.pack.off") : cur;
            int vw = Math.min(ui.width(shown), Math.max(20, (x1 - x0) / 4));
            x -= vw;
            ui.text((byProgress ? Fmt.AQUA : Fmt.GRAY) + shown, x, ry + 3, vw, 0xFFFFFF);
            return x;
        }
        switch (s.type) {
            case BOOLEAN: {
                boolean on = Boolean.parseBoolean(cur);
                String l = tr(on ? "whathitme.pack.on" : "whathitme.pack.off");
                int cw = 12 + ui.width(l) + 3;
                x -= cw;
                ui.checkbox(id, l, x, ry + 2, cw, on, true, () -> apply(r, String.valueOf(!on)));
                return x;
            }
            case STRING:
                if (s.valid != null && s.valid.length > 0) {
                    String l = cur + " ▾";
                    int bw = Math.min(ui.buttonWidth(l), Math.max(30, (x1 - x0) / 3));
                    x -= bw;
                    ui.button(id, l, x, ry, bw, true, () -> {
                        setFocus(null);
                        choiceRow = r;
                        choiceValues = Arrays.asList(s.valid);
                    });
                    return x;
                }
                // free text: wrapping field
                {
                    TextField f = valueField(r, s);
                    int fw = Math.min(textFieldWidth(x0, x1 + 20), x1 - x0 - 60);
                    x -= fw;
                    final TextField ff = f;
                    ui.fieldWrap(id, f, x, ry, fw, focused == f, blink, null, () -> setFocus(ff));
                    return x;
                }
            default: {
                TextField f = valueField(r, s);
                int fw = Math.min(56, Math.max(30, (x1 - x0) / 5));
                x -= fw;
                final TextField ff = f;
                ui.field(id, f, x, ry, fw, focused == f, blink, null, () -> setFocus(ff));
                if (ui.hover(x, ry, x + fw, ry + Ui.BH)) tooltip(tr("whathitme.pack.settings.range", Json.str(s.min, ""), Json.str(s.max, ""), s.def));
                return x;
            }
        }
    }

    /** The values of a choice setting in a small box in the middle */
    private void renderChoice(int w, int h) {
        ui.clearAreas();
        tip = null;
        lastG.push();
        lastG.translate(0, 0, 200f);
        lastG.fill(0, 0, w, h, 0x90000000);
        int bw = 60;
        for (String v : choiceValues) bw = Math.max(bw, ui.width(v) + 16);
        bw = Math.min(w - 8, Math.max(bw, ui.width(choiceRow.key) + 12));
        int bh = Math.min(h - 8, 16 + choiceValues.size() * (Ui.ROW + 1) + 4);
        int x0 = (w - bw) / 2;
        int y0 = (h - bh) / 2;
        ui.onClick("dlg.blocker", 0, 0, w, h, () -> choiceRow = null);
        ui.fill(x0 - 1, y0 - 1, x0 + bw + 1, y0 + bh + 1, 0xFFC0A040);
        ui.fill(x0, y0, x0 + bw, y0 + bh, 0xF0181822);
        ui.onClick("dlg.body", x0, y0, x0 + bw, y0 + bh, () -> {});
        ui.text(Fmt.GOLD + choiceRow.key, x0 + 5, y0 + 4, bw - 10, 0xFFFFFF);
        String cur = choiceRow.base.get(choiceRow.key);
        int y = y0 + 16;
        for (int i = 0; i < choiceValues.size() && y + Ui.ROW <= y0 + bh; i++) {
            String v = choiceValues.get(i);
            boolean over = ui.hover(x0 + 2, y, x0 + bw - 2, y + Ui.ROW);
            if (v.equalsIgnoreCase(cur)) ui.fill(x0 + 2, y, x0 + bw - 2, y + Ui.ROW, 0x5055FFFF);
            else if (over) ui.fill(x0 + 2, y, x0 + bw - 2, y + Ui.ROW, 0x30FFFFFF);
            ui.text(Fmt.WHITE + v, x0 + 6, y + 2, bw - 12, 0xFFFFFF);
            final Row r = choiceRow;
            ui.onClick("dlg.choice:" + v, x0 + 2, y, x0 + bw - 2, y + Ui.ROW, () -> {
                choiceRow = null;
                apply(r, v);
            });
            y += Ui.ROW + 1;
        }
        lastG.pop();
    }
}
