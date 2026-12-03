# 名前・ヒント・非表示・隠す

この 4 つは[ルール](/ja/modpack/rules)の動作です。`then`（条件があるルールでは `else` にも）に書きます。

## 名前：`name` {#names-name}

攻撃に表示する名前を置き換えます（パネル、詳細表示、チャット、コピー、死亡メッセージの変数 `{name}`）。

```json
{
  "rules": [
    { "match": "minecraft:outOfWorld", "then": { "name": "&5深淵" } },
    { "match": "mob:minecraft:zombie @item:minecraft:iron_sword", "then": { "name": "武装ゾンビ" } },
    { "match": "*@twilightforest:lich", "then": { "name": "&dリッチ" } },
    { "match": "draconicevolution:chaos", "then": { "name": "lang:mypack.damage.chaos" } }
  ]
}
```

## ヒント：`hint` {#tips-hint}

自動の対策ヒントを置き換えます。

```json
{
  "rules": [
    { "match": "mob:minecraft:creeper", "then": { "hint": "クリーパーは爆発の前にシューッと鳴る。走って逃げよう！" } },
    { "match": "minecraft:lava @dim:minecraft:the_nether", "then": { "hint": "ネザーでは耐火のポーションを持ち歩こう。" } },
    { "match": "mob:lycanitesmobs:*", "then": { "hint": "lang:mypack.hint.lycanites" } }
  ]
}
```

ルールのヒントがなければ自動のヒントが出ます（`enableAutoHints`）。ヒントを**出さない**には隠します：`"hide": ["tip"]`。

## 値 {#values}

| 書き方 | プレイヤーに見えるもの |
|---|---|
| `普通の文字` | その文字 |
| `&5深淵` | 色付きの文字。`&0`〜`&f` は色、`&l` 太字、`&n` 下線、`&r` リセット。セクション記号も使えます |
| `正体不明の {damage_name}` | [テンプレート変数](/ja/modpack/templates#variables)が埋められる |
| `lang:mypack.hint.lava` | そのキーのプレイヤーの言語での翻訳（リソースパックから） |
| `""`（空） | 未設定：次のルールが決める |

パックエディターの長い文章は折り返して表示されるので、書いている間もヒント全体が見えます。

### 名前とヒントの翻訳 {#translating-names-and-tips}

1. ルールに `lang:` の値を書きます：

   ```json
   { "match": "minecraft:lava", "then": { "hint": "lang:mypack.hint.lava" } }
   ```

2. リソースパックにキーを追加します。例：`assets/mypack/lang/en_us.json` と `ja_jp.json`：

   ```json
   { "mypack.hint.lava": "Carry a water bucket." }
   ```

   ```json
   { "mypack.hint.lava": "水バケツを持ち歩こう。" }
   ```

翻訳は各プレイヤーのクライアントで行われるので、プレイヤーはそれぞれ自分の言語で見られます。

::: warning mod を入れていないプレイヤー
サーバーはリソースパックを読めないので、mod を入れていないプレイヤー（サーバーからの英語チャット）にはキーがそのまま見えることがあります。そういうプレイヤーが多いなら、普通の文字を使うか [requireClientMod](/ja/modpack/require-client-mod) を使ってください。
:::

## 非表示 {#hiding-damage}

`"ignore": true` はそのダメージを全員に対して、どこでも非表示にします。パネル・履歴・要約・まとめ・`[Copy Recap]` に出ず、合計（`Last 10s Total`、`{total}`、`{total_hits}`）、`/whm` の件数、`/whm stats` の受けたダメージと死因にも含めません。非表示のダメージで起きたトーテム / 大ダメージの通知も出ません。

とどめの一撃そのものが非表示のときは、パネルと要約にとどめの一撃を出さず、代わりにバニラの死亡メッセージ（なければ「Unknown」）を表示します。合計はほかのダメージだけを数えます。すべてのダメージが非表示なら、合計なしの通常の「No damage recorded yet.」になります。

```json
{
  "rules": [
    { "match": "minecraft:cactus", "then": { "ignore": true } },
    { "match": "minecraft:sweet_berry_bush", "then": { "ignore": true } },
    { "match": "somemod:*_tick", "then": { "ignore": true } }
  ]
}
```

- `"ignore": false` は明示的な「非表示にしない」です。後のルール（たとえば一般的な `"*"` のルール）がそのダメージを非表示にするのを止めます。
- プレイヤーは `[Mute]` ボタンや[個人モード](/ja/player/settings#your-own-names-tips-and-hidden-damage)で自分用にさらに隠せます。
- `minDamageThreshold`（既定 0.05）より小さいダメージは、そもそも記録されません。

## 隠す {#hide}

`hide` に並べた部分は `???` と表示され、**パケットを作る前にサーバーで取り除かれます**。`/whm search`、`/whm inspect`、`/whm stats` の死因、コピーの文章でも同じです。

| 項目 | 取り除くもの |
|---|---|
| `damage_id` | ダメージ ID（`whathitme:hidden` として送る）と、そこから作るダメージ名（`???` と表示）。`[Copy ID]` / `[Mute]` と ID の行もなくなる |
| `attacker` | 攻撃者の名前・ID・飛び道具・持ち主・距離・透明化。近接の ID（`mob:...`）と、エンティティによる攻撃のダメージ名（`Lich Bolt`、`Arrow` など）も隠し、`???` と表示 |
| `mod` | mod の名前 |
| `weapon` | 武器、その ID とエンチャント |
| `death_message` | 死亡メッセージ（置き換え。[隠した死亡メッセージ](/ja/modpack/death-messages#hidden-death-messages)を参照） |
| `tip` | ヒント |
| `properties` | ダメージの属性 |
| `environment` | ブロック / 液体 / 手に持っていたアイテムの情報 |
| `owner` | ペット・タレット・飛び道具の持ち主 |
| `distance` | 攻撃者までの距離 |
| `position` | ディメンションと座標（コピーの文章でも） |

`???` 以外を表示したいときは、その側に `name` を付けてください（攻撃者や ID を隠していても名前は表示されます）。

何かを隠す側が使われている間、その記録は**強制**されます。プレイヤーの個人の名前・ヒント・テンプレートはその記録に使われないので、隠した情報を取り戻すことはできません。そのとき `/whm test` は「強制」と表示します。

## 個人設定 {#personal-entries}

プレイヤーはパックの上に自分の名前・ヒント・非表示を追加できます（パックエディターの個人モード、`[Mute]`）。プレイヤーの `whathitme-client.cfg` に保存され、強制された記録以外ではルールの名前やヒントより優先されます。全員に同じ見た目にしたいなら[設定とロック](/ja/modpack/settings#personal)でロックしてください。

## 大きなパック {#large-packs}

ルールの数に上限はありません。ルールはサーバーで評価され、結果だけが送られます。6000 個のルールを持つパックでもテストしました。それでも、1 つの[ワイルドカードのキー](/ja/modpack/match-keys#wildcards)で何百もの ID をまとめられ、パックの管理も楽になります：

```json
{
  "rules": [
    { "match": "*@twilightforest:lich", "then": { "hint": "柱の陰に隠れ、盾の弾を打ち返そう。" } },
    { "match": "@twilightforest:*", "then": { "hint": "黄昏の森の mob：黄昏の森のガイドを確認しよう。" } },
    { "match": "*acid*", "then": { "hint": "酸：防具を全部着るか、耐火のポーションを飲もう。" } }
  ]
}
```

特別なルールは一般的なルールの上に置いてください。項目を最初に設定したルールが勝ちます。
