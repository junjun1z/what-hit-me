---
layout: home

hero:
  name: What Hit Me?
  text: See exactly what killed you.
  tagline: A Minecraft mod for Forge, Fabric and NeoForge (1.7.10 - 26.3) that explains every death in plain words. Works in any modpack, no required dependencies.
  image:
    src: /images/icon_128.png
    alt: What Hit Me? icon
  actions:
    - theme: brand
      text: Get started
      link: /guide/getting-started
    - theme: alt
      text: Player guide
      link: /player/death-screen
    - theme: alt
      text: For modpack makers
      link: /modpack/

features:
  - title: Death screen recap
    details: Killing blow, attacker and its mod, every hit of the last 30 seconds, damage before and after armor, and a counter-measure tip. Hover any line for details.
    link: /player/death-screen
  - title: Client, server or both
    details: Install it on the server only, the client only, or both. Each player gets the best mode their client supports.
    link: /guide/multiplayer
  - title: Rules for modpacks
    details: "One kind of entry: a match key, optional conditions, and what to do when they are met or not met: name, tip, death message, commands, ignore, hide. The first rule from the top wins per field."
    link: /modpack/rules
  - title: Progress unlocks
    details: Show ??? until the boss quest is done, or unlock armor details and commands with quests, stages, advancements, scores or scripts.
    link: /modpack/settings
  - title: Settings and locks in one place
    details: Every setting with its pack value and a lock on the same row, grouped, with command and personal-feature locks and template variables you can switch off.
    link: /modpack/settings
  - title: In-game pack editor
    details: Rules in one or two columns with a live preview, pickers for damage ids, mobs, items and dimensions with filters, Templates and Settings tabs. Saved by the server with backups and undo.
    link: /modpack/pack-editor
  - title: Templates and death messages
    details: Rewrite every output with templates, edit them with a live preview, and replace vanilla death messages per rule.
    link: /modpack/templates
  - title: Scripts and quest mods
    details: KubeJS, CraftTweaker and MineTweaker add rules, settings, conditions and variables. FTB Quests, Better Questing, Heracles and Game Stages are read directly. All optional.
    link: /guide/integrations
  - title: Light and safe
    details: Only players are tracked, no server tick handlers, packets only on death or on request, every hook guarded against broken data from other mods.
    link: /guide/
---

<div class="vp-doc" style="max-width: 960px; margin: 48px auto 0; padding: 0 24px;">

## See it in action

![What Hit Me? in action: death screen recap, hover details, respawn chat summary](/images/hero.gif)

## Where to start

| I am a... | Read this |
|---|---|
| Player | [Death screen panel](/player/death-screen), [Chat summary & alerts](/player/chat), [Commands](/reference/commands) |
| Server owner | [Installation](/guide/getting-started), [Client, server or both](/guide/multiplayer), [Configuration files](/reference/configuration) |
| Modpack maker | [Overview](/modpack/), [Pack folder](/modpack/pack-folder), [Cookbook](/cookbook) |

**Download:** [Modrinth](https://modrinth.com/mod/what-hit-me) · [CurseForge](https://www.curseforge.com/minecraft/mc-mods/what-hit-me) · [GitHub Releases](https://github.com/junjun1z/what-hit-me/releases)

::: tip Version note
This wiki describes **What Hit Me? 2.0**. Clients and servers play together only with the same major version (2.x with 2.x); players without the mod can still join. See [Client, server or both](/guide/multiplayer#version-rule).
:::

</div>
