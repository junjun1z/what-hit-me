# Changelog

The full changelog, also of older versions, is in [CHANGELOG.md on GitHub](https://github.com/junjun1z/what-hit-me/blob/main/CHANGELOG.md). Downloads: [Modrinth](https://modrinth.com/mod/what-hit-me), [CurseForge](https://www.curseforge.com/minecraft/mc-mods/what-hit-me) and [GitHub Releases](https://github.com/junjun1z/what-hit-me/releases).

## 2.0.0

### Breaking changes

- New pack format: everything is a [rule](/modpack/rules) with `match`, optional conditions and the actions `name`, `hint`, `deathMessage`, `triggers`, `ignore`, `hide` in `then` / `else`. Files in the 1.3 format are not read; the [pack editor](/modpack/pack-editor) converts or deletes them ([1.3 files](/modpack/pack-folder#legacy-files)).
- Priority is the list order only: per field the first rule from the top wins ([priority](/modpack/rules#priority)).
- Only the same major version of What Hit Me? plays together ([version rule](/guide/multiplayer#version-rule)); players without the mod can still join.
- Script API 2: `addRule` with `then` / `else`, `setSetting`, `setSettingRule`, `addLock`, `disableVariable`; the map functions are gone ([scripts](/modpack/scripts)).
- Commands: the modpack sets each command to everyone, operators or nobody; `/whm pack` and `/whm reload` stay operator only. `/whm rename`, `/whm sethint`, `/whm ignore` and `/whm dump` are removed (own names, tips and hidden damage: personal mode); `/whm server` is hidden in single player.

### New

- [Settings & locks](/modpack/settings): pack value and lock per setting in one screen, command locks, personal-feature locks, template output locks, template variables that can be switched off.
- [Unlock conditions](/modpack/settings#unlock-conditions) for display switches and command locks, decided per player, with an unlock message.
- [Pack editor](/modpack/pack-editor): rule editor with one or two columns and a preview naming the rule of each field, pickers for damage ids, mobs, items and dimensions with filters, Templates and Settings tabs, personal mode, wrapping text fields.
- New [settings screen](/player/settings) on every version, showing what the modpack locked or unlocks with progress.
- `/whm help` and completion show only the commands you can use; [pack file warnings](/modpack/pack-folder#warnings) for unknown keys, wrong types and invalid values.

### Fixed

- A rule without `match` matched every damage; it is now skipped with a warning.
- Misspelled rule keys are reported with the key that was probably meant.
- `/help` on Forge 1.7.10 - 1.12.2 showed an outdated `/whm` usage line.
- A death screen panel whose position the modpack locks could still be dragged (and the position was saved before it snapped back). A locked panel now stays put and nothing is saved; a locked `minimized` has no `[-]` / `[+]` button ([layout locks](/modpack/settings#groups)).
- Ignored damage (`[Mute]`, personal mode, rules with `"ignore": true`) was only left out of the lists: `Last 10s Total`, the `/whm` entry count, `{total}` / `{total_hits}`, `/whm stats` and the killing blow still counted it. It now counts nowhere; an ignored killing blow shows the death message instead, and an ignored hit sends no totem / heavy-hit alert ([ignore](/modpack/names-and-tips#hiding-damage)).
- Wildcards: `@dim:the_*` (dimension wildcard without namespace) matched nothing; players' own `*@*` / `@item:*` keys could lose to `*`. Keys that can never match (`mod:<modid>`, `@item:` without value, two damage ids) are now warned about. The key builder reads `@ITEM:` / `@entity:`, and its `<mod>:*` button works with only the mod filter. See [Wildcards](/modpack/wildcards).
