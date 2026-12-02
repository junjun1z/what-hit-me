# What Hit Me? - feature notes

Machine-readable summary of what the code does (version 2.0.0). Source of truth: the code and `en_us.json`.
Mod id `whathitme`, Minecraft 1.7.10 - 26.3, Forge / Fabric / NeoForge, 63 builds. No required dependencies (Fabric: Fabric API; Mod Menu optional). Forge / NeoForge: no Mixins, no coremods.

## Install modes

| Installed on | Works? | What you get |
|---|---|---|
| Client + server | yes | Accurate data from the server (raw damage before armor, mitigation %, absorption, attacker weapon/enchantments, owner, i-frame / shield flags). Translated text (10 languages), clipboard buttons. The server applies the pack rules to every record and sends each player the settings and locks resolved for that player. |
| Client only (server without the mod, or vanilla server) | yes | Client fallback: the client compares its own health and, only when it drops, guesses the cause (fall, lava, fire, drowning, suffocation, void, nearby mob / projectile / creeper / TNT, poison, wither, starvation). Entries are labelled `[Client Est.]`. Death message is taken from the death screen. `inspect` is not available. The local pack gives names / tips / ignore; conditions count as not met; nothing is hidden. Single player always counts as "both" (the integrated server has the mod). |
| Server only (players without the mod, even plain Forge clients) | yes | The server sends readable English chat (no translation keys): respawn summary, totem / heavy-hit alerts, all `/whm` commands. `[Copy ID]` puts the id into the chat box (SUGGEST_COMMAND) because the client cannot copy to the clipboard. Per-player `togglechat` and `ignore` are stored in the player's persistent NBT. |
| Mixed (some players have it) | yes | Each player gets the best mode for their client. The server knows who has the mod (a hello packet once per login). |

Nothing is sent to the chat on join. Packets are only sent on death, totem / heavy hit, when a command asks for data and when a player's resolved settings change. Never per hit.

Version rule (protocol 4): only the same major version plays together. A 1.x client is disconnected by a 2.0 server at its hello (`whathitme.kick.old`, any `requireClientMod`); a 2.0 client leaves a 1.x server from the next client ticks (`whathitme.kick.oldserver`). Clients without the mod still join.

## Commands (`/whm`, alias `/whathitme`, everything Tab-completes)

op = permission level 2 (`PlayerHandle.isAdmin()`), or single player with cheats enabled. `/whm help` and completion: op-only commands (inspect, test, reload) hidden for non-ops, commands locked by the pack hidden for everyone (`CommandText.visible`).

| Command | What it does | Permission |
|---|---|---|
| `/whm` or `/whm history` | Recent damage taken; hover a line for details; `[Copy ID]` `[Mute]`. | everyone |
| `/whm last` | Full recap of the last death. | everyone |
| `/whm snapshot [n]` | Saved totem / heavy-hit snapshots (1 = newest). | everyone |
| `/whm stats` | Total deaths, total damage taken, top 5 causes. | everyone |
| `/whm effects` | Active effects with mod, level, time left, `[Milk ✔]`/`[Milk ✖]`. | everyone |
| `/whm togglechat` | Respawn chat summary on/off. | everyone |
| `/whm search <query>` | Damage types, mobs, effects; `#tags`, `@modid`, text. | everyone |
| `/whm template` / `preview <output>` / `reset [output]` | Template editor / render / delete personal templates. | everyone |
| `/whm config` / `<key>` / `<key> <value>` | Settings screen / show / change; locked keys and keys decided by progress are refused. | client keys: everyone; common keys: viewing everyone, changing op |
| `/whm pack` | Pack editor (op, server with the mod 2.x). Personal mode: the settings screen's Pack editor button. | op |
| `/whm inspect <player>` | Last death + history of an online player (that player's progress for rules). | op |
| `/whm test <damage_id> [entity] [item] [dim] [--as <player>] [--assume <cond>]...` | Field -> rule lines, hidden, enforced, ignored, name, tip, triggers (not run), death message, chat preview. | op |
| `/whm reload` | Reload cfg files, pack folder, scripts; rescan; report files, warnings, 1.3 files, script registrations. | op |
| `/whm server <subcommand>` | Run the server command from a modded client. | needs the mod on the server |
| `/whm copy`, `/whm copyrecap`, `/whm help` | Buttons / command list. | client / everyone |

Command access (`PackSettings.COMMANDS`, `"command.<name>"`): all / op / none. history, last, snapshot, effects, stats, search, togglechat, template, config (default all); inspect, test (op or none, default op); pack, reload always op (`FIXED_OP`). Internal button commands: copy, copyrecap, mute. `/whm server` hidden and refused in single player.

## Damage ids

- Melee by an entity: `mob:<entity registry id>`, e.g. `mob:minecraft:zombie`, `mob:minecraft:player`, `mob:lycanitesmobs:...`.
- Everything else: `<modid>:<DamageSource type>`, e.g. `minecraft:fall`, `minecraft:arrow`, `minecraft:outOfWorld`, `minecraft:explosion.player`, `draconicevolution:...`. The mod id is found from: vanilla type list, the DamageSource subclass's jar, a `modid.` prefix in the type, or (once per new type) the mod class that called `attackEntityFrom`. Unknown = `unknown:`.
- The attacker of a projectile is kept separately (attacker = shooter, "via Arrow").

Properties shown: Bypasses Armor (`isUnblockable`), Bypasses Magic (`isDamageAbsolute`), Magic, Fire, Explosion, Projectile, Through Shield (hit while blocking), Ignores I-Frames (fresh hit within 10 ticks of the previous one), Bypasses Creative. Badges: `[Invisible]` attacker, `[Totem]`, `[Heavy Hit]`, `[Client Est.]`, ☠ killing blow.

## Screens / chat

- Death screen panel (`GuiGameOver`): killing blow, death message, properties, scrollable hit list (mouse wheel), hover tooltip per line, "Last Xs Total", tip. Drag the header to move (position saved to offsetX/offsetY on release; no drag and nothing saved while the pack locks offsetX or offsetY), `[-]`/`[+]` minimize (saved; no button while the pack locks minimized), `[Copy]` copies the recap.
- Respawn chat summary (format from the spec): header, ☠ Killing Blow (hover details, [Copy ID] [Mute]), ⚠ Properties, Σ Last 10s Total (hearts, hits), ✎ Tip, ➜ [Click here for full death recap] (/whm last), ✖ To disable this message, run /whm togglechat, footer.
- Totem alert: "⚠ [What Hit Me?] A Totem of Undying saved you! Last hit: ... [Details]" (details = /whm snapshot 1). Also "Lethal damage was prevented!" when another mod saved the player (Forge / NeoForge 1.13+: only a cancelled death event, since the damage event amount can still be reduced by mods like First Aid; otherwise the hit counts as heavy), and "Heavy hit: X took Y at once." for hits >= heavyHitThreshold of max health.
- Damage is shown in hearts (HP / 2) with ❤. Smart merge: same id + same source within mergeWindowSeconds -> one line "x12 hits".
- Automatic tips by type / property (fall, fire, drowning, void, explosion, projectile, bypasses armor, absolute, magic, wither, invisible attacker, melee, player, ...), overridden by rule tips (and personal tips).

## Config files (`config/whathitme/`, Forge Configuration, re-read by `/whm reload`)

In-game screen (`ConfigEditor`, every version and loader; `/whm config`, Mods list / Mod Menu / NeoForge config entry): groups Display, Tracking, Layout (client file), Commands and Personal (read-only status), World / server (common file); values saved at once (`changed-settings.json` remembers keys set in game), ↺ = back to the modpack default, locked rows grey ("locked by the modpack"), rows with unlock conditions read-only ("unlocks with progress" / "unlocked by progress").

An element is shown only if it is true in BOTH `whathitme-common.cfg` and `whathitme-client.cfg`. Pack settings: a pack value is the default while the player has not chosen a value; a locked pack value always applies. On a 2.0 server the client file follows the server's pack.

### Both files - category `display` (all default `true`)
enableDeathScreenPanel, enableRespawnChatSummary, enableTotemChatAlert, enableHeavyHitSnapshot, showTimestamp, showDamageAmount, showMitigationDetails, showSmartMergeHitCount, showSourceModName, showDamageProperties, showInternalDamageId, showAttackerName, showAttackerWeapon, showAttackerDistance, showAttackerInvisibility, showEntityOwner, showActionButtons, showToggleChatNotice, showMaxHpPercentage, showEnvironmentContext, showReflectedBadge, showArmorBreakEvents, includeEquipmentInCopy, includeCoordsInCopy.
Tips: enableAutoHints, enableCustomHints (common only), showHints (client only). They replace showHintsAndTips (1.0 / 1.1); an old showHintsAndTips=false sets all three false, then the old key is removed.

### Category `filters` (renameMap / hintMap / ignoredDamageIds: client file only = the player's own entries)
| key | default | meaning |
|---|---|---|
| minDamageThreshold | 0.05 | damage (health + absorption) below this is not recorded |
| heavyHitThreshold | 0.8 | one hit >= this part of max health = heavy hit (snapshot + alert) |
| ignoredDamageIds | [] | ids to hide, `*` wildcard (`mob:minecraft:*`) |
| renameMap | [] | `id = Custom Name` or `id = lang:translation.key`; `&` colors; `*` in id allowed |
| hintMap | [] | `id = Tip text` or `id = lang:translation.key` |

### Common only - category `tracking`
| key | default | meaning |
|---|---|---|
| historySize | 50 | records per player (fixed ring buffer, 5-500) |
| mergeWindowSeconds | 3.0 | smart merge window (0 = off) |
| summarySeconds | 10 | window of "Last Xs Total" |
| recapSeconds | 30 | how far back a death recap / snapshot goes |
| maxSnapshots | 5 | totem / heavy-hit snapshots kept per player |

### Client only - category `layout`
| key | default | meaning |
|---|---|---|
| anchorPoint | CENTER_LEFT | TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT, CENTER_LEFT, CENTER_RIGHT |
| offsetX / offsetY | 4 / 0 | offset from the anchor (saved by dragging; locked = no drag) |
| scale | 0.85 | panel scale |
| backgroundOpacity | 0.75 | 0.0 - 1.0 |
| maxVisibleLines | 8 | lines before scrolling |
| minimized | false | saved by the [-] button (locked = no button) |
| chatHistoryLines | 15 | lines shown by /whm history |

## Pack folder (2.0 format, `PackConfig`)

- `config/whathitme/pack/**/*.json`, sorted by top-level `order` (default 0) then path; `enabled: false` skips a file; `memo`. Comments and trailing commas allowed. Samples: rules/, settings/, templates/, custom/.
- Keys: `rules` (list), `templates` (output -> lines), `settings` (key -> value | {value, locked} | unlock conditions), `locks` {commands, personal, templates}, `disabledVariables`.
- Match keys (`MatchKey`): parts damage id, `@entity` / `@mob:` / `@entity:`, `@item:`, `@dim:` (separated by spaces, `&` or before `@`), all must match; `*` / `?` wildcards, case-insensitive; a part never matches an empty value (`@*` = has an attacker); `@dim:` also matches the id without namespace (wildcards too). No `mod:` condition. Personal maps: most narrowing parts wins (a damage id of only `*` does not count), then fewer wildcards, then first. `/whm reload` / editor warn about `mod:`, empty parts, several damage ids.
- Rule: `match` (required; composite key), `if` / `any` / `unless`, `then` / `else` branches with `name`, `hint`, `deathMessage`, `triggers` {commands, oncePerPlayer, cooldownSeconds}, `ignore` (true / false), `hide` (damage_id, attacker, mod, weapon, death_message, tip, properties, environment, owner, distance, position); `memo`, `enabled`.
- Priority = list order (files in load order, then scripts): per field the first rule whose key matches and whose active branch sets the field wins; empty = not set. `hide` is one field; only one trigger set runs per death; `ignore: false` stops later rules. A branch that hides fields enforces (personal names / tips / templates skipped).
- Settings: every key of both cfg files; locked = forced, value only = default; invalid values ignored with a warning. Unlock conditions only for display switches and `command.<name>`: if / any / unless, met value / lock, `else`, `message`; resolved per player by the server every 5 s; not met without a player.
- Warnings (reload, log, editor): unknown keys with "did you mean", wrong section types, rule without match (skipped), else without conditions, invalid setting values, conditions on non-display settings, non-number order, unknown / switched-off variables, condition problems.
- 1.3 keys (renameMap, hintMap, deathMessages, deathTriggers, defaultIgnoredDamageIds, lockedFeatures, top-level rule actions) are not read: log warning, op chat notice, pack editor banner with Convert (PackLegacy.convert) / Delete (PackLegacy.delete), backup `.backup/legacy-<time>/`.
- Death messages: Fabric mixin (everyone); Forge / NeoForge: modded clients replace the chat line and death screen text, vanilla clients keep vanilla; hidden death message without a rule message: `{player} was killed by {name}` / `{player} died`. `requireClientMod` warning on Forge / NeoForge.

## Templates and template editor

- Outputs hover, line, summary, alert, copy. Sources: personal `whathitme-client-templates.json` > pack `templates` > built-in; output locks (`locks.templates`), personal lock (`locks.personal: templates`). Syntax `{var}`, `{var|fallback}`, `{var:N}`, `&`, `lang:`; empty-placeholder lines dropped; switched-off variables render empty.
- Editor (`TemplateEditor`): tabs per output, wrapping line fields, variable list with descriptions (off variables grey), live preview by the real formatter, Save / Save to pack (single player with cheats) / Reset / Close; from the pack editor's Templates tab: Done saves the pack default.

## Pack editor (`PackEditor`, `PackStore`)

- Pack mode tabs Rules / Templates / Settings; personal mode tab "My names and tips". Server-authoritative edits with validation, backups (60 folders), 30 undo steps per player, notices for other editors, single pane below 400 GUI px.
- Rule form: Rule on, match key + Pick..., conditions (+ Condition... picker with All of / Any of / None of, + Type one), actions in one column or "Conditions met" / "Conditions not met" columns, memo, preview (= /whm test --as --assume, field -> rule).
- Pickers: damage ids (fire / magic / explosion / projectile / bypasses armor), mobs (boss / hostile / neutral / passive), items (weapon / armor / tool / food / block), dimensions (server levels incl. unvisited; 1.12.2 and older: dimension ids); search + All mods filter.
- Settings tab: groups Display, Tracking, Layout, Templates (output locks + variables), Commands, Personal; row = value control, ↺, if (unlock dialog), lock; group lock-all; search.
- Templates tab: per output source, Edit..., Reset, lock.

## Script API 2 (`io.github.junjun1z.whathitme.api.WhatHitMeApi`, API_VERSION 2)

- registerCondition, registerVariable, listen (damageRecorded, death, respawn, alert), onRegister, addRule (map / JSON), addTemplate, setSetting(owner, key, value, locked), setSettingRule(owner, key, map / JSON), lock(owner, group, name) (LOCK_COMMANDS / LOCK_PERSONAL / LOCK_TEMPLATES), disableVariable, lastDeath, history, stats, test (getFieldRules, isIgnored), player, registrations, clear, removeHooks, rebuild, rebuildLater. Runtime rules come after the files; settings / templates replace by key; locks and variables add up.
- Bindings: KubeJS 1.x - 8 (`WhatHitMe` global, events), CraftTweaker 5 - 21 and 1.12.2, MineTweaker 3 / CraftTweaker 3.x incl. GTNH; script method names `addRule`, `addTemplate`, `setSetting`, `setSettingRule`, `addLock`, `disableVariable`.

## Build / test

- `./gradlew collectJars` (JDK 25 runs Gradle; toolchains downloaded). Version: `mod_version` in gradle.properties (2.0.0), overridden by `-Pmod_version` / `MOD_VERSION`. 63 jars in `build/dist/`.
- Self-test: `-Pselftest` builds `build/devlibs/whathitme-selftest.jar` (devtest, never in release jars); `config/whathitme/selftest.flag` modes sp, sp-config, sp-layout, mp-mod, mp-nomod, scripts, quests, media, ... See BUILD.md.

## Screenshots

docs/screenshots/ (death screen, respawn chat, history, effects, search, totem, modpack death screen) and wiki/public/images (2.0 pack editor, settings screen, pickers, unlock dialog, 1.3 banner, GIFs; ja/ = Japanese).
