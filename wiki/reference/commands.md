# Commands

All commands start with `/whm` (alias `/whathitme`) and Tab-complete.

**Op** means permission level 2 on a server, or single player with cheats enabled. Single player without cheats is **not** op.

`/whm help` and Tab completion list only the commands you can use: operator commands are hidden from other players, commands the modpack set to [nobody](/modpack/settings#commands) are hidden from everyone, and `/whm server` is hidden in single player.

## Overview

| Command | What it does | Who |
|---|---|---|
| `/whm` or `/whm history` | Recent damage taken | Everyone |
| `/whm last` | Full recap of your last death | Everyone |
| `/whm snapshot [n]` | Saved totem / heavy-hit snapshots (1 = newest) | Everyone |
| `/whm effects` | Active effects, mod, milk curability | Everyone |
| `/whm stats` | Deaths per cause, total deaths, damage taken | Everyone |
| `/whm search <text\|#tag\|@modid>` | Search damage types, mobs and effects | Everyone |
| `/whm togglechat` | Respawn chat summary on / off | Everyone |
| `/whm template` | Open the template editor | Everyone (modded client) |
| `/whm template preview <output>` | Render a template with your latest death | Everyone |
| `/whm template reset [output]` | Delete your personal templates | Everyone (modded client) |
| `/whm config` | Open the settings screen (players without the mod get a list) | Everyone |
| `/whm config <key> [value]` | Show or change a setting | Personal keys: everyone; world / server keys: viewing everyone, changing op |
| `/whm pack` | Open the [pack editor](/modpack/pack-editor) | Op (modded client, server with the mod) |
| `/whm inspect <player>` | Last death and history of an online player | Op |
| `/whm test <damage_id> [entity] [item] [dim] [--as <player>] [--assume <condition>]...` | Which rules decide name, tip, death message and triggers; chat preview | Op |
| `/whm reload` | Reload config files and pack folder, rescan the catalog | Op |
| `/whm server <subcommand>` | From a modded client: run it on the server | Needs the mod on the server; not in single player |
| `/whm help` | Command list | Everyone |

`/whm copy <text>`, `/whm copyrecap` and `/whm mute <id>` are used by the `[Copy ID]`, `[Copy Recap]` and `[Mute]` buttons; they are not listed in help.

Your own names, tips and hidden damage are edited in [personal mode](/player/settings#your-own-names-tips-and-hidden-damage) (`/whm config`, **Pack editor...**), not with commands.

### Who may use a command

The modpack decides per command: **everyone**, **operators only** or **nobody** (operators neither) - see [Settings & locks](/modpack/settings#commands).

| Commands | Default | Choices |
|---|---|---|
| `history`, `last`, `snapshot`, `effects`, `stats`, `search`, `togglechat`, `template`, `config` | everyone | everyone / operators / nobody |
| `inspect`, `test` | operators | operators / nobody |
| `pack`, `reload` | operators | always operators |

A command set to nobody answers "/whm stats is turned off by the modpack."; an operators-only command answers "You need operator permission (level 2) for this." Both are hidden from help and completion for whoever cannot use them. The setting can also depend on the player's progress ([unlock conditions](/modpack/settings#unlock-conditions)).

## Details and examples

### `/whm config <key> [value]`

```
/whm config showInternalDamageId false
/whm config anchorPoint TOP_RIGHT
/whm config ignoredDamageIds minecraft:cactus, minecraft:sweet_berry_bush
```

Booleans accept `true`, `false`, `on`, `off`, `yes`, `no` and `toggle`. Lists are comma-separated and replace the whole list. Keys the modpack locked are refused ("... is locked by the modpack."), and so are keys decided by the player's progress ("... is set by your progress (modpack)."). See [Settings screen](/player/settings).

### `/whm inspect <player>`

Shows the last death recap and the history of an online player, without `[Copy ID]` / `[Mute]` buttons. Rules use **the inspected player's** progress. Needs the mod on the server.

### `/whm test`

```
/whm test minecraft:lava
/whm test mob:minecraft:zombie - minecraft:iron_sword
/whm test minecraft:arrow twilightforest:skeleton_druid - twilightforest:twilight_forest
/whm test minecraft:generic twilightforest:lich --as Steve --assume ftbquests:1A2B3C4D5E6F7081
```

Builds a dummy killing blow and shows, for that player's progress:

- which rule each field comes from (`name from rule *@minecraft:wither_skeleton (rules/bosses.json #1)`),
- the resulting name and tip, hidden fields, whether the hit is ignored,
- the triggers that would run (filled in, **not** run),
- the death message,
- a preview of the chat summary.

`-` skips an argument; the dimension defaults to yours. `--as <player>` uses an online player's progress, `--assume <condition>` treats a condition as met (repeat it for more; `!condition` as not met). The [pack editor](/modpack/pack-editor#preview) shows the same output under every rule. Details: [Scanner & /whm test](/modpack/scanner#whm-test).

![/whm test: the rule of each field, name, tip and the chat preview](/images/whm-test.webp)

### `/whm reload`

Re-reads both `.cfg` files and the pack folder, rescans the catalog, and reports:

- how many pack files were read and which could not be parsed (that file is skipped),
- [pack file warnings](/modpack/pack-folder#warnings): unknown keys ("did you mean ...?"), wrong types, invalid setting values, rules without `match`, unknown template variables, switched-off variables in use,
- condition problems: unknown prefixes, missing quest mods, conditions not supported on this version,
- files in the [1.3 format](/modpack/pack-folder#legacy-files) (not read),
- the Forge / NeoForge [death message warning](/modpack/require-client-mod#the-death-message-warning),
- what scripts registered and which script functions failed ([script integration](/modpack/scripts#reload-and-errors)).

On a modded client it reloads the client files too and asks the server to reload when you are op.

![/whm reload output](/images/whm-reload.webp)

### `/whm template`

```
/whm template                    open the editor
/whm template preview summary    hover | line | summary | alert | copy
/whm template reset              remove all personal templates
/whm template reset hover        remove one personal template
```

See [Templates](/modpack/templates) and [Template editor](/modpack/template-editor). Outputs the modpack locked cannot be changed or reset.

### `/whm server <subcommand>`

From a modded client on a server, runs the server version of a command (`history`, `last`, `stats`, `config`, `search`, `inspect`, `test`, `reload`, `help`). Not available in single player:

```
/whm server config requireClientMod true
/whm server history
```
