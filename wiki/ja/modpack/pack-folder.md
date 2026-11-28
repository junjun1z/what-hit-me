# pack フォルダー

`config/whathitme/pack/` には、パックの定義を JSON ファイルで置きます。[ルール](/ja/modpack/rules)、[テンプレート](/ja/modpack/templates)、[設定とロック](/ja/modpack/settings)です。手で編集しても、ゲーム内の[パックエディター](/ja/modpack/pack-editor)で編集しても、同じファイルに書かれます。

## 最初の起動で作られるもの {#created-on-first-start}

フォルダーがなければ、テーマごとに `_example.json` を 1 つずつ作ります。中身はすべてコメントアウトされているので、**編集するまで何も起きません**。

```
config/whathitme/pack/
  rules/_example.json       ルール：名前・ヒント・死亡メッセージ・トリガー・非表示・隠す
  settings/_example.json    設定・ロック・disabledVariables・解除条件
  templates/_example.json   テンプレート
  custom/_example.json      説明：どのファイルにどのキーを書いてもよい
```

## ファイルの読み込み方 {#how-files-are-read}

1. `pack/` 以下の `.json` ファイルを、**どのサブフォルダーからも**集めます（8 階層まで）。
2. 先頭の `"order"` の数値（小さい順、既定 0）、次にパス（小文字、アルファベット順）で並べます。`"enabled": false` のファイルは消さずに読み飛ばします。
3. **ルールはこの順で 1 つのリスト**になります。先のファイルのルールが前に来て勝ちます（[優先順位](/ja/modpack/rules#priority)）。テンプレートと設定は、同じキーなら後のファイルが前のファイルを置き換えます。ロックのリストと `disabledVariables` は足し合わされます。
4. 解析できないファイルは読み飛ばします。`/whm reload` がファイル名を表示し、サーバーログに理由が出ます。ほかのファイルは読み込まれます。
5. ファイルは UTF-8（BOM の有無は問いません）で保存してください。ほかの文字コードのファイルはシステムの文字コードで読み、ログに警告を出します。

フォルダー名は自分で整理するためだけのものです。**どのファイルにどのキーを書いてもかまいません。** テーマ別（`pack/nether.json`）、種類別（`pack/rules/...`）、mod 別（`pack/twilightforest.json`）など、好きなように分けてください。

::: tip 順番を決める
`"order"` を書く（パックエディターの矢印ボタンが書きます）か、名前の先頭に番号を付けます：`pack/10-bosses.json`、`pack/20-survival.json`。
:::

## JSON の書き方 {#json-format}

コメントと末尾のカンマが使えます：

```json
{
  // 行コメント
  /* ブロックコメント */
  "rules": [
    { "match": "minecraft:lava", "then": { "hint": "水バケツを持ち歩こう。" } },   // 末尾のカンマも OK
  ],
}
```

## すべてのキー {#all-keys}

| キー | 型 | ページ |
|---|---|---|
| `rules` | ルールのオブジェクトのリスト | [ルール](/ja/modpack/rules) |
| `templates` | オブジェクト：出力 -> 行のリスト | [テンプレート](/ja/modpack/templates) |
| `settings` | オブジェクト：設定キー -> 値 / `{ "value", "locked" }` / 解除条件 | [設定とロック](/ja/modpack/settings) |
| `locks` | オブジェクト：`commands`、`personal`、`templates` -> リスト | [設定とロック](/ja/modpack/settings#commands) |
| `disabledVariables` | テンプレート変数名のリスト | [設定とロック](/ja/modpack/settings#templates) |
| `order` | 数値（既定 0） | ファイルの読み込み順。小さい方が先 |
| `enabled` | 真偽値（既定 `true`） | `false` = 読み込まない |
| `memo` | 文字列 | ファイルのメモ。パックエディターに表示される（ルールには別に `memo` がある） |

1 つのファイルにまとめた例：

```json
{
  "order": 10,
  "memo": "Ember Frontier のボス",
  "rules": [
    { "match": "*@minecraft:wither_skeleton", "if": ["advancement:minecraft:nether/find_fortress"],
      "then": { "name": "&8灰の番兵", "hint": "剣で衰弱になる。ミルク入りバケツを持っていこう。" },
      "else": { "name": "???", "hide": ["attacker", "mod", "weapon", "tip"] } }
  ],
  "templates": { "copy": ["**死亡のまとめ**（{time}）", "{timeline}"] },
  "settings": { "showTimestamp": { "value": false, "locked": true } },
  "locks": { "commands": ["snapshot"], "templates": ["copy"] },
  "disabledVariables": ["attacker_distance"]
}
```

## 警告 {#warnings}

`/whm reload`、サーバーログ、パックエディターは、問題を黙って無視せずに知らせます：

| 問題 | どうなるか |
|---|---|
| 知らないキー（例：`"tip"`、`"than"`、`"command"`） | 無視し、「`hint` / `then` / `commands` のことですか？」と表示 |
| 型の違うセクション（`"rules": 5`、`"settings": []`） | セクションを読み飛ばす。リストの代わりにルールのオブジェクトが 1 つなら、1 つのルールとして読む |
| `match` のないルール | 読み飛ばす（すべてのダメージに一致してしまうため。すべてにしたいときは `"*"`） |
| 条件のないルールの `else` | 残るが使われない |
| 不正な設定値（型違い、範囲外、知らないキー） | 値を無視 |
| レイアウト / 記録の設定に付けた条件 | 条件を無視 |
| 数値でない `"order"` | 0 として読む |
| 知らないテンプレート変数、オフにした変数の使用 | 警告（変数は空になる） |
| 知らない条件の接頭辞、入っていないクエスト mod、このバージョンにない条件 | 条件は満たさない扱い |

## 1.3 形式のファイル {#legacy-files}

What Hit Me? 2.0 が読むのは、このページの形式だけです。1.3 形式のキー（`renameMap`、`hintMap`、`deathMessages`、`deathTriggers`、`defaultIgnoredDamageIds`、`lockedFeatures`、そして `name` / `hint` / `hide` / `commands` を直接書いたルール）は**読み込まれません**。pack ファイルにまだそれがあると：

- サーバーログが起動時と `/whm reload` のときに警告し（ファイルとキー）、`/whm reload` にも表示されます。
- OP には参加の数秒後にチャットで知らせます。
- [パックエディター](/ja/modpack/pack-editor)のすべてのタブの上に、ファイルとキーを並べた赤い枠と 2 つのボタンが出ます：
  - **2.0 形式に変換**：そのファイルをルール・テンプレート・設定に書き換えます（そのファイルのコメントは失われます）。
  - **1.3 の項目を削除**：古いキーを取り除きます。ほかに何もないファイルは削除されます。「元に戻せません。」

どちらのボタンも、先にファイルとキーを表示し、触るファイルをすべて `config/whathitme/.backup/legacy-<時刻>/` にコピーしてから実行します。結果にバックアップのフォルダー名が表示されます。

![パックエディターの 1.3 の枠と 2 つのボタン](/images/ja/pack-editor-legacy.webp)

![1.3 の項目を削除する前の確認](/images/ja/pack-editor-legacy-delete.webp)

## 変更を反映する {#applying-changes}

- `/whm reload`（OP）を実行します。読み込んだファイル数とエラーのあるファイル（名前付き）、上の警告が表示されます。開いている[パックエディター](/ja/modpack/pack-editor)にはすぐに新しいファイルが表示されます。
- 専用サーバーではサーバーが読み直し、結果を mod を入れたすべてのクライアントにすぐに送ります。
- シングルプレイでワールドを開く（またはサーバーを起動する）と、pack フォルダーと `whathitme-common.cfg` を読み直します。ゲーム中の編集は、`/whm reload` をしなくても次のワールドで使われます。
- パックエディターは自分で保存して読み直します。

::: warning クライアントだけに入れた場合
サーバーに mod がないとき、各クライアントは**自分の** pack フォルダーを使います。ルールの名前・ヒント・非表示は効きますが、条件は満たさない扱いで、何も隠されず、トリガーも実行されません。
:::

![/whm reload：読み込んだファイル、エラーのあるファイル、警告](/images/ja/whm-reload.webp)
