# コマンド一覧

すべてのコマンドは `/whm`（別名 `/whathitme`）で始まり、Tab キーで補完できます。

**OP** はサーバーでの権限レベル 2、またはチート有効のシングルプレイのことです。チートなしのシングルプレイは OP では**ありません**。

`/whm help` とタブ補完は、使えるコマンドだけを表示します。OP 用のコマンドはほかのプレイヤーには表示されず、Modpack が[使用不可](/ja/modpack/settings#commands)にしたコマンドは誰にも表示されません。シングルプレイでは `/whm server` も表示されません。

## 一覧 {#overview}

| コマンド | 内容 | 使える人 |
|---|---|---|
| `/whm` または `/whm history` | 最近の被ダメージ | 全員 |
| `/whm last` | 直前の死亡の詳細 | 全員 |
| `/whm snapshot [n]` | 保存されたトーテム / 大ダメージのスナップショット（1 = 最新） | 全員 |
| `/whm effects` | 現在の効果、追加した mod、牛乳で消せるか | 全員 |
| `/whm stats` | 原因ごとの死亡回数、合計死亡回数、受けたダメージ | 全員 |
| `/whm search <文字列\|#タグ\|@modid>` | ダメージの種類・mob・効果を検索 | 全員 |
| `/whm togglechat` | リスポーン時のチャット要約を ON / OFF | 全員 |
| `/whm template` | テンプレートエディターを開く | 全員（mod 入りのクライアント） |
| `/whm template preview <出力>` | 最新の死亡でテンプレートを表示 | 全員 |
| `/whm template reset [出力]` | 個人用テンプレートを削除 | 全員（mod 入りのクライアント） |
| `/whm config` | 設定画面を開く（mod なしのプレイヤーには一覧） | 全員 |
| `/whm config <key> [value]` | 設定の表示・変更 | 個人のキー：全員。ワールド / サーバーのキー：表示は全員、変更は OP |
| `/whm pack` | [パックエディター](/ja/modpack/pack-editor)を開く | OP（mod 入りのクライアント、mod の入ったサーバー） |
| `/whm inspect <player>` | オンラインのプレイヤーの直前の死亡と履歴 | OP |
| `/whm test <damage_id> [entity] [item] [dim] [--as <player>] [--assume <condition>]...` | 名前・ヒント・死亡メッセージ・トリガーを決めるルール、チャットのプレビュー | OP |
| `/whm reload` | 設定ファイルと pack フォルダーの再読み込み、カタログの再スキャン | OP |
| `/whm server <サブコマンド>` | mod 入りのクライアントから、サーバー側で実行 | サーバーに mod が必要。シングルプレイでは使えない |
| `/whm help` | コマンド一覧 | 全員 |

`/whm copy <text>`、`/whm copyrecap`、`/whm mute <id>` は `[Copy ID]`、`[Copy Recap]`、`[Mute]` ボタンが使うコマンドで、help には出ません。

自分用の名前・ヒント・非表示は、コマンドではなく[個人モード](/ja/player/settings#your-own-names-tips-and-hidden-damage)（`/whm config` の **パックエディター...**）で編集します。

### コマンドを使える人 {#who-may-use-a-command}

コマンドごとに、Modpack が **みんな**、**OP のみ**、**使用不可**（OP も使えない）を決めます。[設定とロック](/ja/modpack/settings#commands)を参照してください。

| コマンド | 初期値 | 選べるもの |
|---|---|---|
| `history`、`last`、`snapshot`、`effects`、`stats`、`search`、`togglechat`、`template`、`config` | みんな | みんな / OP のみ / 使用不可 |
| `inspect`、`test` | OP のみ | OP のみ / 使用不可 |
| `pack`、`reload` | OP のみ | 常に OP のみ |

使用不可のコマンドは「/whm stats はModパックによって無効にされています。」、OP のみのコマンドは「OP権限 (レベル2) が必要です。」と答えます。どちらも、使えない人の help と補完には出ません。プレイヤーの進行度で変えることもできます（[解除条件](/ja/modpack/settings#unlock-conditions)）。

## 詳細と例 {#details-and-examples}

### `/whm config <key> [value]` {#whm-config-key-value}

```
/whm config showInternalDamageId false
/whm config anchorPoint TOP_RIGHT
/whm config ignoredDamageIds minecraft:cactus, minecraft:sweet_berry_bush
```

真偽値には `true`、`false`、`on`、`off`、`yes`、`no`、`toggle` が使えます。リストはカンマ区切りで、リスト全体を置き換えます。Modpack がロックしたキーは断られ（「... はModパックによってロックされています。」）、プレイヤーの進行度で決まるキーも断られます（「... はあなたの進行状況で決まります (Modパック)。」）。[設定画面](/ja/player/settings)を参照してください。

### `/whm inspect <player>` {#whm-inspect-player}

オンラインのプレイヤーの直前の死亡のまとめと履歴を、`[Copy ID]` / `[Mute]` ボタンなしで表示します。ルールは**調べられる**プレイヤーの進行度を使います。サーバーに mod が必要です。

### `/whm test` {#whm-test}

```
/whm test minecraft:lava
/whm test mob:minecraft:zombie - minecraft:iron_sword
/whm test minecraft:arrow twilightforest:skeleton_druid - twilightforest:twilight_forest
/whm test minecraft:generic twilightforest:lich --as Steve --assume ftbquests:1A2B3C4D5E6F7081
```

仮のとどめの一撃を作り、そのプレイヤーの進行度で次を表示します：

- 各項目がどのルールから来たか（`name はルール *@minecraft:wither_skeleton (rules/bosses.json #1) から`）
- 結果の名前とヒント、隠した項目、非表示かどうか
- 実行されるトリガー（埋めた状態で。**実行はしません**）
- 死亡メッセージ
- チャットの要約のプレビュー

`-` で引数を飛ばせます。ディメンションの既定は自分のいる場所です。`--as <player>` はオンラインのプレイヤーの進行度を使い、`--assume <condition>` は条件を満たしたとみなします（複数書ける。`!condition` は満たしていないとみなす）。[パックエディター](/ja/modpack/pack-editor#preview)は、ルールごとに同じ出力を表示します。詳しくは[スキャナーと /whm test](/ja/modpack/scanner#whm-test)。

![/whm test：各項目のルール、名前、ヒント、チャットのプレビュー](/images/ja/whm-test.webp)

### `/whm reload` {#whm-reload}

両方の `.cfg` ファイルと pack フォルダーを読み直し、カタログを再スキャンして、次を表示します：

- 読み込んだ pack ファイルの数と、解析できなかったファイル（そのファイルは読み飛ばし）
- [pack ファイルの警告](/ja/modpack/pack-folder#warnings)：知らないキー（「... のことですか？」）、型違い、不正な設定値、`match` のないルール、知らないテンプレート変数、オフにした変数の使用
- 条件の問題：知らない接頭辞、入っていないクエスト mod、このバージョンにない条件
- [1.3 形式](/ja/modpack/pack-folder#legacy-files)のファイル（読み込まれない）
- Forge / NeoForge の[死亡メッセージの警告](/ja/modpack/require-client-mod#the-death-message-warning)
- スクリプトが登録したものと、失敗したスクリプトの関数（[スクリプト連携](/ja/modpack/scripts#reload-and-errors)）

mod 入りのクライアントではクライアントのファイルも読み直し、OP ならサーバーにも読み直しを頼みます。

![/whm reload の出力](/images/ja/whm-reload.webp)

### `/whm template` {#whm-template}

```
/whm template                    エディターを開く
/whm template preview summary    hover | line | summary | alert | copy
/whm template reset              個人用テンプレートをすべて削除
/whm template reset hover        1 つの個人用テンプレートを削除
```

[テンプレート](/ja/modpack/templates)と[テンプレートエディター](/ja/modpack/template-editor)を参照してください。Modpack がロックした出力は変更もリセットもできません。

### `/whm server <サブコマンド>` {#whm-server-subcommand}

サーバーに入っている mod 入りのクライアントから、コマンドのサーバー版（`history`、`last`、`stats`、`config`、`search`、`inspect`、`test`、`reload`、`help`）を実行します。シングルプレイでは使えません：

```
/whm server config requireClientMod true
/whm server history
```
