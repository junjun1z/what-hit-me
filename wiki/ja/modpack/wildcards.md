# ワイルドカード

ワイルドカードを使うと、1 つの[マッチキー](/ja/modpack/match-keys)で多くのダメージ ID・mob・アイテム・ディメンションをまとめて指定できます。マッチキーを使う場所ならどこでも使えます：[ルール](/ja/modpack/rules)の `match`、プレイヤー自身の名前・ヒント・非表示（個人モード、`ignoredDamageIds`、`renameMap`、`hintMap`）。

## 2 つのワイルドカード文字 {#characters}

| 文字 | 当てはまるもの | 例 |
|---|---|---|
| `*` | 任意の文字列（0 文字も含む） | `minecraft:*`、`*acid*`、`*` |
| `?` | ちょうど 1 文字 | `mob:minecraft:z?mbie` |

- 大文字と小文字は**区別しません**。`MINECRAFT:FALL`、`minecraft:outofworld`、`*OutOf*` はどれも `minecraft:outOfWorld` に当てはまります。
- それ以外の文字はそのままの文字です。`.` はただのドットで、正規表現や `[a-z]` のような範囲はありません。
- 各部分は値の**全体**に一致する必要があります。`minecraft:arrow` は `minecraft:arrow_tipped` に当てはまりませんが、`minecraft:arrow*` は当てはまります。

## ワイルドカードを書ける場所 {#parts}

キーの各部分にそれぞれワイルドカードを書けます。すべての部分が一致する必要があります。

| 部分 | 書き方 | 調べる値 |
|---|---|---|
| ダメージ ID | `*`、`modid:*`、`mob:*`、`mob:modid:*`、`*文字列*` | [ダメージ ID](/ja/reference/damage-ids) |
| 攻撃者 | `@*`、`@modid:*`、`*@modid:*` | 攻撃者のエンティティ ID（飛び道具なら撃った者） |
| アイテム | `@item:*`、`@item:modid:*`、`@item:*_sword` | 攻撃者がメインハンドに持つアイテム |
| ディメンション | `@dim:*`、`@dim:modid:*`、`@dim:the_*` | 起きた場所のディメンション |

### すべての書き方と当てはまるもの {#forms}

| キー | 当てはまる | 当てはまら**ない** |
|---|---|---|
| `*` | すべてのダメージ（受け皿） | - |
| `minecraft:*` | バニラのすべてのダメージ ID：落下、溶岩、矢、爆発など | 近接攻撃（`mob:minecraft:zombie` は `mob:` で始まる） |
| `twilightforest:*` | その mod 自身が登録したダメージ ID（`twilightforest:lich_bolt`） | その mod の mob の近接攻撃、その mob が撃つバニラの矢（`minecraft:arrow`） |
| `mob:*` | あらゆるエンティティの近接攻撃（プレイヤー `mob:minecraft:player` も含む） | mob の矢・爆発・魔法 |
| `mob:minecraft:*` | バニラ mob の近接攻撃 | mod の mob の近接攻撃 |
| `mob:alexsmobs:*` | 1 つの mod の mob の近接攻撃 | - |
| `@twilightforest:*` または `*@twilightforest:*` | 攻撃者がその mod の mob である**すべての**攻撃：近接・矢・魔法・爆発 | 攻撃者のいないダメージ（落下・溶岩） |
| `@*` | 攻撃者のいるすべての攻撃 | 落下・溶岩・溺れ・奈落など |
| `@item:*` | 何かを持っている攻撃者からの攻撃 | 素手の mob、攻撃者のいないダメージ |
| `@item:*_sword` | 剣（`iron_sword`、`diamond_sword`、mod の剣）を持つ攻撃者 | 弓・斧 |
| `@dim:*` | ディメンションがわかっているすべての攻撃 | - |
| `@dim:the_*` | `minecraft:the_nether`、`minecraft:the_end`（名前空間は省略できる） | `minecraft:overworld` |
| `*acid*` | 「acid」を含むすべてのダメージ ID（実行時に ID を作る mod 向け） | - |
| `*:fall` | どの mod の `fall` でも | - |
| `unknown:*` | mod を特定できなかった mod のダメージ（1.19.4 より前） | - |

::: tip @ だけなら「攻撃者」
`@twilightforest:*` と `*@twilightforest:*` は同じキーです。ダメージ ID のないキーはどのダメージ ID にも当てはまります。キービルダーが書くのは `*@` の形です。
:::

### 複数のワイルドカードを組み合わせたキー {#combined}

部分はスペースか `&` で区切るか、`@` の部分を前の部分のすぐ後ろに書きます。部分ごとに別々のワイルドカードを使えます：

```json
{ "match": "mob:*:z* @minecraft:* @item:*_sword @dim:*overworld", "then": { "name": "武装したアンデッド" } }
```

ID が `z` で始まるバニラ mob（ゾンビ、村人ゾンビ、ゾグリンなど）が、剣を持って、オーバーワールドで近接攻撃した場合に当てはまります。

## 存在しない書き方 {#not-a-wildcard}

| 書いたもの | どうなるか | 代わりに書くもの |
|---|---|---|
| `mod:twilightforest` や `mod:*` | 何にも当てはまりません。`mod:` という条件はありません。`/whm reload` とエディターが警告します。 | `twilightforest:*`（その mod のダメージ ID）、`mob:twilightforest:*`（その近接攻撃）、`@twilightforest:*`（その mob によるすべての攻撃） |
| `minecraft:fall minecraft:lava` | 何にも当てはまりません。キーのすべての部分が一致する必要があり、1 回の攻撃のダメージ ID は 1 つです。警告されます。 | ダメージ ID ごとに 1 つずつ、2 つのルール（またはそれが目的なら `minecraft:*`） |
| 後ろに何もない `@item:` や `@` | 何にも当てはまりません。警告されます。 | 「何か持っている」なら `@item:*` |

## 順番と優先順位 {#priority}

### パックのルール：上から順、ワイルドカードは関係ない {#rule-order}

[ルール](/ja/modpack/rules#priority)は**上から**調べ、項目ごとに、一致してその項目を設定する最初のルールが勝ちます。ワイルドカードのルールが完全一致のルールより上にあると、両方が設定する項目では完全一致のルールが使われません：

```json
"rules": [
  { "match": "mob:*",             "then": { "name": "何かの mob" } },
  { "match": "mob:minecraft:pig", "then": { "name": "ブタ", "hint": "ブタは攻撃しません。" } }
]
```

ブタの名前は**何かの mob**（ルール 1 が先に名前を設定）、ヒントはルール 2（ルール 1 はヒントを設定しない）になります。特別なキーを一般的なキーより**上**に、受け皿の `*` を**最後**に置いてください：

```json
"rules": [
  { "match": "minecraft:arrow @minecraft:skeleton", "then": { "name": "スケルトンの狙撃" } },
  { "match": "*@minecraft:skel*",                   "then": { "name": "スケルトン", "hint": "盾を使いましょう。" } },
  { "match": "mob:*",                               "then": { "name": "{attacker_name}" } },
  { "match": "*",                                   "then": { "hint": "/whm で何に当たったか確認できます。" } }
]
```

スケルトンの矢：名前はルール 1、ヒントはルール 2 から。パックエディターの矢印でルールを並べ替えられます。[プレビュー](/ja/modpack/rules#preview)で各項目をどのルールが設定したかを確認できます。

### プレイヤー自身の設定：最も具体的なキーが勝つ {#personal-priority}

プレイヤー自身の名前とヒント（個人モード、`renameMap`、`hintMap`）には順番がありません。プレイヤーのキーのうち一致するものから、次の順で選ばれます：

1. **絞り込む部分**が最も多いもの。すべての部分が数えられますが、`*` だけのダメージ ID は数えません。`@*`、`@item:*`、`@dim:*` は攻撃者・アイテム・ディメンションが必要なので数えます。
2. 同じなら、ワイルドカードを含む部分が少ないもの。
3. それも同じなら、先に書いたもの。

| プレイヤーのキー | 剣を持つゾンビ | 落下 |
|---|---|---|
| `*` | | **勝つ** |
| `*@*` | | |
| `mob:minecraft:*` | | |
| `mob:minecraft:zombie @item:*` | **勝つ**（2 部分） | |

最後のキーがなければ、ゾンビには `*@*`（1 部分、ワイルドカード 2）より `mob:minecraft:*`（1 部分、ワイルドカード 1）が使われます。プレイヤー自身の**非表示**リストは、キーが**どれか 1 つでも**当てはまれば隠すので、そこに `*` を書くとすべて隠れます。

## パックエディターでのクリック場所 {#key-builder}

マッチキーの横の **選択...** でマッチキービルダーが開きます。リストの下のボタンの列がワイルドカードを入れます：

![マッチキービルダー：モブのリストでゾンビを選び、minecraft:* と mob:minecraft:* のボタンを押したところ](/images/ja/pack-editor-wildcards.webp)

| ボタン | 書くもの | 入る場所 |
|---|---|---|
| `*` | `*` | 表示中のリスト（ダメージ ID・モブ・アイテム・ディメンション）の部分 |
| `<mod>:*`（画像では `minecraft:*`） | 選んだ行の mod。その mod の行を選んでいなければ **全Mod** の絞り込みで選んだ mod。それまでは灰色の `mod:*`。 | 表示中のリストの部分 |
| `mob:*` / `mob:<mod>:*` | `mob:*`。モブのリストで行を選んでいるか mod で絞り込んでいれば `mob:<mod>:*` | 常にダメージ ID の欄 |
| **クリア** | 4 つの欄をすべて空にする | |

例：

| したいこと | クリック | 結果 |
|---|---|---|
| Twilight Forest の mob によるすべての攻撃 | **モブ**、mod の絞り込みで Twilight Forest（またはその mob を 1 つクリック）、**twilightforest:*** | `*@twilightforest:*` |
| バニラ mob の近接攻撃 | **モブ**、バニラ mob をクリック、**mob:minecraft:*** | `mob:minecraft:*@minecraft:zombie`。`mob:minecraft:*` だけにするには攻撃者の欄を空にする |
| どのディメンションでも、バニラのすべてのダメージ ID | **ダメージ ID**、mod の絞り込みで Minecraft、**minecraft:***、次に **ディメンション**、**\*** | `minecraft:* @dim:*` |
| 武器を持った攻撃者のすべての攻撃 | **アイテム**、**\*** | `@item:*` |

ボタンの下の欄には直接入力もできます（ワイルドカード可）。**OK** で結果がルールに入ります。

サーバーが知っているどれにも当てはまらない部分や、[上の間違い](#not-a-wildcard)があると、キー欄の下に警告が出ます。ワイルドカードのキーの**プレビュー**は、当てはまる実在の ID を 1 つ使って試します（`mob:*@minecraft:skel*` なら、スケルトンによる `mob:minecraft:skeleton`）。

## レシピ {#recipes}

### ある mod の mob すべてに名前を付ける {#rename-mod-mobs}

```json
{
  "rules": [
    { "match": "*@alexsmobs:*", "then": { "name": "{attacker_name} &7(Alex's Mobs)" } }
  ]
}
```

`*@` はその mob の近接・矢・魔法をまとめて含みます。近接だけなら `mob:alexsmobs:*`。

### クエストを終えるまで、ある mod のダメージをすべて隠す {#hide-mod-until-quest}

ルールは 2 つ：その mod 自身のダメージ ID と、その mob によるすべての攻撃（バニラのダメージ ID を使うことがある）。

```json
{
  "rules": [
    { "match": "mekanism:*",   "unless": ["ftbquests:1A2B3C4D5E6F7081"], "then": { "ignore": true } },
    { "match": "*@mekanism:*", "unless": ["ftbquests:1A2B3C4D5E6F7081"], "then": { "ignore": true } }
  ]
}
```

記録は残して原因だけ隠すなら、`ignore` の代わりに `"hide": ["damage_id", "attacker", "mod", "weapon", "death_message"]` と `"&k???"` のような名前を使います（[進行度](/ja/cookbook#progression-rules)を参照）。

### mod 全体に 1 つのヒント、ボスにはもっと良いヒント {#mod-and-boss}

```json
{
  "rules": [
    { "match": "twilightforest:lich_bolt @twilightforest:lich", "then": { "hint": "剣を振って弾を跳ね返そう！" } },
    { "match": "@twilightforest:lich", "then": { "hint": "まず盾を壊そう。" } },
    { "match": "@twilightforest:*", "then": { "hint": "Twilight Forest の mob は強い。" } }
  ]
}
```

### 実行時に作られる ID {#runtime-ids}

```json
{ "match": "*radiation*", "then": { "name": "放射線", "ignore": true } }
```

注意：ダメージ ID には mob の ID も含まれる（`mob:somemod:radiation_zombie`）ので、`*radiation*` はそのゾンビの近接攻撃にも当てはまります。ダメージ ID だけにするなら `somemod:*radiation*`。

### 武器を持ったすべての mob、すべての PvP {#armed-and-pvp}

```json
{
  "rules": [
    { "match": "mob:minecraft:player", "then": { "hint": "ほかのプレイヤーにやられました。" } },
    { "match": "@item:*", "then": { "hint": "{attacker_name} は武器を持っていた：{weapon}。" } }
  ]
}
```

### ディメンションごとのヒント {#per-dimension}

```json
{
  "rules": [
    { "match": "* @dim:the_nether", "then": { "hint": "ネザーには耐火のポーションを。" } },
    { "match": "* @dim:twilightforest:*", "then": { "hint": "Twilight Forest には独自のボスがいます。" } }
  ]
}
```

## 注意点 {#pitfalls}

- **`*` をいちばん上に置く**と、その項目はすべてに設定され、下のルールはもう設定できません。受け皿は最後に。
- **`mob:*` は近接攻撃だけ**です。スケルトンの矢は `minecraft:arrow`、爆発は `minecraft:explosion.player`（1.19.4 からは `minecraft:player_explosion`）。「mob がしたことすべて」なら `*@<mod>:*` か `@*`。
- **`<mod>:*` はその mod が登録したものだけ**です。多くの mod の mob はバニラのダメージ ID を使い、それは `minecraft:` で始まります。
- **`@`・`@item:`・`@dim:` のワイルドカードには値が必要**です。`@*` は落下ダメージに当てはまらず、`@item:*` は素手の mob に当てはまりません。
- **ID には必ず名前空間があります**。`modid:` もワイルドカードもないダメージ・攻撃者・アイテムの部分（`zombie`、`@zombie`）は何にも当てはまりません。`@minecraft:zombie` か `*zombie*` と書いてください。エディターは入力中にそう表示し、そのキーを保存しません。
- **ID の途中の文字列**：`*slime*` は `mob:minecraft:slime` にも当てはまります。必要なら名前空間を付けてください。
- **ディメンション**：名前空間は、ワイルドカードの有無にかかわらず省略できます（`@dim:the_nether`、`@dim:the_*`）。1.12.2 以前では mod のディメンションは `dim:<名前>`（`dim:twilight_forest`）なので、`@dim:twilight*` と `@dim:dim:*` のどちらも使えます。
- **ダメージ ID はバージョンで違います**：`minecraft:outOfWorld`（1.19.4 より前）と `minecraft:out_of_world`。`*out*of*world*` なら両方に当てはまります。1.19.4 より前では、mod を特定できなかったダメージは `unknown:<種類>` です。
- **個人の非表示は「どれか 1 つ」**：個人設定の `*` はそのプレイヤーのすべての攻撃を隠します。

## キーを確かめる {#checking}

| 方法 | わかること |
|---|---|
| パックエディター / 個人モード / キービルダー | 入力中に、キーが当てはまりようのない理由（名前空間がない、空の部分）と、下の警告 |
| `/whm reload` | 当てはまりようのないキーの警告（`mod:`、空の部分、2 つのダメージ ID、名前空間のない部分） |
| `/whm test <damage_id> [entity] [item] [dim]` | その攻撃で各項目をどのルールが設定するか。例：`/whm test mob:somemod:beast`、`/whm test minecraft:arrow minecraft:skeleton` |
| パックエディターのプレビュー | 開いているルールについて同じこと（ワイルドカードに当てはまる実在の ID を 1 つ使う） |
| `/whm search @modid` | mod の実在の ID。`modid:*` や `@modid:*` が何を含むかがわかる |
