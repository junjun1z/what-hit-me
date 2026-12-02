package io.github.junjun1z.whathitme.devtest;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.function.Supplier;

import io.github.junjun1z.whathitme.core.Platform;
import io.github.junjun1z.whathitme.core.client.ClientCore;
import io.github.junjun1z.whathitme.core.client.PackEditor;
import io.github.junjun1z.whathitme.core.client.TemplateEditor;
import io.github.junjun1z.whathitme.core.config.WhmConfig;
import io.github.junjun1z.whathitme.core.data.DamageRecord;
import io.github.junjun1z.whathitme.core.text.Fmt;
import io.github.junjun1z.whathitme.devtest.DevPort.Act;

/**
 * Wildcards in match keys (flag "sp-wild"): the matcher alone (MatchKeyCheck), hand-written JSON rules with every
 * wildcard form against real hits and /whm test (modded / unknown ids), list order of wildcard and exact rules, key
 * warnings of /whm reload, the key builder's "*", "&lt;mod&gt;:*" and "mob:*" buttons, the editor's preview and warnings,
 * personal ignore / names with wildcards.
 */
final class WildcardPlan {

    private static final String DIR = "testwild";
    private static final String CAT = DIR + "/rules.json";
    private static final String IGN = "*@minecraft:skel*";

    private final SelfTest t;
    private final DevPort p;

    WildcardPlan(SelfTest t) {
        this.t = t;
        this.p = t.port;
    }

    private static File dir() {
        return new File(Platform.whmConfigDir(), "pack/" + DIR);
    }

    private static String read() {
        try {
            return new String(Files.readAllBytes(new File(dir(), "rules.json").toPath()), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    private static PackEditor e() {
        return PackEditor.current;
    }

    static String rules() {
        return "{\n \"rules\": [\n"
            + "  // exact key above the wildcard: its name wins, the tip comes from the wildcard rule\n"
            + "  {\"match\": \"minecraft:arrow @minecraft:skeleton\", \"then\": {\"name\": \"WHMT-W-SNIPER\"}},\n"
            + "  {\"match\": \"*@minecraft:skel*\", \"then\": {\"name\": \"WHMT-W-SKEL\", \"hint\": \"WHMT-W-SKELTIP\"}},\n"
            + "  {\"match\": \"mob:minecraft:z?mbie @item:*SWORD @dim:*overworld\", \"then\": {\"name\": \"WHMT-W-ZSWORD\"}},\n"
            + "  {\"match\": \"*@somemod:*\", \"then\": {\"name\": \"WHMT-W-SOMEMODMOB\"}},\n"
            + "  {\"match\": \"mob:*\", \"then\": {\"name\": \"WHMT-W-MOB\"}},\n"
            + "  // below mob:*: never names the pig, still gives the tip\n"
            + "  {\"match\": \"mob:minecraft:pig\", \"then\": {\"name\": \"WHMT-W-PIGNAME\", \"hint\": \"WHMT-W-PIGTIP\"}},\n"
            + "  {\"match\": \"MINECRAFT:FA*\", \"then\": {\"name\": \"WHMT-W-FALL\"}},\n"
            + "  {\"match\": \"minecraft:fall @dim:over*\", \"then\": {\"hint\": \"WHMT-W-DIM\"}},\n"
            + "  {\"match\": \"*explosion*@minecraft:*\", \"then\": {\"name\": \"WHMT-W-BOOM\"}},\n"
            + "  {\"match\": \"@item:*\", \"then\": {\"hint\": \"WHMT-W-ARMED\"}},\n"
            + "  {\"match\": \"somemod:*\", \"then\": {\"name\": \"WHMT-W-SOMEMOD\"}},\n"
            + "  {\"match\": \"unknown:*\", \"then\": {\"name\": \"WHMT-W-UNKNOWN\"}},\n"
            + "  {\"match\": \"*cactus*\", \"then\": {\"ignore\": true}},\n"
            + "  // mistakes: warned by /whm reload, never match\n"
            + "  {\"match\": \"mod:somemod\", \"then\": {\"name\": \"WHMT-W-NEVER1\"}},\n"
            + "  {\"match\": \"mob:minecraft:zombie @item:\", \"then\": {\"name\": \"WHMT-W-NEVER2\"}},\n"
            + "  {\"match\": \"*fire* *lava*\", \"then\": {\"name\": \"WHMT-W-NEVER3\"}},\n"
            + "  {\"match\": \"*\", \"then\": {\"name\": \"WHMT-W-ANY\", \"hint\": \"WHMT-W-ANYTIP\"}},\n"
            + " ]\n}\n";
    }

    private boolean has(String s) {
        return Fmt.strip(t.chatText()).contains(s);
    }

    /** /whm test: the chat shows every expected text and none of the unexpected ones */
    private void test(String args, String[] yes, String[] no) {
        t.cmd("/whm test " + args, yes[0], 60);
        t.check("/whm test " + args + ": " + String.join(", ", yes) + (no.length > 0 ? " / not " + String.join(", ", no) : ""), () -> {
            for (String y : yes) if (!has(y)) return false;
            for (String n : no) if (has(n)) return false;
            return true;
        }, (Supplier<?>) t::chatText);
    }

    private static String[] a(String... s) {
        return s;
    }

    private static String field(DamageRecord r, boolean name) {
        if (r == null) return "no record";
        String v = name ? PackQ.at(r).name : PackQ.at(r).hint;
        return String.valueOf(v);
    }

    /** Real hit by the server: record found, rule name and tip */
    private void real(String what, Supplier<String> id, String name, String hint) {
        t.check(what + ": name " + name + ", tip " + hint, () -> name.equals(field(t.find(id.get()), true)) && hint.equals(field(t.find(id.get()), false)),
            (Supplier<?>) () -> id.get() + " -> " + field(t.find(id.get()), true) + " / " + field(t.find(id.get()), false));
    }

    private void pressed(String button, String expectResult) {
        t.act(() -> e().press(button));
        t.sleep(3);
        t.check("key builder [" + button + "] -> " + expectResult, () -> expectResult.equals(e().keyBuilderResult()), (Supplier<?>) () -> e().keyBuilderResult());
    }

    void plan() {
        t.act(() -> {
            PackEditorPlan.deleteTree(dir());
            if (WhmConfig.client.ignoredDamageIds.contains(IGN)) WhmConfig.client.toggleIgnore(IGN);
        });
        // ---- the matcher alone
        t.act(() -> {
            int n = 0;
            for (String[] c : MatchKeyCheck.run()) {
                if (!c[1].isEmpty()) t.ok("matcher: " + c[0], false, c[1]);
                else n++;
            }
            t.ok("matcher: " + n + " checks passed", true, null);
        });
        t.loadWorld("whm_selftest");
        t.waitFor("server info received (server has the mod)", () -> ClientCore.serverHasMod, 400);
        t.srv(Act.SETUP);
        t.srv(Act.SPAWN_MOBS);
        t.sleep(100);
        // ---- hand-written rules
        t.act(() -> {
            dir().mkdirs();
            try {
                Files.write(new File(dir(), "rules.json").toPath(), rules().getBytes(StandardCharsets.UTF_8));
            } catch (Exception ex) {
                throw new RuntimeException(ex);
            }
        });
        t.clearChat();
        t.act(() -> p.command("/whm reload"));
        t.waitFor("/whm reload loads the rules", () -> has("WHMT") || has("reloaded") || has("there is no mod"), 80);
        t.sleep(10);
        t.check("reload warns: mod: is no condition", () -> has("\"mod:somemod\": there is no mod: condition; use somemod:*"), (Supplier<?>) t::chatText);
        t.check("reload warns: @item: without value", () -> has("\"@item:\" has no value"), (Supplier<?>) t::chatText);
        t.check("reload warns: two damage ids", () -> has("\"*fire*\" and \"*lava*\" are all damage ids"), (Supplier<?>) t::chatText);
        t.check("reload: no warning for the good keys", () -> !has("\"*\" has") && !has("skel*\" has"), (Supplier<?>) t::chatText);
        t.check("17 rules loaded", () -> V13RulesPlan.fileRules() == 17, (Supplier<?>) () -> V13RulesPlan.fileRules());
        // ---- real hits
        t.srv(Act.HEAL);
        final int[] tries = {0};
        t.then(() -> {
            if (t.find(SelfTest.id("fall")) != null || tries[0] >= 200) return true;
            if (tries[0]++ % 20 == 0) p.server(Act.FALL, 2f);
            return false;
        });
        t.sleep(14);
        t.hit(Act.ZOMBIE, 2f);
        t.hit(Act.ARROW, 2f);
        t.srv(Act.HEAL);
        t.hit(Act.CREEPER, 2f);
        t.srv(Act.HEAL);
        real("zombie with sword (z?mbie, @item:*SWORD, @dim:*overworld; @item:* tip)", () -> "mob:minecraft:zombie", "WHMT-W-ZSWORD", "WHMT-W-ARMED");
        real("skeleton arrow (exact rule first, tip from *@minecraft:skel*)", () -> SelfTest.id("arrow"), "WHMT-W-SNIPER", "WHMT-W-SKELTIP");
        real("fall (MINECRAFT:FA* case-insensitive, @dim:over* without namespace)", () -> SelfTest.id("fall"), "WHMT-W-FALL", "WHMT-W-DIM");
        real("creeper (*explosion*@minecraft:*, no item: catch-all tip)", () -> SelfTest.id("explosion.player"), "WHMT-W-BOOM", "WHMT-W-ANYTIP");
        t.cmd("/whm", "WHMT-W-ZSWORD", 60);
        t.check("/whm history shows the wildcard names", () -> has("WHMT-W-SNIPER") && has("WHMT-W-FALL") && has("WHMT-W-BOOM") && !has("WHMT-W-NEVER"),
            (Supplier<?>) t::chatText);
        // ---- /whm test: order, modded and unknown ids
        test("mob:minecraft:pig", a("WHMT-W-MOB", "WHMT-W-PIGTIP"), a("WHMT-W-PIGNAME"));
        test("mob:somemod:beast", a("WHMT-W-SOMEMODMOB", "WHMT-W-ANYTIP"), a("WHMT-W-MOB"));
        test("minecraft:arrow somemod:archer", a("WHMT-W-SOMEMODMOB"), a("WHMT-W-SNIPER"));
        test("minecraft:arrow minecraft:skeleton", a("WHMT-W-SNIPER", "WHMT-W-SKELTIP"), a());
        test("minecraft:arrow minecraft:stray", a("WHMT-W-ANY", "WHMT-W-ANYTIP"), a("WHMT-W-SKEL"));
        test("somemod:acid", a("WHMT-W-SOMEMOD", "WHMT-W-ANYTIP"), a("WHMT-W-NEVER"));
        test("unknown:weird_type", a("WHMT-W-UNKNOWN"), a());
        test("mob:minecraft:zombie minecraft:zombie minecraft:iron_sword minecraft:the_nether", a("WHMT-W-MOB", "WHMT-W-ARMED"), a("WHMT-W-ZSWORD"));
        test("minecraft:lava", a("WHMT-W-ANY"), a("WHMT-W-NEVER"));
        t.check("*cactus* ignores the cactus", () -> PackQ.ignored("minecraft:cactus") && !PackQ.ignored("minecraft:lava"), null);
        // ---- pack editor: preview, warnings, key builder buttons
        t.act(() -> p.command("/whm pack"));
        t.waitFor("editor open", () -> p.packEditorOpen() && e() != null && e().loaded() && e().model().hasLists, 100);
        t.act(() -> {
            e().selectTab("rules");
            e().selectCategory(CAT);
        });
        t.sleep(2);
        t.check("editor warns: mod:", () -> String.valueOf(e().keyProblem("mod:somemod")).contains("somemod:*"), (Supplier<?>) () -> e().keyProblem("mod:somemod"));
        t.check("editor warns: empty @item:", () -> String.valueOf(e().keyProblem("mob:minecraft:zombie @item:")).contains("@item:"),
            (Supplier<?>) () -> e().keyProblem("mob:minecraft:zombie @item:"));
        t.check("editor warns: two damage ids", () -> e().keyProblem("*fire* *lava*") != null, null);
        t.check("editor: no warning for @ITEM: in capitals, @dim:the_*, @entity:", () -> e().keyProblem("*@ENTITY:minecraft:zombie @ITEM:minecraft:iron_sword") == null
            && e().keyProblem("minecraft:fall @dim:the_*") == null && e().keyProblem("mob:minecraft:*") == null,
            (Supplier<?>) () -> e().keyProblem("*@ENTITY:minecraft:zombie @ITEM:minecraft:iron_sword") + " / " + e().keyProblem("minecraft:fall @dim:the_*"));
        t.act(() -> e().newEntry());
        t.sleep(2);
        t.act(() -> e().field("key").setText("mob:*@minecraft:skel*"));
        t.check("preview of a wildcard key tests one real mob (damage id fits the mob)", () -> {
            String[] s = e().testArgs().split(" ");
            return s.length >= 2 && s[0].equals("mob:" + s[1]) && s[1].startsWith("minecraft:skel");
        }, (Supplier<?>) () -> e().testArgs());
        t.act(() -> e().field("key").setText("*@ENTITY:minecraft:zombie"));
        t.act(() -> e().openKeyBuilder());
        t.sleep(3);
        t.check("key builder reads @ENTITY: (any case)", () -> "*@minecraft:zombie".equals(e().keyBuilderResult()), (Supplier<?>) () -> e().keyBuilderResult());
        t.act(() -> e().press("kb.clear"));
        t.sleep(3);
        // damage list, no row picked, no mod filter: the mod button is off
        t.act(() -> e().keyBuilderShow(0, "", -1));
        t.sleep(3);
        t.check("[mod:*] is off without a picked row or mod filter", () -> !e().press("kb.mod"), null);
        pressed("kb.mobany", "mob:*");
        // mobs: pick the zombie, then <mod>:*, mob:<mod>:*, *
        t.act(() -> {
            e().keyBuilderShow(1, "", -1);
            e().keyBuilderPick("minecraft:zombie");
        });
        t.sleep(3);
        t.check("picked mob -> mob:*@minecraft:zombie", () -> "mob:*@minecraft:zombie".equals(e().keyBuilderResult()), (Supplier<?>) () -> e().keyBuilderResult());
        pressed("kb.mod", "mob:*@minecraft:*");
        pressed("kb.mobany", "mob:minecraft:*@minecraft:*");
        t.act(() -> e().dialogType("zombie"));
        t.sleep(4);
        t.screenshot("whm_wild_keybuilder");
        t.check("search text does not change the result", () -> "mob:minecraft:*@minecraft:*".equals(e().keyBuilderResult()), (Supplier<?>) () -> e().keyBuilderResult());
        pressed("kb.any", "mob:minecraft:*@*");
        t.act(() -> e().dialogOk());
        t.act(() -> e().field("dm").setText("{player} WHMT-W-ED1"));
        t.act(() -> e().done());
        t.waitFor("rule from the builder saved", () -> read().contains("mob:minecraft:*@*"), 100);
        // second rule: damage list with the mod filter only -> <mod>:*, dimension *
        t.act(() -> e().newEntry());
        t.sleep(2);
        t.act(() -> e().openKeyBuilder());
        t.act(() -> e().keyBuilderShow(0, "Minecraft", -1));
        t.sleep(3);
        pressed("kb.mod", "minecraft:*");
        t.act(() -> e().keyBuilderShow(3, "", -1));
        t.sleep(3);
        pressed("kb.any", "minecraft:* @dim:*");
        t.act(() -> e().dialogOk());
        t.check("key field takes the result", () -> "minecraft:* @dim:*".equals(e().field("key").text), (Supplier<?>) () -> e().field("key").text);
        t.act(() -> e().field("dm").setText("{player} WHMT-W-ED2"));
        t.act(() -> e().done());
        t.waitFor("second builder rule saved", () -> read().contains("minecraft:* @dim:*"), 100);
        t.act(() -> {
            e().key(TemplateEditor.K_ESCAPE, false, false);
            if (e() != null) e().key(TemplateEditor.K_ESCAPE, false, false);
        });
        t.waitFor("editor closed", () -> !p.packEditorOpen(), 40);
        test("mob:minecraft:zombie", a("WHMT-W-ED1"), a("WHMT-W-ED2"));
        test("mob:somemod:beast", a("WHMT-W-SOMEMODMOB"), a("WHMT-W-ED1"));
        test(SelfTest.id("fall"), a("WHMT-W-ED2"), a("WHMT-W-ED1"));
        test("somemod:acid", a("WHMT-W-SOMEMOD"), a("WHMT-W-ED2"));
        // ---- personal: names pick the most specific key, ignore hides on any match
        t.act(() -> {
            WhmConfig.client.putMapEntry("renameMap", "*", "WHMT-P-ANY");
            WhmConfig.client.putMapEntry("renameMap", "*@*", "WHMT-P-ATTACKER");
            WhmConfig.client.putMapEntry("renameMap", "mob:minecraft:zombie @item:*", "WHMT-P-ARMEDZOMBIE");
        });
        t.check("personal: *@* beats * for a hit with an attacker", () -> "WHMT-P-ATTACKER".equals(ClientCore.options().personalRename(t.find(SelfTest.id("arrow")))),
            (Supplier<?>) () -> ClientCore.options().personalRename(t.find(SelfTest.id("arrow"))));
        t.check("personal: * for a hit without attacker", () -> "WHMT-P-ANY".equals(ClientCore.options().personalRename(t.find(SelfTest.id("fall")))), null);
        t.check("personal: two conditions beat *@*", () -> "WHMT-P-ARMEDZOMBIE".equals(ClientCore.options().personalRename(t.find("mob:minecraft:zombie"))),
            (Supplier<?>) () -> ClientCore.options().personalRename(t.find("mob:minecraft:zombie")));
        t.cmd("/whm", "WHMT-P-ARMEDZOMBIE", 60);
        t.check("/whm shows the personal names (arrow and creeper *@*)", () -> t.countLines("WHMT-P-ATTACKER") == 2 && has("WHMT-P-ANY"), (Supplier<?>) t::chatText);
        t.act(() -> WhmConfig.client.toggleIgnore(IGN));
        t.check("personal ignore " + IGN + " hides the arrow only", () -> ClientCore.options().ignored(t.find(SelfTest.id("arrow")))
            && !ClientCore.options().ignored(t.find("mob:minecraft:zombie")), null);
        t.cmd("/whm", "WHMT-P-ARMEDZOMBIE", 60);
        t.check("/whm leaves the ignored arrow out (the creeper keeps *@*)", () -> t.countLines("WHMT-P-ATTACKER") == 1, (Supplier<?>) t::chatText);
        // ---- clean up
        t.act(() -> {
            WhmConfig.client.toggleIgnore(IGN);
            WhmConfig.client.putMapEntry("renameMap", "*", "");
            WhmConfig.client.putMapEntry("renameMap", "*@*", "");
            WhmConfig.client.putMapEntry("renameMap", "mob:minecraft:zombie @item:*", "");
            PackEditorPlan.deleteTree(dir());
        });
        t.cmd("/whm reload", "reloaded", 60);
        t.check("clean after the wildcard plan", () -> V13RulesPlan.fileRules() == 0 && !WhmConfig.client.ignoredDamageIds.contains(IGN)
            && WhmConfig.client.renameMap.isEmpty(), (Supplier<?>) () -> WhmConfig.client.renameMap);
    }
}
