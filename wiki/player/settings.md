# Settings screen

## Opening it

| Version / loader | How |
|---|---|
| Every version and loader | `/whm config` (no arguments) |
| Forge, NeoForge | Mods list > What Hit Me? > Config |
| Fabric | Mod Menu > What Hit Me? > settings icon (only when [Mod Menu](https://modrinth.com/mod/modmenu) is installed; it is optional) |

All of them open the same screen, on every Minecraft version from 1.7.10 to 26.3.

![The settings screen: the Display group with values, a row locked by the modpack and a row unlocked by progress](/images/config.webp)

## What is in it

| Group | What | File |
|---|---|---|
| **Display** | What the panel, hover text and chat show (damage, armor details, attacker, tips, buttons ...) | `whathitme-client.cfg` |
| **Tracking** | Your own filters (minimum damage, heavy-hit threshold) | `whathitme-client.cfg` |
| **Layout** | Death screen panel position, scale, opacity, lines | `whathitme-client.cfg` |
| **Commands** | Which `/whm` commands you can use (read only) | set by the modpack |
| **Personal** | Whether your own names, tips, hidden damage and templates are allowed (read only) | set by the modpack |
| **World / server** | Recording and display switches of the world (single player) or of your own recording on servers without the mod | `whathitme-common.cfg` |

Click a group header to open it. Every key is explained in the [configuration reference](/reference/configuration); hover a row for its description, the built-in default and the modpack default.

- **Values are saved at once.** Switches toggle on click, numbers are typed and confirmed with Enter, choices (panel anchor) open a small list.
- **↺** goes back to the modpack default (or the built-in default when the modpack sets none). It appears when you changed a value.
- The search field filters the rows of every group.
- **Esc** or **Done** closes the screen.

### Rows the modpack decides

| Tag on the right | Meaning |
|---|---|
| `locked by the modpack` (grey) | The modpack fixed the value. You cannot change it here or with `/whm config`. |
| `unlocks with progress` (aqua) | The value depends on your progress (quests, stages, advancements ...) and is not unlocked yet. |
| `unlocked by progress` (aqua) | Your progress unlocked it. The value is still set by the modpack. |
| `operators only` | World settings in single player without cheats. |
| `available` / `locked by the modpack` (Commands, Personal) | Whether you can use that command or personal feature. |

![The Commands and Personal groups: available, locked by the modpack, unlocks with progress](/images/config-commands.webp)

When the modpack locks `offsetX` / `offsetY`, the death screen panel cannot be dragged either; when it locks `minimized`, the panel has no `[-]` / `[+]` button.

Modpack makers set all of this in the [Settings tab of the pack editor](/modpack/settings).

### World / server

- **Single player** (operator, that is cheats on): the rows are editable; the change goes to the integrated server, which saves it and applies it at once.
- **Dedicated server with the mod:** one note row "Set by the server". Operators change server settings in the [pack editor](/modpack/pack-editor) (Settings tab).
- **Server without the mod:** the rows control your own client recording.

::: tip A display element needs both files
An element is shown only when it is on in **both** files (`whathitme-client.cfg` and the world / server file). If something does not appear although your switch is on, the pack or server turned it off.
:::

## Buttons

- **Templates...** opens the [template editor](/modpack/template-editor) for your personal templates.
- **Pack editor...** opens the [pack editor](/modpack/pack-editor). Operators get the modpack's rules, templates and settings; everyone else gets **personal mode** (below).

Outside a world (mods list at the main menu) both open inside the settings screen; in a world they open over it and Esc comes back.

## Your own names, tips and hidden damage

Personal mode of the pack editor (**Pack editor...** in `/whm config` without operator permission) lists your own entries, one per [match key](/modpack/match-keys):

- **Name** - shown instead of the damage name,
- **Tip** - shown instead of the tip,
- **Ignore** - the damage is hidden for you and left out of your totals and counts (like the `[Mute]` button).

![Personal mode: own names, tips and hidden damage with the preview](/images/pack-editor-personal.webp)

The entries apply only to you and are saved in `whathitme-client.cfg`. On a server with the mod your hidden damage is also sent to the server, so that `/whm stats` leaves it out; the server takes up to 8000 characters / 500 keys. A longer list still works on your screen, but you get a chat message (once) and a log line saying how many keys the server uses: shorten it or combine keys with [wildcards](/modpack/wildcards). They win over the modpack's rules, except when the modpack locks that kind of entry (the field is greyed out with "(locked by the modpack)") or when a rule hides fields of that hit.

## Changing settings with commands

```
/whm config                       open the screen (players without the mod: list of settings)
/whm config showTimestamp         show the current value
/whm config showTimestamp false   change it
/whm config showTimestamp toggle  flip it (true / false / on / off / toggle)
```

Personal keys can be changed by everyone; locked keys and keys decided by progress are refused with a message. World / server keys can be viewed by everyone and changed by operators (from a modded client: `/whm server config <key> <value>`). See [Commands](/reference/commands).

## Key bindings

What Hit Me? adds **no key bindings**. Everything is on the death screen (mouse), in chat (click / hover) and in `/whm` commands, so it never conflicts with the controls of other mods.

## Language

The mod follows your Minecraft language. Included: English, 日本語, 简体中文, 繁體中文, 한국어, Русский, Deutsch, Français, Español, Português (Brasil). Players without the mod see English text sent by the server.
