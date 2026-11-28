# What Hit Me?

A Minecraft mod for Forge, Fabric and NeoForge (1.7.10 - 26.3) that shows exactly what killed you. **Works in any modpack, with any combination of mods — no required dependencies.**

![What Hit Me? in action: death screen recap, hover details, respawn chat summary](https://raw.githubusercontent.com/junjun1z/what-hit-me/main/docs/hero.gif)

[日本語版 README](README.ja.md)

Download: [Modrinth](https://modrinth.com/mod/what-hit-me) · [CurseForge](https://www.curseforge.com/minecraft/mc-mods/what-hit-me) · [GitHub Releases](https://github.com/junjun1z/what-hit-me/releases). Full documentation (English / Japanese): [wiki](https://what-hit-me-wiki.vercel.app/).

![Death screen panel](docs/screenshots/death-screen.png)

- Minecraft 1.7.10 - 26.3: Forge, Fabric (needs Fabric API; Mod Menu optional) and NeoForge, 63 builds. The full table is in [docs/description.md](docs/description.md#supported-versions).
- Mod id `whathitme`
- Client, server, or both. No blocks or items. Forge / NeoForge: standard events only, no Mixins or coremods. Fabric: Fabric API events plus a few tiny Mixins where no event exists.
- License: MIT

## Design

- Only players are tracked: every damage and death handler returns on its first line for other entities. Fake players are ignored.
- No server tick handlers. Time windows, merging, reflected damage and cooldowns compare timestamps; checks that must wait for the end of a hit are queued once on the server task queue.
- Packets only on death, totem / heavy hit, commands and when a player's unlocked settings change. Never per hit.
- Smart catalog cache: damage types, mobs and effects are scanned once and saved with a SHA-256 of the sorted `modid:version` list. Same mod list on the next start: loaded from the cache. Different list or `/whm reload`: rescanned.
- Every event hook, packet handler, scan and screen catches its own errors and null values and falls back to "unknown", so a broken damage source, entity, item or text from another mod is not passed on as a crash.
- History is a fixed-size ring buffer per player of immutable records (primitives and strings, no entity references), dropped on logout.

## Features

- **Death screen panel**: killing blow, death message, damage properties, every hit from the last 30 seconds, "Last 10s Total" and a tip. Hover for details. Drag the header to move it, `[-]` to minimize, mouse wheel to scroll, `[Copy]` to copy the recap.
- **Respawn chat summary** in your own chat: killing blow, properties, total of the last 10 seconds, tip, link to the full recap. `/whm togglechat` turns it off.
- **Damage history** (`/whm`): recent hits, alive or dead. Repeated damage from the same source within 3 seconds is merged into one line (`x12 hits`).
- **Hover details**: damage before / after armor, mitigation %, absorption used, health after the hit, attacker weapon and enchantments, distance, `[Invisible]` attacker, owner of turrets / pets / arrows, source mod, internal damage id. `[Copy ID]` and `[Mute]` buttons.
- **Max HP share**: `[-12.0 ❤ (30% Max HP)]`, from the max health at the time of the hit.
- **Environment context**: for damage without an attacker, the block / fluid at the feet and at the body and the items in both hands, each with its mod. Merged repeated damage reads the world only on its first hit.
- **Reflected damage**: thorns, or damage from an entity the player hit within the last 50 ms, gets `[⚡ Reflected / Thorns]` and an automatic tip.
- **Armor break**: `[⚠ Broken: <armor>]` in the timeline when an armor piece breaks.
- **Totem and revive snapshots**: when a Totem of Undying saves you, another mod cancels your death or restores your health after it, or one hit takes 80% of your max health, the moment is saved and a chat alert with `[Details]` appears (`/whm snapshot`).
- **Health-overhaul mods**: a death with total health still above zero (First Aid style) is marked `[Localized / Vital Hit (Died with X.X ❤ total HP left)]`; a death without any damage event before it (`setHealth(0)`) still gets a killing blow from the death event.
- **`[Copy Recap]`** as Markdown, with dimension, coordinates (optional), max health, armor with enchantments and break state, and effects.
- **Stats** (`/whm stats`): total deaths, total damage taken, top 5 causes.
- **Effects** (`/whm effects`): active effects with mod, level, time left and `[Milk ✔]` / `[Milk ✖]`.
- **Search** (`/whm search`): damage types, mobs and effects by `#bypasses_armor`, `#absolute`, `#magic`, `#fire`, `#explosion`, `#projectile`, `#damage`, `#scanned`, `#mob`, `#effect`, `#debuff`, `@modid` or text. Terms can be combined (`@minecraft zombie`).
- **Damage id scanner**: mod damage ids are listed before anyone takes that damage (see below).
- **Settings screen**: `/whm config` opens it on every version and loader; also in the mods list (Forge / NeoForge) and in Mod Menu (Fabric, when installed). Groups, search, values saved at once; rows the modpack locked are greyed out, rows that unlock with progress say so.
- **Automatic tips** by damage type and properties, replaceable by the modpack's rules.
- **Your own names, tips and hidden damage** (`/whm pack personal`, `/whm rename`, `/whm sethint`, `/whm ignore`), unless the modpack locks them.
- **Templates**: rewrite the hover details, panel / history lines, respawn summary, alerts and copy text with `{variables}`, in the in-game **template editor** with a live preview (`/whm template`).
- 10 languages.

Older Minecraft fonts cannot render emoji, so the mod uses symbols the game font has (☠ ⚠ ❤ ⚡ Σ) and text labels.

## Install modes

| Installed on | What players get |
|---|---|
| Client and server | Accurate data from the server (raw damage, mitigation %, absorption, weapon, owner, shield and i-frame flags, armor, environment), text in the player's language, clipboard buttons. The server's rules, settings and locks apply to everyone. |
| Client only | Client fallback: the client compares its own health and, only when it drops, guesses the cause (fall, lava, fire, drowning, suffocation, void, nearby mob, projectile, explosion, poison, wither, starvation). Entries are marked `[Client Est.]`. `/whm inspect` is not available. |
| Server only | Players without the mod (even plain Forge clients) get English chat: respawn summary, totem / heavy-hit alerts and every `/whm` command. `[Copy ID]` puts the id into the chat box. `togglechat` and `ignore` are stored per player. |

Single player counts as "client and server". On mixed servers each player gets the best mode their client supports. Features turned off on the server are removed from the packets the server builds. Clients and servers play together with the same major version (2.x); a 1.x client on a 2.0 server gets an update message, a 2.0 client leaves a 1.x server. Players without the mod can always join unless the server sets `requireClientMod`.

## For modpack makers

### Why include it

- Fewer "what killed me?" questions: players see the attacker, its mod and the damage type themselves.
- Guide players through your pack's dangers with your own tips and names, matched by damage type, attacker, weapon and dimension. Hide noise.
- Keep secrets until players get there: a boss shows as `???` without a tip until its quest, advancement or stage is done; armor details or commands unlock with progress. FTB Quests, Better Questing, Heracles, Game Stages, KubeJS, CraftTweaker and MineTweaker are supported, all optional.
- Make it look like your pack: templates for every text, death messages, and an in-game editor for the whole setup.
- No dependencies, no world data, nothing in chat on join. Safe to add or remove at any time.

### Files

```
config/whathitme/
  whathitme-common.cfg            world / server settings
  whathitme-client.cfg            personal settings, panel layout, own names / tips / hidden damage (client)
  whathitme-client-templates.json personal templates (client)
  pack/                           pack definitions: rules, templates, settings (*.json, any subfolder)
  .cache/                         catalog_cache.json, stats_<uuid>.json, changed-settings.json
  .backup/                        files before a pack editor change or a 1.3 conversion
```

### Rules

Every pack entry is a rule: a match key, optional conditions, and actions in `then` (conditions met) and `else` (not met).

```json
{
  "rules": [
    { "match": "*@minecraft:wither_skeleton", "if": ["advancement:minecraft:nether/find_fortress"],
      "then": { "name": "&8Ashen Sentinel", "hint": "Its blade inflicts Wither. Carry a bucket of milk." },
      "else": { "name": "???", "hide": ["attacker", "mod", "weapon", "tip"] } },
    { "match": "minecraft:lava @dim:minecraft:the_nether", "then": { "hint": "Carry Fire Resistance potions in the Nether.",
        "deathMessage": "&6{player} tried to swim in lava without Fire Resistance" } },
    { "match": "mob:minecraft:creeper", "then": { "triggers": { "commands": ["give {player} minecraft:bread 4"], "oncePerPlayer": true } } },
    { "match": "minecraft:cactus", "then": { "ignore": true } }
  ]
}
```

- Match keys: damage id, `@entity`, `@item:`, `@dim:`, `*` / `?` wildcards (`*@twilightforest:lich` = every hit by the Lich).
- Conditions: `if` / `any` / `unless` with `advancement:`, `tag:`, `score:`, `stage:`, `ftbquests:`, `bq:`, `heracles:`, `script:` (`!` negates).
- Actions: `name`, `hint`, `deathMessage`, `triggers` (`commands`, `oncePerPlayer`, `cooldownSeconds`), `ignore`, `hide` (`damage_id`, `attacker`, `mod`, `weapon`, `death_message`, `tip`, `properties`, `environment`, `owner`, `distance`, `position`).
- Priority is the list order: files by `order` then path, rules in file order; for each field the first rule from the top that sets it wins. An empty field falls through.
- The server decides per player and removes hidden data before sending. Fabric servers replace death messages for everyone, Forge / NeoForge for players with the mod (`requireClientMod` keeps out the others).
- Files with the 1.3 keys (`renameMap`, `hintMap`, `deathMessages`, `deathTriggers`, `defaultIgnoredDamageIds`, `lockedFeatures`, old rules) are not read; the pack editor converts or deletes them with a backup.

### Settings and locks

```json
{
  "settings": {
    "showTimestamp": { "value": false, "locked": true },
    "historySize": { "value": 100 },
    "showMitigationDetails": { "if": ["ftbquests:1A2B3C4D5E6F7081"], "value": true,
      "else": { "value": false, "locked": true }, "message": "&aArmor details unlocked" }
  },
  "locks": { "commands": ["snapshot"], "personal": ["renames"], "templates": ["copy"] },
  "disabledVariables": ["attacker_distance"]
}
```

Pack value = the default for players; locked = forced. Command locks apply to everyone including operators. Display switches and command locks can take unlock conditions, decided per player by the server. Switched-off template variables render empty everywhere.

### Templates

Rewrite the hover details, panel / history line, respawn summary, alerts and copy text with `{variables}`, `{var|fallback}`, `{damage:2}`, `&` colors and `lang:` keys. Personal > pack > built-in, unless the pack locks the output. In-game editor with a live preview: `/whm template`.

### Scripts

KubeJS (1.12.2 - 26.1.2), CraftTweaker (1.12.2 - 1.21.1) and MineTweaker 3 / CraftTweaker 3.x (1.7.10 - 1.11.2): `addRule`, `addTemplate`, `setSetting`, `setSettingRule`, `addLock`, `disableVariable`, `script:` conditions, `{script:}` variables, events and read access (script API 2). Java API for other mods: `io.github.junjun1z.whathitme.api.WhatHitMeApi`.

### In-game pack editor

`/whm pack` (operators, single player with cheats): Rules tab with one or two action columns and a preview naming the rule of each field, pickers for damage ids, mobs, items and dimensions with filters, Templates tab, Settings tab, 1.3 banner. Server-authoritative, backups, 30 undo steps. Non-operators get personal mode.

### `/whm test`

`/whm test <damage_id> [entity] [item] [dim] [--as <player>] [--assume <condition>]` shows which rule each field comes from, name, tip, triggers (not run), death message and the chat summary.

### Damage id scanner

1.7.10 - 1.19.3: a background thread reads the class files of the mod jars (without loading classes) on a cache miss and collects damage source ids. 1.19.4+: the damage type registry. The ids appear in the pack editor's picker, `/whm search #scanned` and `/whm test` completion.

### Stats

`/whm stats` counts deaths per cause and the health actually lost. Up to 100 causes per player in memory; saved to `.cache/stats_<uuid>.json` only on death, logout and world save.

### Can I include it in my modpack?

Yes. MIT license, no need to ask.

## Commands

`/whm` (alias `/whathitme`), everything Tab-completes. "Op" = permission level 2, or single player with cheats enabled.

| Command | What it does | Who |
|---|---|---|
| `/whm` or `/whm history` | Recent damage taken | Everyone |
| `/whm last` | Full recap of your last death | Everyone |
| `/whm snapshot [n]` | Saved totem / heavy-hit snapshots (1 = newest) | Everyone |
| `/whm effects` | Active effects, mod, milk curability | Everyone |
| `/whm stats` | Deaths per cause, total deaths, damage taken | Everyone |
| `/whm search <text\|#tag\|@modid>` | Search damage types, mobs and effects | Everyone |
| `/whm togglechat` | Respawn chat summary on / off | Everyone |
| `/whm ignore <key>` | Hide / show a damage for you | Everyone |
| `/whm rename <key> <name...>` / `sethint <key> <tip...>` | Your own name / tip (empty removes it) | Everyone (modded client) |
| `/whm template` | Template editor; `preview <output>` / `reset [output]` | Everyone |
| `/whm config` | Open the settings screen (lists the settings for players without the mod) | Everyone |
| `/whm config <key> [value]` | Show or change a setting (`true`/`false`/`on`/`off`/`toggle`) | Personal keys: everyone; world keys: op |
| `/whm pack` | Open the pack editor | Op (needs the mod on the server) |
| `/whm pack personal` | Your own names, tips and hidden damage | Everyone (modded client) |
| `/whm inspect <player>` | Last death and history of an online player | Op |
| `/whm test <damage_id> [entity] [item] [dim] [--as <player>] [--assume <cond>]` | Which rules decide name, tip, death message and triggers | Op |
| `/whm reload` | Reload config files and pack folder, rescan the catalog | Op |
| `/whm server <subcommand>` | From a modded client: run it on the server | Needs the mod on the server |
| `/whm help` | The commands you can use | Everyone |

The modpack can lock the player commands (refused for everyone, hidden from help). `/whm copy` and `/whm copyrecap` are used internally by the `[Copy ID]` and `[Copy Recap]` buttons.

## Languages

English, 日本語, 简体中文, 繁體中文, 한국어, Русский, Deutsch, Français, Español, Português (Brasil).

`python tools/check_lang.py` lists keys missing or extra in each language compared to `en_us.json`.

## Building

Requires JDK 25 to run Gradle; the Java 8 / 17 / 21 / 25 toolchains of the targets are downloaded automatically.

```
./gradlew collectJars
```

The version comes from `mod_version` in `gradle.properties` (`-Pmod_version=X.Y.Z` overrides it). Every Minecraft version / loader is one target; all jars are copied to `build/dist/`. Layout, architecture, how to add a version, porting notes and the in-game self-test: [BUILD.md](BUILD.md).

Releases: pushing a tag such as `2.0.0` runs `.github/workflows/release.yml`, which builds every target and publishes the jars listed in `publish.json` to GitHub Releases, Modrinth and CurseForge with the matching section of [CHANGELOG.md](CHANGELOG.md).

## License

[MIT](LICENSE) © junjun1z
