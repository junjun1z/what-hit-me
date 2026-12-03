# Configuration files

All files are in `config/whathitme/`. Both `.cfg` files use the Forge configuration format on every loader (also on Fabric) and are re-read by `/whm reload`.

| File | For | Contents |
|---|---|---|
| `whathitme-common.cfg` | Server owners, single player | World / server settings: display switches, tip switches, filters and tracking of the world. On a dedicated server they decide what the server builds and sends. |
| `whathitme-client.cfg` | Each player | Personal display switches, filters, `showHints`, the panel layout, and your own names, tips and hidden damage (`renameMap`, `hintMap`, `ignoredDamageIds`). |
| `whathitme-client-templates.json` | Each player | Personal [templates](/modpack/templates). Created with commented examples. |
| `pack/` | Pack makers | [Pack folder](/modpack/pack-folder): rules, templates, settings and locks. |
| `.cache/` | The mod | `catalog_cache.json` (scanned damage types, mobs, effects), `stats_<uuid>.json` (`/whm stats`, `oncePerPlayer`), `changed-settings.json` (settings you changed in game). Rebuilt automatically. |
| `.backup/` | Server owners | A copy of each file before the [pack editor](/modpack/pack-editor) changed it, one folder per change (`<date>-<time>/`, the 60 newest are kept), and `legacy-<time>/` before a [1.3 conversion or deletion](/modpack/pack-folder#legacy-files). Copy a file back to restore it by hand. |

::: tip Pack values and locks
Every key below can also get a **pack value** (the default for players) and a **lock** in the [pack folder or the Settings tab of the pack editor](/modpack/settings). A pack value applies while the player has not chosen a value themselves (in game or by editing the file); a locked value always applies.
:::

::: tip The two-file rule
A display element is shown only when it is on in **both** files.
:::

## Display switches

Category `display`, in **both** files, all default `true`.

| Key | Shows |
|---|---|
| `enableDeathScreenPanel` | The recap panel on the death screen |
| `enableRespawnChatSummary` | The death summary in chat after respawning (`/whm togglechat`) |
| `enableTotemChatAlert` | A chat alert with a details link when a Totem of Undying (or another mod) saves you |
| `enableHeavyHitSnapshot` | Snapshot and alert when one hit takes `heavyHitThreshold` of your max health |
| `showTimestamp` | How long ago the damage happened |
| `showDamageAmount` | Final damage amount |
| `showMitigationDetails` | Damage before armor, mitigation %, absorption used, health after the hit |
| `showSmartMergeHitCount` | Hit counter of merged repeated damage (`x12 hits`) |
| `showSourceModName` | Name of the mod that added the damage or the attacker |
| `showDamageProperties` | Properties such as Fire, Magic, Bypasses Armor |
| `showInternalDamageId` | Internal damage id in the hover text |
| `showAttackerName` | Attacker name |
| `showAttackerWeapon` | Attacker weapon and its enchantments |
| `showAttackerDistance` | Distance to the attacker |
| `showAttackerInvisibility` | Badge when the attacker was invisible |
| `showEntityOwner` | Owner of turrets, pets, summons and projectiles |
| `showActionButtons` | Clickable `[Copy ID]`, `[Mute]` and `[Copy Recap]` buttons |
| `showToggleChatNotice` | The `/whm togglechat` notice at the end of the summary |
| `showMaxHpPercentage` | Damage as a percentage of max health, e.g. `(30% Max HP)` |
| `showEnvironmentContext` | For damage without an attacker: block / fluid at your feet and body and the items in your hands |
| `showReflectedBadge` | `[Reflected / Thorns]` badge |
| `showArmorBreakEvents` | Timeline line when an armor piece breaks |
| `includeEquipmentInCopy` | `[Copy Recap]` adds dimension, max health, armor and effects |
| `includeCoordsInCopy` | `[Copy Recap]` adds the death coordinates (needs `includeEquipmentInCopy`) |

### Tip switches

| Key | File | Default | Meaning |
|---|---|---|---|
| `enableAutoHints` | common | `true` | Automatic tips from the damage type and properties |
| `enableCustomHints` | common | `true` | Tips from [rules](/modpack/rules) and personal tips |
| `showHints` | client | `true` | Show tips at all (automatic and the pack's) |

## Filters

Category `filters`, in **both** files.

| Key | Default | Meaning |
|---|---|---|
| `minDamageThreshold` | `0.05` | Damage (health + absorption) below this is not recorded. Range 0 - 1000. |
| `heavyHitThreshold` | `0.8` | One hit taking at least this part of max health is a heavy hit (0.8 = 80 %). Range 0.05 - 100. |
| `ignoredDamageIds` | empty | Client file: your hidden damage (also left out of totals and counts), [match keys](/modpack/match-keys) (`*` wildcard, composite keys); personal mode, `[Mute]`. A server with the mod uses the first 8000 characters / 500 keys for `/whm stats` (longer lists warn once) |
| `renameMap` | empty | Client file: your own names, `key = Name` or `key = lang:translation.key`; personal mode |
| `hintMap` | empty | Client file: your own tips, `key = Tip`; personal mode |

The three lists exist only in `whathitme-client.cfg` (names, tips and hidden damage for everyone are [rules](/modpack/rules)). The thresholds in `whathitme-client.cfg` only matter in client-only mode; otherwise the server records the damage.

List values in the file look like this:

```
S:renameMap <
    minecraft:outOfWorld = &5The Abyss
    mob:minecraft:zombie @item:minecraft:iron_sword = Armed Zombie
 >
```

## Tracking

Category `tracking`, **common file only**.

| Key | Default | Range | Meaning |
|---|---|---|---|
| `historySize` | `50` | 5 - 500 | Records kept per player (ring buffer) |
| `mergeWindowSeconds` | `3.0` | 0 - 60 | Merge window for repeated damage (0 = off) |
| `summarySeconds` | `10` | 1 - 300 | Window of "Last Xs Total" |
| `recapSeconds` | `30` | 1 - 600 | How far back a death recap goes |
| `maxSnapshots` | `5` | 1 - 50 | Totem / heavy-hit snapshots per player |
| `requireClientMod` | `false` | | Server: refuse players whose client does not have What Hit Me? 2.x. See [requireClientMod](/modpack/require-client-mod). |

## Layout

Category `layout`, **client file only**.

| Key | Default | Meaning |
|---|---|---|
| `anchorPoint` | `CENTER_LEFT` | `TOP_LEFT`, `TOP_RIGHT`, `BOTTOM_LEFT`, `BOTTOM_RIGHT`, `CENTER_LEFT`, `CENTER_RIGHT` |
| `offsetX` / `offsetY` | `4` / `0` | Offset from the anchor in GUI pixels, saved when you drag the panel (not when the modpack locks it) |
| `scale` | `0.85` | Panel scale (0.25 - 3) |
| `backgroundOpacity` | `0.75` | 0.0 - 1.0 |
| `maxVisibleLines` | `8` | Lines before scrolling (1 - 40) |
| `minimized` | `false` | Saved by the `[-]` button |
| `chatHistoryLines` | `15` | Lines shown by `/whm history` (1 - 100) |

## Cache folder

`config/whathitme/.cache/` holds files the mod writes itself.

| File | Contents |
|---|---|
| `catalog_cache.json` | Damage types, mobs, effects and scanned damage ids, with a SHA-256 of the sorted `modid:version` list |
| `stats_<uuid>.json` | `/whm stats` data (deaths per cause and per attacker) and which `oncePerPlayer` triggers already ran |
| `changed-settings.json` | Keys you set in game (settings screen, `/whm config`, dragging the panel); they keep your value over a pack value |

::: warning
Deleting `stats_<uuid>.json` resets that player's statistics and lets `oncePerPlayer` triggers run again. The catalog cache is rebuilt automatically.
:::

## Changing settings

- In game: the [settings screen](/player/settings) or `/whm config <key> <value>`.
- In the file: edit it, then `/whm reload` (op).
