# マッチキー

ダメージを選ぶ場所 - [ルール](/ja/modpack/rules)の `match` と、プレイヤー自身の名前・ヒント・非表示のキー - では、すべて同じ**マッチキー**の書き方を使います。

## いちばん簡単なキー：ダメージ ID

```json
"minecraft:lava": "..."
"mob:minecraft:zombie": "..."
```

ID の作られ方は[ダメージ ID](/ja/reference/damage-ids)を参照してください。

## 複合キー {#composite-keys}

条件を足して絞り込みます。順番は自由で、スペースか `&` で区切ります。

| 条件 | 当てはまるもの | 例 |
|---|---|---|
| `<ダメージ ID>` | ダメージ ID | `minecraft:arrow`、`mob:minecraft:zombie` |
| `@<エンティティ ID>` または `@mob:<エンティティ ID>` | 攻撃者のエンティティ ID（`@entity:` も可） | `@minecraft:skeleton` |
| `@item:<アイテム ID>` | 攻撃者がメインハンドに持っているアイテム | `@item:minecraft:iron_sword` |
| `@dim:<ディメンション ID>` | ダメージを受けたディメンション | `@dim:minecraft:the_nether` |

**すべての条件**に当てはまる必要があります。

```json
{
  "rules": [
    { "match": "mob:minecraft:zombie @item:minecraft:iron_sword", "then": { "name": "武装ゾンビ" } },
    { "match": "minecraft:arrow @minecraft:skeleton", "then": { "name": "スケルトンの狙撃" } },
    { "match": "minecraft:lava @dim:minecraft:the_nether", "then": { "name": "ネザーの溶岩" } }
  ]
}
```

### スペースなしで書く

`@` で始まる条件は、前の条件にそのまま続けて書けます。

```
*@twilightforest:lich                         リッチからのあらゆるダメージ
minecraft:arrow@twilightforest:skeleton_druid その mob の矢
```

### ディメンション

`@dim:the_nether`（名前空間なし）は `minecraft:the_nether` にも当てはまります。

## ワイルドカード {#wildcards}

どの条件でも `*`（任意の文字列）と `?`（任意の 1 文字）が使えます。大文字と小文字は区別しません。すべての書き方、キービルダーのボタン、レシピ、注意点は **[ワイルドカード](/ja/modpack/wildcards)** にまとめています。

| キー | 当てはまるもの |
|---|---|
| `*@twilightforest:lich` または `@twilightforest:lich` | ダメージ ID が何であれ、リッチからのすべての攻撃 |
| `@twilightforest:*` | Twilight Forest のすべての攻撃者 |
| `mob:lycanitesmobs:*` | Lycanites Mobs の全生物の近接攻撃 |
| `*acid*` | 「acid」を含むすべてのダメージ ID（実行時に ID を作る mod に便利） |
| `minecraft:arrow @twilightforest:skeleton_druid` | その mob の矢だけ |
| `*` | すべて（最後に置く受け皿） |

::: tip 大きな pack
ワイルドカードを使うと長いリストを短くできます。ボスの攻撃ごと、mod のダメージ ID ごとに 1 つずつキーを書く代わりに、`*@twilightforest:lich`（リッチからのすべての攻撃）、`@twilightforest:*`（Twilight Forest のすべての攻撃者）、`*acid*`（「acid」を含むすべてのダメージ ID）と書けます。[大きなパック](/ja/modpack/names-and-tips#large-packs) を参照。
:::

## どのキーが使われる？ {#which-key-wins}

「最も具体的なキーが勝つ」仕組みはありません（[ワイルドカード：順番と優先順位](/ja/modpack/wildcards#priority)も参照）。[ルール](/ja/modpack/rules#priority)は**上から**調べ、項目ごとに、一致してその項目を設定する最初のルールが勝ちます。特別なキーを一般的なキーより上に置いてください：

| 順番 | キー | リッチの弾での結果 |
|---|---|---|
| 1 | `twilightforest:lich_bolt @twilightforest:lich` | **このヒントが勝つ** |
| 2 | `@twilightforest:lich` | リッチのほかの攻撃で使われる |
| 3 | `*` | 上のどれもヒントを設定しないときに使われる |

プレイヤー自身の設定（個人モード）は、自分のキーのうち最も具体的なもの（条件が多い、次にワイルドカードが少ない）を使います。自分の非表示リストは、プレイヤーのキーが**どれか 1 つでも**当てはまれば非表示にします。

## 正しい ID を探す {#finding-the-right-ids}

| 知りたいこと | 方法 |
|---|---|
| ある一撃のダメージ ID | 詳細表示の `ID: ...`、または `[Copy ID]` |
| ある mod のエンティティ ID・ダメージ ID | `/whm search @modid` |
| すべてを見る | [パックエディター](/ja/modpack/pack-editor#pickers)の選択：ダメージ ID・mob・アイテム・ディメンションを絞り込み付きで |
| キーを試す | `/whm test <damage_id> [entity] [item] [dim]` |
