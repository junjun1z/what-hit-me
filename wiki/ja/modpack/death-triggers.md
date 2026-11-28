# トリガー

[ルール](/ja/modpack/rules)の動作 `triggers` は、死亡が一致したときにサーバーのコマンドを実行します。なぐさめのアイテム、告知、スコアボードのカウンター、スクリプトの呼び出しなどに使えます。

```json
{
  "rules": [
    { "match": "minecraft:lava", "then": { "triggers": {
        "commands": ["say {player} は {x} {y} {z} で溶岩に落ちた"], "cooldownSeconds": 60 } } },
    { "match": "mob:minecraft:creeper", "then": { "triggers": {
        "commands": ["give {player} minecraft:bread 4"], "oncePerPlayer": true } } }
  ]
}
```

## 項目 {#fields}

| 項目 | 既定 | 意味 |
|---|---|---|
| `commands` | | サーバーコマンドのリスト。先頭の `/` は省略可 |
| `oncePerPlayer` | `false` | プレイヤーごとに最初の一致した死亡でだけ実行（`.cache/stats_<uuid>.json` に記録） |
| `cooldownSeconds` | `0` | 同じプレイヤーで次に実行するまでの最短時間 |

いつ実行するかは、ルールの `match` と[条件](/ja/modpack/conditions)（死んだプレイヤーの進行度）が決めます。条件があれば `then` と `else` で別のトリガーにできます。

## プレースホルダー {#placeholders}

| プレースホルダー | 値 |
|---|---|
| `{player}` | 死んだプレイヤーの名前 |
| `{x}` `{y}` `{z}` | 死んだ場所のブロック座標（切り捨て） |
| `{damage}` | とどめの一撃の体力ポイント（小数 1 桁） |
| すべての[テンプレート変数](/ja/modpack/templates#variables) | 例：`{attacker_name}`、`{damage_id}`、`{dimension}`、`{weapon}`。表示スイッチに関係なく英語で埋められる。知らない `{}` はそのまま残る |

::: info コマンドの `{damage}`
コマンドの `{damage}` は**体力ポイント**です。テンプレートの変数 `{damage}` はハート数です。
:::

## 実行のされ方 {#how-they-run}

- サーバーだけで（シングルプレイでは内蔵サーバーで）、**コンソールの権限**で実行します。
- **1 回の死亡で実行されるトリガーは 1 組だけ**です。使われる側にトリガーを持つ、上から最初のルールです（[優先順位](/ja/modpack/rules#priority)）。複数のコマンドは 1 つのルールにまとめるか、特別なルールを先に置いてください。
- `oncePerPlayer` とクールダウンはルールと側（then / else）ごとに数えます。

## 死なずに確認する {#test-without-dying}

```
/whm test minecraft:lava
```

実行されるトリガーを、プレースホルダーを埋め、どのルールから来たかを付けて表示します。**実行はしません**。パックエディターの[プレビュー](/ja/modpack/rules#preview)も同じものを表示します。

## 例 {#examples}

溶岩での死亡をスコアボードで数える：

```json
{ "match": "minecraft:lava", "then": { "triggers": { "commands": ["scoreboard players add {player} lava_deaths 1"] } } }
```

新しいプレイヤーにだけ、ガイドブックのことを 1 回だけ知らせる：

```json
{ "match": "*", "unless": ["tag:veteran"],
  "then": { "triggers": { "commands": ["tellraw {player} {\"text\":\"クエストブックに生き残るヒントがあるよ！\"}"], "oncePerPlayer": true } } }
```

ボスに倒されたことを攻撃者の名前付きで告知する：

```json
{ "match": "@twilightforest:*", "then": { "triggers": { "commands": ["say {player} は {dimension} で {attacker_name} に倒された"], "cooldownSeconds": 30 } } }
```
