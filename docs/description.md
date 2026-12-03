# What Hit Me?

See exactly what killed you. **Works in any modpack, with any combination of mods — no required dependencies.**

![What Hit Me? in action: death screen recap, hover details, respawn chat summary](https://raw.githubusercontent.com/junjun1z/what-hit-me/main/docs/hero.gif)

What Hit Me? records the damage a player takes and explains a death in plain words: the killing blow, the attacker and its mod, how much armor helped, whether the damage ignored armor, and what to do about it next time. It runs on the client, on the server, or both, and adds no blocks or items. Minecraft 1.7.10 - 26.3 on Forge, Fabric and NeoForge: 63 builds, each one started and tested in game.

**What Hit Me? 2.0 for modpack makers:**

- **One kind of entry: rules.** A match key (damage, attacker, weapon, dimension), optional conditions, and what to do when they are met or not met: name, tip, death message, commands, ignore, hide. The first rule from the top wins for each field.
- **Secrets until players get there:** a boss shows as `???` with no tip until its quest is done (FTB Quests, Better Questing incl. GTNH, Heracles, Game Stages, advancements, scoreboard, scripts).
- **Settings and locks in one screen:** every setting with its pack value and a lock on the same row; choose who may use each command (everyone, operators, nobody); lock personal features; switch template variables off.
- **Unlock with progress:** armor details, chat buttons or `/whm stats` can unlock when a quest is done, with a chat message.
- **In-game pack editor** `/whm pack`: rules in one or two columns with a live preview, pickers for every damage id, mob, item and dimension with filters, Templates and Settings tabs. No JSON needed, with backups and undo.
- **Scripts:** KubeJS, CraftTweaker and MineTweaker add rules, settings, conditions, variables and listeners.

| Before the quest | After the quest |
|---|---|
| ![Boss hidden as ???](https://raw.githubusercontent.com/junjun1z/what-hit-me/main/wiki/public/images/rules-before-ftb.webp) | ![Name and tip shown](https://raw.githubusercontent.com/junjun1z/what-hit-me/main/wiki/public/images/rules-after-ftb.webp) |

Full documentation with screenshots and examples, in English and Japanese: [wiki](https://junjun-lab.vercel.app/what-hit-me/).

## For modpack makers

### Why include it

- Fewer "what killed me?" questions in your Discord and issue tracker. Players see the attacker, the mod and the damage type themselves.
- Guide players through your pack's dangers with your own names and tips, matched by damage type, attacker, weapon and dimension.
- Keep secrets until players get there, and unlock details with progress.
- Make every text match your pack: templates, death messages, and an in-game editor for all of it.
- Safe to add late: no dependencies, no world data, no blocks or items, nothing in chat on join. Remove it any time.

### Rules

Everything lives in `config/whathitme/pack/` (any `.json` file, any subfolder) or is made in game with `/whm pack`:

```json
{
  "rules": [
    {
      "match": "*@minecraft:wither_skeleton",
      "if": ["advancement:minecraft:nether/find_fortress"],
      "then": { "name": "&8Ashen Sentinel", "hint": "Its blade inflicts Wither. Carry a bucket of milk." },
      "else": { "name": "???", "hide": ["attacker", "mod", "weapon", "tip"] }
    },
    { "match": "minecraft:lava @dim:minecraft:the_nether", "then": {
        "hint": "Carry Fire Resistance potions in the Nether.",
        "deathMessage": "&6{player} tried to swim in lava without Fire Resistance" } },
    { "match": "mob:minecraft:creeper", "then": { "triggers": { "commands": ["give {player} minecraft:bread 4"], "oncePerPlayer": true } } },
    { "match": "minecraft:cactus", "then": { "ignore": true } }
  ]
}
```

- **Match keys:** damage id, `@entity`, `@item:` (attacker's weapon) and `@dim:` in any order, with `*` / `?` wildcards: `*@twilightforest:lich` is every hit by the Lich.
- **Conditions:** `if` (all), `any` (one of), `unless` (none) with `advancement:`, `tag:`, `score:`, `stage:`, `ftbquests:`, `bq:`, `heracles:` and `script:`. With conditions a rule has a `then` (met) and an `else` (not met).
- **Actions:** `name`, `hint`, `deathMessage`, `triggers` (console commands with `oncePerPlayer` / `cooldownSeconds`), `ignore`, `hide` (parts shown as `???` and never sent).
- **Priority is the list order:** for each field the first rule from the top that sets it wins, so the name, tip and death message of one hit can come from different rules. An empty field falls through.
- The server decides and removes hidden data before anything is sent. Finishing a quest reveals old entries too.

![A rule in the pack editor: match key, condition, "Conditions met" and "Conditions not met"](https://raw.githubusercontent.com/junjun1z/what-hit-me/main/wiki/public/images/pack-editor.webp)

### Settings and locks

```json
{
  "settings": {
    "showTimestamp": { "value": false, "locked": true },
    "historySize": { "value": 100 },
    "showMitigationDetails": {
      "if": ["ftbquests:1A2B3C4D5E6F7081"], "value": true,
      "else": { "value": false, "locked": true },
      "message": "&aArmor details unlocked"
    }
  },
  "locks": { "personal": ["renames"], "templates": ["copy"] },
  "disabledVariables": ["attacker_distance"]
}
```

- Every setting gets a **pack value** (the default for players) and a **lock** (forced; players cannot change it). In game: the Settings tab of `/whm pack`, one row per setting, grouped into Display, Tracking, Layout, Templates, Commands and Personal, with a lock-all toggle per group.
- **Who may use each command:** everyone, operators only, or nobody (operators neither), e.g. `"command.search": "op"`. Commands a player cannot use disappear from their `/whm help` and Tab completion. `/whm pack` and `/whm reload` always stay with operators, so the pack can always be fixed in game.
- **Personal locks:** players' own names, tips, hidden damage or templates.
- **Template variables** can be switched off: they render empty everywhere, also in rules.
- **Unlock conditions** for display switches and commands: each player gets the "met" or "not met" value, decided by the server and checked again every few seconds, with an optional chat message. Players see "unlocks with progress" in their settings screen.

![The Settings tab: values, unlock conditions and locks](https://raw.githubusercontent.com/junjun1z/what-hit-me/main/wiki/public/images/pack-editor-settings.webp)

### In-game pack editor

`/whm pack` (or **Pack editor...** in the settings screen) for single player with cheats and operators, on every version and loader:

- **Rules tab:** each JSON file is a category (sub-folders are groups) with load order, on / off switch and memo. The rule form has the match key, conditions, actions in one column (no conditions) or two columns "Conditions met" / "Conditions not met", a memo, and a preview "For this hit it becomes:" that names the rule each field comes from, as any player and assuming conditions.
- **Pickers** for damage ids, mobs, items (every item of every mod) and dimensions (also ones nobody visited), with search, mod filter and kind filters (fire / magic / explosion / projectile / bypasses armor; boss / hostile / neutral / passive; weapon / armor / tool / food / block).
- **Templates tab:** the five outputs with Edit (live preview), Reset and lock. **Settings tab:** see above.
- The server checks every edit, writes the file and reloads at once; every player gets the change. Backups in `config/whathitme/.backup/` and 30 undo steps.
- Files of the old 1.3 format are not read: a red banner names them and converts or deletes them, with a backup.

![Adding a rule in the pack editor](https://raw.githubusercontent.com/junjun1z/what-hit-me/main/wiki/public/images/pack-editor-add-rule.gif)

### Templates

Rewrite what the mod shows, line by line, with `{variables}`: the hover details, the panel and history line, the respawn summary, the alerts and the copy text. 40+ variables, `{var|fallback}`, `{damage:2}`, `&` colors and `lang:` keys; a line whose placeholders are all empty is left out. Sources: personal > pack > built-in, unless the pack locks the output. [Variable list](https://junjun-lab.vercel.app/what-hit-me/modpack/templates).

![Template editor with live preview](https://raw.githubusercontent.com/junjun1z/what-hit-me/main/wiki/public/images/template-editor.gif)

### Death messages

A rule's `deathMessage` replaces the vanilla death message. Fabric servers replace it for everyone; Forge / NeoForge servers for players with the mod (there is no event to change it for the others). Turn on `requireClientMod` if nobody may see the vanilla text.

### Quest mods and scripts

- FTB Quests, Better Questing (also the GTNH fork and Better Questing Unofficial), Heracles / Odyssey Quests and Game Stages are read directly, each tested on every Minecraft version and loader it exists for. Never required. [Quest mods](https://junjun-lab.vercel.app/what-hit-me/modpack/quest-mods).
- KubeJS (1.12.2 - 26.1.2), CraftTweaker (1.12.2 - 1.21.1) and MineTweaker 3 / CraftTweaker 3.x (1.7.10 - 1.11.2): `addRule`, `addTemplate`, `setSetting`, `setSettingRule`, `addLock`, `disableVariable`, `script:` conditions, `{script:}` variables, events (`damageRecorded`, `death`, `respawn`, `alert`) and read access. Other mods can use the same Java API. [Script integration](https://junjun-lab.vercel.app/what-hit-me/modpack/scripts).

```js
// kubejs/server_scripts/whathitme.js
WhatHitMeEvents.register(event => {
  event.condition('veteran', 'Has killed the Wither', player => player.stages.has('wither_down'))
  event.addRule({ match: '*@minecraft:wither', if: ['script:veteran'],
    then: { name: '&5The Withered King' }, 'else': { name: '???', hide: ['attacker', 'mod'] } })
  event.setSettingRule('command.stats', '{"if": ["script:veteran"], "value": "all", "else": {"value": "none"}}')
})
```

### Testing

`/whm test <damage_id> [entity] [item] [dim] --as <player> --assume <condition>` shows which rule each field comes from, the name, tip, triggers (not run), death message and the chat summary. `/whm reload` reports unknown keys ("did you mean `hint`?"), wrong types, invalid setting values, rules without `match`, condition problems and missing quest mods.

### Versions and requireClientMod

Clients and servers play together with the same major version (2.x with 2.x); a 1.x client gets a clear update message. Players without the mod can always join, unless the server sets `requireClientMod`, which refuses them with a readable message.

### Can I include it in my modpack?

Yes. It is MIT licensed. No need to ask.

## For players

- **Death screen panel.** A recap next to the vanilla death screen: killing blow, death message, damage properties, every hit from the last 30 seconds, the "Last 10s Total" and a tip. Hover a line for details. Drag the header to move it, `[-]` to minimize, mouse wheel to scroll, `[Copy]` to copy the recap.
- **Respawn chat summary.** After respawning, a short summary in your own chat only: killing blow, properties, total damage in the last 10 seconds, a tip and a link to the full recap. Turn it off with `/whm togglechat`.
- **Damage history.** `/whm` lists recent hits, alive or dead. Repeated damage from the same source (fire, poison, a cactus) is merged into one line with a hit counter (`x12 hits`).
- **Details on hover.** Damage before and after armor, mitigation %, absorption used, health after the hit, attacker weapon and enchantments, distance, invisible attacker, owner of turrets, pets and arrows, the mod that added it, and the internal damage id.
- **Damage as a share of max health.** `[-12.0 ❤ (30% Max HP)]` keeps big numbers readable in packs that raise max health.
- **Where it happened.** For damage without an attacker (fire, lava, cactus, modded acid or shock blocks), the hover shows the block or fluid at your feet and body and the items in your hands.
- **Reflected damage, armor break, totem and revive snapshots, heavy-hit alerts.**
- **Copy for a bug report.** `[Copy Recap]` copies the recap as Markdown with dimension, max health, armor and effects.
- **Your death statistics** (`/whm stats`: each cause with the mobs behind it), **effects with milk curability** (`/whm effects`) and **search** for damage types, mobs and effects (`/whm search #fire`, `@modid`).
- **Settings screen on every version.** `/whm config`, the mods list on Forge and NeoForge, or Mod Menu on Fabric: groups, search, values saved at once, rows the modpack locked shown greyed out.
- **Your own names, tips and hidden damage** (personal mode from the settings screen, the `[Mute]` button) and your own templates with a live preview (`/whm template`), unless the modpack locks them.

![The settings screen](https://raw.githubusercontent.com/junjun1z/what-hit-me/main/wiki/public/images/config.webp)

| Respawn chat | History | Effects |
|---|---|---|
| ![Respawn chat](https://raw.githubusercontent.com/junjun1z/what-hit-me/main/docs/screenshots/respawn-chat.png) | ![History](https://raw.githubusercontent.com/junjun1z/what-hit-me/main/docs/screenshots/history.png) | ![Effects](https://raw.githubusercontent.com/junjun1z/what-hit-me/main/docs/screenshots/effects.png) |

| Search | Totem alert |
|---|---|
| ![Search](https://raw.githubusercontent.com/junjun1z/what-hit-me/main/docs/screenshots/search.png) | ![Totem](https://raw.githubusercontent.com/junjun1z/what-hit-me/main/docs/screenshots/totem.png) |

## Built to stay out of the way

- **Only players are tracked.** Every damage and death handler returns on its first line for any other entity, so mob fights are not touched.
- **No server tick handlers.** Time windows, merging, reflected damage and cooldowns compare timestamps; the few checks that must wait for the end of a hit are queued once on the server's task queue.
- **Network traffic only when there is something to show:** on death, on a totem / heavy hit, on a command, and when a player's unlocked settings change. Never per hit.
- **Smart mod-list cache.** Damage types, mobs and effects are scanned once and saved together with a hash of the mod list.
- **Every hook is guarded.** Event handlers, packet handlers, scans and screens catch their own errors and fall back to "unknown", so a broken damage source, entity or item from another mod is not passed on as a crash.

## Install modes

| Installed on | What players get |
|---|---|
| Client and server | Full, accurate data from the server, text in the player's language, clipboard buttons. The server's rules, settings and locks apply to everyone. |
| Client only | Client fallback on servers without the mod: the client compares its own health and guesses the cause. Entries are marked `[Client Est.]`. |
| Server only | Players without the mod (even plain clients) get readable English chat: respawn summary, alerts and all `/whm` commands. |

Single player counts as "client and server". Mixed servers work too: each player gets the best mode their client supports.

## Commands

All commands are `/whm` (alias `/whathitme`) and Tab-complete. "Op" means permission level 2 on a server, or single player with cheats enabled. `/whm help` lists only the commands you can use.

| Command | What it does | Who |
|---|---|---|
| `/whm` or `/whm history` | Recent damage taken | Everyone |
| `/whm last` | Full recap of your last death | Everyone |
| `/whm snapshot [n]` | Saved totem / heavy-hit snapshots | Everyone |
| `/whm effects` | Active effects, their mod, and whether milk cures them | Everyone |
| `/whm stats` | Your deaths per cause and attacker, total deaths and damage taken | Everyone |
| `/whm search <text\|#tag\|@modid>` | Search damage types, mobs and effects | Everyone |
| `/whm togglechat` | Respawn chat summary on / off | Everyone |
| `/whm template` | Template editor | Everyone (mod on the client) |
| `/whm config [key] [value]` | Settings screen, or show / change a setting | Everyone; world settings: op |
| `/whm pack` | Pack editor | Op (mod on the server) |
| `/whm inspect <player>` | Last death and history of an online player | Op |
| `/whm test <damage_id> [entity] [item] [dim] [--as <player>] [--assume <cond>]` | Which rules decide name, tip, death message and triggers | Op |
| `/whm reload` | Reload the config files and the pack folder | Op |

The modpack chooses who may use each command (everyone, operators, nobody); a player only sees the commands they can use. Your own names, tips and hidden damage are edited in personal mode (`/whm config`, **Pack editor...**).

## Supported versions

| Minecraft | Forge | Fabric | NeoForge |
|---|---|---|---|
| 1.7.10 | ✔ | | |
| 1.8.9 | ✔ | | |
| 1.9 / 1.9.4 | ✔ | | |
| 1.10 / 1.10.2 | ✔ | | |
| 1.11 / 1.11.2 | ✔ | | |
| 1.12 / 1.12.1 / 1.12.2 | ✔ | | |
| 1.14 - 1.14.4 | 1.14.4 | ✔ | |
| 1.15 - 1.15.2 | 1.15.1 / 1.15.2 | ✔ | |
| 1.16 - 1.16.5 | 1.16.3 - 1.16.5 | ✔ | |
| 1.17 / 1.17.1 | 1.17.1 | ✔ | |
| 1.18.2 | ✔ | ✔ | |
| 1.19 - 1.19.4 | ✔ | ✔ | |
| 1.20 / 1.20.1 | ✔ | ✔ | 1.20.1 |
| 1.20.2 - 1.20.4 | ✔ | ✔ | 1.20.4 |
| 1.20.5 / 1.20.6 | 1.20.6 | ✔ | 1.20.6 |
| 1.21 / 1.21.1 | 1.21.1 | ✔ | ✔ |
| 1.21.2 - 1.21.5 | 1.21.3 - 1.21.5 | ✔ | 1.21.3 - 1.21.5 |
| 1.21.6 - 1.21.8 | 1.21.8 | ✔ | 1.21.7 / 1.21.8 |
| 1.21.9 - 1.21.11 | ✔ | ✔ | ✔ |
| 26.1 - 26.1.2 | 26.1.2 | ✔ | ✔ |
| 26.2 / 26.3 | ✔ | ✔ | ✔ |

Fabric needs [Fabric API](https://modrinth.com/mod/fabric-api) (on 1.21 / 1.21.1: Fabric API 0.116 or newer). [Mod Menu](https://modrinth.com/mod/modmenu) is optional. Forge and NeoForge need nothing else. Every listed version was started and tested in game.

## Supported languages

The mod follows your Minecraft language setting. 10 languages are included: English, 日本語, 简体中文, 繁體中文, 한국어, Русский, Deutsch, Français, Español, Português (Brasil). Players without the mod see English text sent by the server.

## FAQ

**Does it need anything else?**
On Forge and NeoForge, no. On Fabric, only Fabric API; Mod Menu is optional.

**Do players have to install it?**
No. On a server with the mod, players without it still get the chat summary and commands in English. Installing it on the client adds the death screen panel, translations, the settings screen and clipboard buttons. A server can require it with `requireClientMod`.

**Does it need a quest or script mod?**
No. FTB Quests, Better Questing, Heracles, Game Stages, KubeJS, CraftTweaker and MineTweaker are optional; their support loads only when they are installed. Without them, rules can still use advancements, scoreboard tags and scores.

**Will it conflict with other mods?**
On Forge and NeoForge it uses only standard events: no Mixins, no coremods. On Fabric it uses Fabric API events and a few tiny Mixins only where no event exists. No screen is replaced: the panel is drawn on top of the vanilla death screen.

**The chat summary is too much. How do I turn it off?**
`/whm togglechat`, or turn off `enableRespawnChatSummary` in the settings screen. Pack makers can set and lock it for everyone in the pack editor.

**Why are there no emoji?**
Older Minecraft fonts cannot render them, so every version uses the same symbols the game font has (☠ ⚠ ❤ ⚡) and text labels.
