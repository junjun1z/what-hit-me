package io.github.junjun1z.whathitme.core.client;

/**
 * A single-line text field drawn with {@link Gfx}: cursor, selection, clipboard (through the client port), typing,
 * backspace / delete, home / end, word jumps with ctrl. Key codes are the editor's own ({@link TemplateEditor}).
 */
public final class TextField {

    public String text;
    public int cursor;
    /** Other end of the selection (== cursor: nothing selected) */
    public int anchor;
    /** First visible character */
    private int scroll;
    public boolean editable = true;
    /** Wrapped multi-line mode (drawn by {@link #drawWrap}; up / down move between the lines) */
    public boolean wrap;
    /** Grey text shown while the field is empty and not focused (null = none) */
    public String placeholder;

    public TextField(String text) {
        this.text = text == null ? "" : text;
        this.cursor = this.text.length();
        this.anchor = cursor;
    }

    /** Replaces the text; cursor at the end, no selection */
    public void setText(String s) {
        text = s == null ? "" : s;
        cursor = text.length();
        anchor = cursor;
        scroll = 0;
    }

    /** Keeps cursor / selection / scroll inside the text (it may have been assigned directly) */
    private void clamp() {
        if (text == null) text = "";
        int n = text.length();
        cursor = Math.max(0, Math.min(n, cursor));
        anchor = Math.max(0, Math.min(n, anchor));
        scroll = Math.max(0, Math.min(n, scroll));
    }

    public boolean hasSelection() {
        return anchor != cursor;
    }

    public String selected() {
        clamp();
        return text.substring(Math.min(anchor, cursor), Math.max(anchor, cursor));
    }

    private void deleteSelection() {
        int a = Math.min(anchor, cursor);
        int b = Math.max(anchor, cursor);
        text = text.substring(0, a) + text.substring(b);
        cursor = a;
        anchor = a;
    }

    /** Inserts text at the cursor (replacing the selection); line breaks become spaces */
    public void insert(String s) {
        if (!editable || s == null) return;
        clamp();
        s = s.replace("\r", "").replace('\n', ' ');
        if (hasSelection()) deleteSelection();
        text = text.substring(0, cursor) + s + text.substring(cursor);
        cursor += s.length();
        anchor = cursor;
    }

    public void typed(char c) {
        if (c < 32 || c == 127) return;
        insert(String.valueOf(c));
    }

    private void move(int to, boolean shift) {
        cursor = Math.max(0, Math.min(text.length(), to));
        if (!shift) anchor = cursor;
    }

    private int wordLeft() {
        int i = cursor;
        while (i > 0 && text.charAt(i - 1) == ' ') i--;
        while (i > 0 && text.charAt(i - 1) != ' ') i--;
        return i;
    }

    private int wordRight() {
        int i = cursor;
        while (i < text.length() && text.charAt(i) != ' ') i++;
        while (i < text.length() && text.charAt(i) == ' ') i++;
        return i;
    }

    /** @return true when the key was used */
    public boolean key(int key, boolean ctrl, boolean shift) {
        clamp();
        ClientPort port = ClientCore.port;
        switch (key) {
            case TemplateEditor.K_LEFT:
                move(ctrl ? wordLeft() : hasSelection() && !shift ? Math.min(anchor, cursor) : cursor - 1, shift);
                return true;
            case TemplateEditor.K_RIGHT:
                move(ctrl ? wordRight() : hasSelection() && !shift ? Math.max(anchor, cursor) : cursor + 1, shift);
                return true;
            case TemplateEditor.K_HOME:
                move(0, shift);
                return true;
            case TemplateEditor.K_END:
                move(text.length(), shift);
                return true;
            case TemplateEditor.K_BACKSPACE:
                if (!editable) return true;
                if (hasSelection()) deleteSelection();
                else if (cursor > 0) {
                    int from = ctrl ? wordLeft() : cursor - 1;
                    text = text.substring(0, from) + text.substring(cursor);
                    cursor = from;
                    anchor = from;
                }
                return true;
            case TemplateEditor.K_DELETE:
                if (!editable) return true;
                if (hasSelection()) deleteSelection();
                else if (cursor < text.length()) {
                    int to = ctrl ? wordRight() : cursor + 1;
                    text = text.substring(0, cursor) + text.substring(to);
                }
                return true;
            case TemplateEditor.K_A:
                if (!ctrl) return false;
                anchor = 0;
                cursor = text.length();
                return true;
            case TemplateEditor.K_C:
                if (!ctrl) return false;
                if (hasSelection() && port != null) port.setClipboard(selected());
                return true;
            case TemplateEditor.K_X:
                if (!ctrl) return false;
                if (hasSelection() && port != null && editable) {
                    port.setClipboard(selected());
                    deleteSelection();
                }
                return true;
            case TemplateEditor.K_V:
                if (!ctrl) return false;
                if (port != null) insert(port.getClipboard());
                return true;
            default:
                return false;
        }
    }

    private static String shown(String s) {
        return s.replace('§', '&');
    }

    /** Cursor position from a click at x (relative to the text start) */
    public void click(Gfx g, int relX, boolean shift) {
        clamp();
        int pos = scroll;
        while (pos < text.length()) {
            int wNext = g.width(shown(text.substring(scroll, pos + 1)));
            int wHere = g.width(shown(text.substring(scroll, pos)));
            if (relX < (wHere + wNext) / 2) break;
            pos++;
        }
        move(pos, shift);
    }

    private void fitScroll(Gfx g, int width) {
        clamp();
        if (cursor < scroll) scroll = cursor;
        while (scroll < cursor && g.width(shown(text.substring(scroll, cursor))) > width) scroll++;
    }

    /**
     * Draws the field; placeholders are colored (known aqua, unknown red), color codes grey.
     *
     * @param known tells whether a canonical variable name is known
     */
    public void draw(Gfx g, int x, int y, int w, int h, boolean focused, boolean blink, java.util.function.Predicate<String> known) {
        draw(g, x, y, w, h, focused, blink, known, false);
    }

    /** Like {@link #draw(Gfx, int, int, int, int, boolean, boolean, java.util.function.Predicate)}; plain: no placeholder colors */
    public void draw(Gfx g, int x, int y, int w, int h, boolean focused, boolean blink, java.util.function.Predicate<String> known, boolean plain) {
        g.fill(x, y, x + w, y + h, focused ? 0xFFA0A0A0 : 0xFF606060);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, editable ? 0xFF000000 : 0xFF202020);
        int inner = w - 6;
        fitScroll(g, inner);
        String vis = text.substring(scroll);
        // cut what does not fit
        int end = vis.length();
        while (end > 0 && g.width(shown(vis.substring(0, end))) > inner) end--;
        vis = vis.substring(0, end);
        int tx = x + 3;
        int ty = y + (h - 8) / 2;
        if (text.isEmpty() && placeholder != null && !focused) g.text(LegacyText.trim(g, placeholder, inner), tx, ty, 0x606060);
        if (hasSelection()) {
            int a = Math.max(scroll, Math.min(anchor, cursor)) - scroll;
            int b = Math.min(scroll + end, Math.max(anchor, cursor)) - scroll;
            if (b > a) g.fill(tx + g.width(shown(vis.substring(0, a))), ty - 1, tx + g.width(shown(vis.substring(0, b))), ty + 9, 0xFF3050A0);
        }
        runs(g, vis, tx, ty, known, plain, editable ? 0xE0E0E0 : 0x909090);
        if (focused && blink && editable) {
            int c = Math.max(0, Math.min(end, cursor - scroll));
            int px = tx + g.width(shown(vis.substring(0, c)));
            g.fill(px, ty - 1, px + 1, ty + 9, 0xFFFFFFFF);
        }
    }

    /** Placeholder color: known aqua, switched off by the modpack grey, unknown red */
    static int varColor(java.util.function.Predicate<String> known, String name) {
        if (!known.test(name)) return 0xFF5555;
        boolean off = false;
        try {
            off = io.github.junjun1z.whathitme.core.config.WhmConfig.variableOff(name);
        } catch (RuntimeException ignored) {
            // no config yet
        }
        return off ? 0x707070 : 0x55FFFF;
    }

    /** Draws text with placeholder / color code colors from tx */
    private static void runs(Gfx g, String vis, int tx, int ty, java.util.function.Predicate<String> known, boolean plain, int base) {
        int i = 0;
        int cx = tx;
        while (i < vis.length()) {
            int color = base;
            int j;
            char c = vis.charAt(i);
            io.github.junjun1z.whathitme.core.text.Template.Placeholder p = c == '{' && !plain ? io.github.junjun1z.whathitme.core.text.Template.placeholderAt(vis, i) : null;
            if (plain) {
                j = vis.length();
            } else if (p != null) {
                j = p.end;
                color = varColor(known, p.name);
            } else if ((c == '&' || c == '§') && i + 1 < vis.length()) {
                j = i + 2;
                color = 0x808080;
            } else {
                j = i + 1;
                while (j < vis.length() && vis.charAt(j) != '{' && vis.charAt(j) != '&' && vis.charAt(j) != '§') j++;
            }
            String seg = shown(vis.substring(i, j));
            g.text(seg, cx, ty, color);
            cx += g.width(seg);
            i = j;
        }
    }

    // ------------------------------------------------------------ wrapped (multi-line) mode

    /** Line height of the wrapped mode */
    public static final int LINE = 10;
    private String wrapText;
    private int wrapInner = -1;
    private java.util.List<int[]> wrapLines;
    /** Wrapped mode: most lines shown (0 = all); the cursor line stays visible */
    public int maxLines;
    /** First wrapped line shown when maxLines cuts the text */
    private int wrapFirst;

    /** Lines {start, end} of the text wrapped to the inner width (at spaces when possible) */
    public java.util.List<int[]> wrapLines(Gfx g, int inner) {
        if (wrapLines != null && text.equals(wrapText) && inner == wrapInner) return wrapLines;
        java.util.List<int[]> out = new java.util.ArrayList<>();
        int n = text.length();
        int start = 0;
        if (n == 0) out.add(new int[] {0, 0});
        while (start < n) {
            int end = start;
            int w = 0;
            while (end < n) {
                int cw = g.width(shown(String.valueOf(text.charAt(end))));
                if (w + cw > inner && end > start) break;
                w += cw;
                end++;
            }
            if (end < n) {
                int sp = text.lastIndexOf(' ', end - 1);
                if (sp >= start && sp + 1 < end) end = sp + 1;
            }
            out.add(new int[] {start, end});
            start = end;
        }
        wrapText = text;
        wrapInner = inner;
        wrapLines = out;
        return out;
    }

    /** Height of the field in wrapped mode */
    public int wrapHeight(Gfx g, int w) {
        int n = wrapLines(g, w - 6).size();
        if (maxLines > 0) n = Math.min(n, maxLines);
        return Math.max(13, n * LINE + 3);
    }

    private int lineOf(java.util.List<int[]> lines, int pos) {
        for (int i = 0; i < lines.size(); i++) if (pos < lines.get(i)[1] || i == lines.size() - 1) return i;
        return lines.size() - 1;
    }

    /** Draws the field wrapped over as many lines as the text needs (height = {@link #wrapHeight}) */
    public void drawWrap(Gfx g, int x, int y, int w, boolean focused, boolean blink, java.util.function.Predicate<String> known, boolean plain) {
        clamp();
        int h = wrapHeight(g, w);
        g.fill(x, y, x + w, y + h, focused ? 0xFFA0A0A0 : 0xFF606060);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, editable ? 0xFF000000 : 0xFF202020);
        int inner = w - 6;
        java.util.List<int[]> lines = wrapLines(g, inner);
        int tx = x + 3;
        if (text.isEmpty() && placeholder != null && !focused) g.text(LegacyText.trim(g, placeholder, inner), tx, y + 3, 0x606060);
        int a = Math.min(anchor, cursor);
        int b = Math.max(anchor, cursor);
        int cl = lineOf(lines, cursor);
        int shown = maxLines > 0 ? Math.min(maxLines, lines.size()) : lines.size();
        if (cl < wrapFirst) wrapFirst = cl;
        if (cl >= wrapFirst + shown) wrapFirst = cl - shown + 1;
        wrapFirst = Math.max(0, Math.min(wrapFirst, lines.size() - shown));
        for (int i = wrapFirst; i < wrapFirst + shown; i++) {
            int[] l = lines.get(i);
            int ty = y + 3 + (i - wrapFirst) * LINE;
            String vis = text.substring(l[0], l[1]);
            if (b > a) {
                int sa = Math.max(a, l[0]) - l[0];
                int sb = Math.min(b, l[1]) - l[0];
                if (sb > sa) g.fill(tx + g.width(shown(vis.substring(0, sa))), ty - 1, tx + g.width(shown(vis.substring(0, sb))), ty + 9, 0xFF3050A0);
            }
            runs(g, vis, tx, ty, known, plain, editable ? 0xE0E0E0 : 0x909090);
            if (focused && blink && editable && i == cl) {
                int px = tx + g.width(shown(text.substring(l[0], Math.max(l[0], Math.min(cursor, l[1])))));
                g.fill(px, ty - 1, px + 1, ty + 9, 0xFFFFFFFF);
            }
        }
    }

    /** Cursor position from a click in wrapped mode (relative to the field's top left) */
    public void clickWrap(Gfx g, int w, int relX, int relY, boolean shift) {
        clamp();
        java.util.List<int[]> lines = wrapLines(g, w - 6);
        int li = Math.max(0, Math.min(lines.size() - 1, wrapFirst + (relY - 2) / LINE));
        move(posAt(g, lines, li, relX - 3), shift);
    }

    private int posAt(Gfx g, java.util.List<int[]> lines, int li, int x) {
        int[] l = lines.get(li);
        int last = li == lines.size() - 1 ? l[1] : Math.max(l[0], l[1] - 1);
        int pos = l[0];
        while (pos < last) {
            int wNext = g.width(shown(text.substring(l[0], pos + 1)));
            int wHere = g.width(shown(text.substring(l[0], pos)));
            if (x < (wHere + wNext) / 2) break;
            pos++;
        }
        return pos;
    }

    /** Moves the cursor one wrapped line up (-1) or down (+1); false at the first / last line */
    public boolean moveLine(Gfx g, int d, boolean shift) {
        if (wrapLines == null || g == null) return false;
        clamp();
        if (!text.equals(wrapText)) return false; // stale lines: text set since the last draw
        java.util.List<int[]> lines = wrapLines;
        int li = lineOf(lines, cursor);
        int to = li + d;
        if (to < 0 || to >= lines.size()) return false;
        int x = g.width(shown(text.substring(lines.get(li)[0], Math.max(lines.get(li)[0], Math.min(cursor, lines.get(li)[1])))));
        move(posAt(g, lines, to, x), shift);
        return true;
    }
}
