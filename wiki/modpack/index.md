# Modpack makers: overview

## Why include What Hit Me?

- **Fewer "what killed me?" questions** in your Discord and issue tracker. Players see the attacker, its mod and the damage type themselves.
- **Guide players through your pack's dangers** with your own names and tips, matched by damage type, attacker, weapon and dimension.
- **Keep secrets until players earn them:** show `???` and no tip until the boss quest is done, unlock armor details or commands with progress.
- **Safe to add late:** no dependencies, no world data, no blocks or items, nothing in chat on join. Remove it at any time.
- **MIT license:** include it in any pack without asking.

## What you can customize

| Goal | Tool | Page |
|---|---|---|
| Give damage a better name, write your own tips | rule actions `name`, `hint` | [Names, tips, ignore & hide](/modpack/names-and-tips) |
| Hide noise (cactus, modded ticks) | rule action `ignore` | [Names, tips, ignore & hide](/modpack/names-and-tips#hiding-damage) |
| Replace vanilla death messages | rule action `deathMessage` | [Death messages](/modpack/death-messages) |
| Run commands when someone dies | rule action `triggers` | [Triggers](/modpack/death-triggers) |
| Keep things secret until the player progresses | rule conditions, `else`, `hide` | [Rules](/modpack/rules), [Conditions](/modpack/conditions) |
| Match by attacker, weapon, dimension | match keys | [Match keys](/modpack/match-keys) |
| Set defaults and lock settings | `settings` | [Settings & locks](/modpack/settings) |
| Lock commands and personal features | `locks` | [Settings & locks](/modpack/settings#commands) |
| Unlock settings and commands with progress | unlock conditions | [Settings & locks](/modpack/settings#unlock-conditions) |
| Rewrite the panel, hover, summary, alerts, copy text | `templates` | [Templates](/modpack/templates) |
| Switch template variables off | `disabledVariables` | [Settings & locks](/modpack/settings#templates) |
| Require the mod on every client | `requireClientMod` | [Versions & requireClientMod](/modpack/require-client-mod) |
| Use quest progress (FTB Quests, Better Questing, Heracles, Game Stages) | conditions | [Quest mods](/modpack/quest-mods) |
| Drive it from KubeJS / CraftTweaker / MineTweaker | script API 2 | [Script integration](/modpack/scripts) |
| Find every damage id of your pack | scanner, pickers | [Scanner & /whm test](/modpack/scanner) |
| Edit all of this in game | `/whm pack` | [Pack editor](/modpack/pack-editor) |

## Quick start (5 minutes)

1. Start the game (or server) once with the mod. It creates `config/whathitme/pack/` with commented examples.
2. Die to something in your pack, hover the killing blow and click `[Copy ID]`. Or open `/whm pack`, press **+ Add** and **Pick...** to browse every damage id, mob, item and dimension.
3. Create `config/whathitme/pack/mypack.json` (or press **Done** in the pack editor):

   ```json
   {
     "rules": [
       { "match": "minecraft:outOfWorld", "then": { "name": "&5The Abyss" } },
       { "match": "mob:minecraft:creeper", "then": { "hint": "Creepers hiss before exploding - sprint away!" } }
     ]
   }
   ```

4. Run `/whm reload` (op). It reports how many pack files were read and any problem. The pack editor reloads by itself.
5. Check the result without dying: `/whm test mob:minecraft:creeper`, or the preview under the rule in the pack editor.

## Where values come from

```
Rules (pack files, then scripts): first rule from the top per field
        |  personal names, tips, hidden damage of the player win (unless locked or the rule hides fields)
Templates: personal > pack > built-in (unless the output is locked)
Settings: locked pack value > the player's own value > pack value > built-in default
```

- **Display switches:** an element is shown only when it is on in both the player's file and the world / server file.
- **Automatic tips** are shown when no rule sets a tip and the tip is not hidden.

## Shipping it in a modpack

- Ship your `config/whathitme/pack/` folder (rules, templates, settings). Ship `whathitme-common.cfg` only if you changed world settings there; pack settings are the better place.
- Do **not** ship `whathitme-client.cfg` unless you want to force a panel layout; players change it.
- You can ship `.cache/` or leave it out; it is rebuilt automatically. Do not ship `.backup/` (pack editor backups).
- On a dedicated server, the server's files are what counts. The results are sent to every modded client.
- Clients and server need the same major version of What Hit Me? (2.x). Players without the mod can still join.

::: tip Translations
Every rule name, tip, death message and template line can be a translation key: `lang:mypack.hint.lava`. Add the keys to a resource pack (or your pack's KubeJS / resource loader assets) and every player sees their language.
:::
