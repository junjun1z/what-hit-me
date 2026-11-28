# What Hit Me?

「何にやられたのか」をはっきり見せる Minecraft 1.7.10〜26.3 の Forge・Fabric・NeoForge 用の Mod です。**どんな Mod パックでも、どんな Mod の組み合わせでも動きます。必須の前提 Mod はありません。**

![What Hit Me? の動作：死亡画面のまとめ、ホバーで詳細、リスポーン後のチャット要約](https://raw.githubusercontent.com/junjun1z/what-hit-me/main/docs/hero.gif)

[English README](README.md)

ダウンロード: [Modrinth](https://modrinth.com/mod/what-hit-me) · [CurseForge](https://www.curseforge.com/minecraft/mc-mods/what-hit-me) · [GitHub Releases](https://github.com/junjun1z/what-hit-me/releases)。詳しい説明（英語・日本語）: [Wiki](https://what-hit-me-wiki.vercel.app/ja/)

![死亡画面のパネル](docs/screenshots/death-screen.png)

- Minecraft 1.7.10〜26.3：Forge、Fabric（Fabric API が必要、Mod Menu は任意）、NeoForge の 63 ビルド。対応表は [docs/description.md](docs/description.md#supported-versions) にあります。
- Mod ID は `whathitme`
- クライアントだけ、サーバーだけ、両方、どの入れ方でも動作。ブロックやアイテムの追加はなし。Forge / NeoForge は標準イベントのみ（Mixin・コアMod なし）。Fabric は Fabric API のイベントと、イベントが無い所だけ小さな Mixin を使います
- ライセンス: MIT

## 設計

- 記録するのはプレイヤーだけです。ダメージ・死亡の処理は、それ以外のエンティティなら最初の1行で終わります。偽プレイヤーは無視します。
- サーバーの tick ハンドラーはありません。時間の判定、連続ダメージのまとめ、反射ダメージ、クールダウンはすべて時刻の差で計算します。被弾の処理が終わってから確認が必要なものだけ、サーバーのタスクキューに1回だけ登録します。
- 通信は死亡時、トーテム・大ダメージ時、コマンド実行時、プレイヤーの解放された設定が変わったときだけです。被弾ごとには送りません。
- Mod 一覧のキャッシュ: ダメージの種類・モブ・効果は一度だけ調べ、`modid:バージョン` の一覧（ソート済み）の SHA-256 と一緒に保存します。次回の起動で Mod 構成が同じならキャッシュから読み込み、変わっていたとき（または `/whm reload`）だけ調べ直します。
- イベント処理、パケット処理、スキャン、画面の描画は、それぞれ自分でエラーと null を受け止めて「不明」として扱います。他の Mod の壊れたダメージ源・エンティティ・アイテム・テキストがクラッシュとして広がらないようにしています。
- 履歴はプレイヤーごとの固定長リングバッファで、エンティティへの参照を持たない不変レコード（数値と文字列だけ）です。ログアウト時に破棄します。

## 機能

- **死亡画面のパネル**: 致命傷、死亡メッセージ、ダメージの属性、直前30秒のすべての被弾、「直前10秒の合計」、ヒントを表示。行にマウスを乗せると詳細。ヘッダーをドラッグで移動、`[-]` で最小化、ホイールでスクロール、`[コピー]` で内容をコピー。
- **リスポーン時のチャット通知**（自分のチャット欄だけ）: 致命傷、属性、直前10秒の合計、ヒント、詳細へのリンク。`/whm togglechat` で消せます。
- **被ダメージ履歴**（`/whm`）: 生きている間も含めた最近の被弾。同じ発生源からの3秒以内の連続ダメージは1行にまとめてヒット数を表示（`x12回`）。
- **マウスオーバーの詳細**: 防具による軽減前後のダメージ、軽減率、衝撃吸収の消費量、被弾後の体力、攻撃者の武器とエンチャント、距離、`[透明]` の攻撃者、タレット・ペット・矢の所有者、追加した Mod、内部ダメージID。`[IDをコピー]` `[非表示]` ボタン付き。
- **最大体力に対する割合**: `(最大HPの30%)` のように、被弾した時点の最大体力に対する割合を表示します。
- **周囲の状況**: 攻撃者のいないダメージ（炎、溶岩、サボテン、Mod の酸や感電ブロックなど）では、足元と体の位置にあるブロック・液体と、両手に持っているアイテムを、それぞれの Mod 名つきで表示します。連続ダメージでワールドを調べるのは最初の1回だけです。
- **反射ダメージ**: 棘の鎧のダメージや、直前（50ミリ秒以内）に自分が殴った相手からのダメージに `[⚡ 反射 / 棘の鎧]` を付け、専用のヒントを出します。
- **防具の破損**: 防具が壊れると、その時点のタイムラインに `[⚠ 破損: <防具名>]` を表示します。
- **トーテム・蘇生のスナップショット**: 不死のトーテムが発動したとき、他の Mod が死亡を取り消したり死亡後に体力を戻したりしたとき、1撃で最大体力の80%以上を失ったときに、その瞬間を保存して `[詳細]` リンク付きでチャットに通知（`/whm snapshot`）。
- **体力系 Mod への対応**: 合計体力が残ったまま死亡した場合（First Aid のような部位ダメージ）は `[部位 / 急所ダメージ (合計HPがX.X残った状態で死亡)]` と表示します。ダメージイベントなしに死亡した場合（`setHealth(0)` など）も、死亡イベントから致命傷を作るので詳細が空になりません。
- **`[詳細をコピー]`**: Markdown 形式でコピー。ディメンション、座標（任意）、最大体力、防具4部位のエンチャントと破損状態、効果も含めます。
- **統計**（`/whm stats`）: 死亡回数の合計、受けたダメージの合計、死因の上位5件。
- **効果一覧**（`/whm effects`）: 現在の効果、追加した Mod、レベル、残り時間、牛乳で消せるか（`[牛乳 ✔]` / `[牛乳 ✖]`）。
- **検索**（`/whm search`）: ダメージの種類・モブ・効果を `#bypasses_armor`、`#absolute`、`#magic`、`#fire`、`#explosion`、`#projectile`、`#damage`、`#scanned`、`#mob`、`#effect`、`#debuff`、`@modid`、または文字列で検索。組み合わせも可（`@minecraft zombie`）。
- **ダメージIDのスキャン**: Mod のダメージIDを、誰かがそのダメージを受ける前から一覧に載せます（下記参照）。
- **設定画面**: `/whm config` でどのバージョン・ローダーでも開けます。Forge / NeoForge では Mod 一覧から、Fabric では Mod Menu を入れていればそこからも開けます。グループ、検索、値はすぐに保存。Modパックがロックした行は灰色で、進行で解除される行はそう表示されます。
- **自動ヒント**: ダメージの種類と属性に応じた対策を表示。Modパックのルールで差し替え可能。
- **自分用の名前・ヒント・非表示**（`/whm pack personal`、`/whm rename`、`/whm sethint`、`/whm ignore`）。Modパックがロックしていなければ使えます。
- **テンプレート**: マウスオーバーの詳細、パネル・履歴の行、リスポーン時の要約、通知、コピー文を `{変数}` で書き換えられます。ライブプレビュー付きの**テンプレートエディター**（`/whm template`）で編集できます。
- 10言語対応。

古い Minecraft のフォントは絵文字を表示できないため、ゲームのフォントにある記号（☠ ⚠ ❤ ⚡ Σ）と文字のラベルを使っています。

## 導入パターン

| 入れる場所 | プレイヤーに見えるもの |
|---|---|
| クライアントとサーバー | サーバーからの正確なデータ（軽減前ダメージ、軽減率、衝撃吸収、武器、所有者、盾・無敵時間のフラグ、防具、周囲の状況）。各自の言語で表示。クリップボードへのコピーボタン。サーバーのルール・設定・ロックが全員に適用されます。 |
| クライアントだけ | クライアント側の推定モード。自分の体力を比べ、減ったときだけ原因を推測します（落下、溶岩、炎、溺れ、窒息、奈落、近くのモブ、飛び道具、爆発、毒、ウィザー、空腹）。記録には `[クライアント推定]` が付きます。`/whm inspect` は使えません。 |
| サーバーだけ | Mod を入れていないプレイヤー（素の Forge クライアントでも）に英語のチャットを送ります。リスポーン時の通知、トーテム・大ダメージの通知、すべての `/whm` コマンド。`[Copy ID]` は ID をチャット欄に入力します。`togglechat` と `ignore` はプレイヤーごとに保存されます。 |

シングルプレイは「クライアントとサーバー」の扱いです。入れている人と入れていない人が混在するサーバーでは、各プレイヤーにそのクライアントで使える最良のモードが選ばれます。サーバー側で OFF にした機能は、サーバーがパケットを作る段階で取り除かれます。クライアントとサーバーは同じメジャーバージョン（2.x）どうしで動きます。2.0 のサーバーに入った 1.x のクライアントには更新のメッセージが出て、2.0 のクライアントは 1.x のサーバーから抜けます。Mod を入れていないプレイヤーは、サーバーが `requireClientMod` を設定していなければいつでも参加できます。

## Mod パック製作者の方へ

### 入れる理由

- 「何に倒されたの？」という質問が減ります。プレイヤーが攻撃者、その Mod、ダメージの種類を自分で確認できます。
- ダメージの種類・攻撃者・武器・ディメンションごとに独自のヒントや名前を付けて、パックの危険を案内できます。邪魔な記録は隠せます。
- プレイヤーが進むまで秘密にできます。ボスはクエスト・進捗・ステージを終えるまで `???` でヒントもなし。防具の詳細やコマンドを進行度で解放できます。FTB Quests、Better Questing、Heracles、Game Stages、KubeJS、CraftTweaker、MineTweaker に対応（すべて任意）。
- パックらしい見た目に：すべての文章のテンプレート、死亡メッセージ、そしてすべてを編集できるゲーム内エディター。
- 前提 Mod なし、ワールドデータなし、参加時のチャットなし。いつ入れても外しても安全です。

### ファイル

```
config/whathitme/
  whathitme-common.cfg            ワールド / サーバーの設定
  whathitme-client.cfg            個人の設定、パネルの配置、自分用の名前・ヒント・非表示（クライアント）
  whathitme-client-templates.json 個人用テンプレート（クライアント）
  pack/                           パックの定義：ルール・テンプレート・設定（*.json、サブフォルダーも可）
  .cache/                         catalog_cache.json, stats_<uuid>.json, changed-settings.json
  .backup/                        パックエディターの変更や 1.3 の変換の前のファイル
```

### ルール

パックの項目はすべてルールです。マッチキー、任意の条件、`then`（条件を満たす）と `else`（満たさない）の動作でできています。

```json
{
  "rules": [
    { "match": "*@minecraft:wither_skeleton", "if": ["advancement:minecraft:nether/find_fortress"],
      "then": { "name": "&8灰の番兵", "hint": "剣で衰弱になる。ミルク入りバケツを持っていこう。" },
      "else": { "name": "???", "hide": ["attacker", "mod", "weapon", "tip"] } },
    { "match": "minecraft:lava @dim:minecraft:the_nether", "then": { "hint": "ネザーでは耐火のポーションを持ち歩こう。",
        "deathMessage": "&6{player} は耐火なしで溶岩を泳ごうとした" } },
    { "match": "mob:minecraft:creeper", "then": { "triggers": { "commands": ["give {player} minecraft:bread 4"], "oncePerPlayer": true } } },
    { "match": "minecraft:cactus", "then": { "ignore": true } }
  ]
}
```

- マッチキー：ダメージID、`@エンティティ`、`@item:`、`@dim:`、`*` / `?` のワイルドカード（`*@twilightforest:lich` = リッチからのすべての攻撃）。
- 条件：`if` / `any` / `unless` に `advancement:`、`tag:`、`score:`、`stage:`、`ftbquests:`、`bq:`、`heracles:`、`script:`（`!` で否定）。
- 動作：`name`、`hint`、`deathMessage`、`triggers`（`commands`、`oncePerPlayer`、`cooldownSeconds`）、`ignore`、`hide`（`damage_id`、`attacker`、`mod`、`weapon`、`death_message`、`tip`、`properties`、`environment`、`owner`、`distance`、`position`）。
- 優先順位はリストの順番：ファイルは `order`、次にパス、ルールはファイルの中の順。項目ごとに、その項目を設定する上から最初のルールが勝ちます。空の項目は次のルールに任せます。
- サーバーがプレイヤーごとに判断し、隠す情報は送信前に取り除きます。Fabric サーバーは全員の死亡メッセージを置き換え、Forge / NeoForge は Mod を入れたプレイヤーの分を置き換えます（ほかのプレイヤーは `requireClientMod` で断れます）。
- 1.3 のキー（`renameMap`、`hintMap`、`deathMessages`、`deathTriggers`、`defaultIgnoredDamageIds`、`lockedFeatures`、古い形のルール）を含むファイルは読み込まれません。パックエディターがバックアップ付きで変換か削除をします。

### 設定とロック

```json
{
  "settings": {
    "showTimestamp": { "value": false, "locked": true },
    "historySize": { "value": 100 },
    "showMitigationDetails": { "if": ["ftbquests:1A2B3C4D5E6F7081"], "value": true,
      "else": { "value": false, "locked": true }, "message": "&a防具の詳細が解放された" }
  },
  "locks": { "commands": ["snapshot"], "personal": ["renames"], "templates": ["copy"] },
  "disabledVariables": ["attacker_distance"]
}
```

パックの値 = プレイヤーの既定値、ロック = 強制。コマンドのロックは OP も含めた全員に効きます。表示スイッチとコマンドのロックには解除条件を付けられ、サーバーがプレイヤーごとに判断します。オフにしたテンプレート変数はどこでも空になります。

### テンプレート

マウスオーバーの詳細、パネル・履歴の行、リスポーン時の要約、通知、コピー文を `{変数}`、`{変数|代わり}`、`{damage:2}`、`&` カラー、`lang:` キーで書き換えます。個人 > パック > 組み込み（パックが出力をロックしていなければ）。ライブプレビュー付きのゲーム内エディター：`/whm template`。

### スクリプト

KubeJS（1.12.2 〜 26.1.2）、CraftTweaker（1.12.2 〜 1.21.1）、MineTweaker 3 / CraftTweaker 3.x（1.7.10 〜 1.11.2）：`addRule`、`addTemplate`、`setSetting`、`setSettingRule`、`addLock`、`disableVariable`、`script:` 条件、`{script:}` 変数、イベント、読み取り（スクリプト API 2）。ほかの Mod 向けの Java API：`io.github.junjun1z.whathitme.api.WhatHitMeApi`。

### ゲーム内パックエディター

`/whm pack`（OP、チート有効のシングルプレイ）：1 列 / 2 列の動作と各項目のルールがわかるプレビューを持つルールタブ、ダメージID・モブ・アイテム・ディメンションを絞り込める選択、テンプレートタブ、設定タブ、1.3 の枠。サーバーが判断し、バックアップと 30 段階の元に戻すがあります。OP でない人には個人モードが開きます。

### `/whm test`

`/whm test <ダメージID> [エンティティ] [アイテム] [ディメンション] [--as <プレイヤー>] [--assume <条件>]` は、各項目がどのルールから来たか、名前、ヒント、トリガー（実行しない）、死亡メッセージ、チャットの要約を表示します。

### ダメージIDのスキャン

1.7.10 〜 1.19.3：キャッシュがないとき、バックグラウンドのスレッドが Mod の jar のクラスファイルを読み（クラスは読み込みません）、ダメージ源の ID を集めます。1.19.4 以降：ダメージタイプのレジストリ。ID はパックエディターの選択、`/whm search #scanned`、`/whm test` の補完に出ます。

### 統計

`/whm stats` は死因ごとの死亡回数と実際に減った体力を数えます。プレイヤーごとに最大 100 種類をメモリに持ち、死亡時・ログアウト時・ワールドの保存時だけ `.cache/stats_<uuid>.json` に書きます。

### Mod パックに入れてもいいですか？

はい。MIT ライセンスなので、許可はいりません。

## コマンド

`/whm`（別名 `/whathitme`）。すべて Tab キーで補完できます。「OP」は権限レベル2、またはチートを有効にしたシングルプレイのことです。

| コマンド | 内容 | 使える人 |
|---|---|---|
| `/whm` または `/whm history` | 最近の被ダメージ | 全員 |
| `/whm last` | 直前の死亡の詳細 | 全員 |
| `/whm snapshot [番号]` | 保存されたトーテム・大ダメージのスナップショット（1 が最新） | 全員 |
| `/whm effects` | 現在の効果、Mod、牛乳で消せるか | 全員 |
| `/whm stats` | 死因ごとの死亡回数、死亡回数の合計、受けたダメージ | 全員 |
| `/whm search <文字列\|#タグ\|@modid>` | ダメージの種類・モブ・効果を検索 | 全員 |
| `/whm togglechat` | リスポーン時のチャット通知の ON/OFF | 全員 |
| `/whm ignore <キー>` | 自分だけダメージを非表示・再表示 | 全員 |
| `/whm rename <キー> <名前...>` / `sethint <キー> <ヒント...>` | 自分用の名前 / ヒント（空で削除） | 全員（Mod 入りクライアント） |
| `/whm template` | テンプレートエディター。`preview <出力>` / `reset [出力]` | 全員 |
| `/whm config` | 設定画面を開く（Mod を入れていないプレイヤーには設定の一覧を表示） | 全員 |
| `/whm config <キー> [値]` | 設定の表示・変更（`true`/`false`/`on`/`off`/`toggle`） | 個人の設定: 全員、ワールドの設定: OP |
| `/whm pack` | パックエディターを開く | OP（サーバーに Mod が必要） |
| `/whm pack personal` | 自分の名前・ヒント・非表示 | 全員（Mod 入りクライアント） |
| `/whm inspect <プレイヤー>` | オンラインのプレイヤーの直前の死亡と履歴 | OP |
| `/whm test <ダメージID> [エンティティ] [アイテム] [ディメンション] [--as <プレイヤー>] [--assume <条件>]` | 名前・ヒント・死亡メッセージ・トリガーを決めるルール | OP |
| `/whm reload` | 設定ファイルと pack フォルダの再読み込み、カタログの再スキャン | OP |
| `/whm server <サブコマンド>` | Mod 入りクライアントからサーバー側で実行 | サーバーに Mod が必要 |
| `/whm help` | 使えるコマンドの一覧 | 全員 |

Modパックはプレイヤー用コマンドをロックできます（全員に対して断り、help にも出ません）。`/whm copy` と `/whm copyrecap` は `[IDをコピー]` `[詳細をコピー]` ボタンが内部で使うコマンドです。

## 対応言語

English、日本語、简体中文、繁體中文、한국어、Русский、Deutsch、Français、Español、Português (Brasil)。

`python tools/check_lang.py` で、各言語ファイルに `en_us.json` と比べて足りないキーや余分なキーがないか確認できます。

## ビルド

Gradle の実行には JDK 25 が必要です。各ターゲットの Java 8 / 17 / 21 / 25 ツールチェーンは自動でダウンロードされます。

```
./gradlew collectJars
```

バージョンは `gradle.properties` の `mod_version` から取ります（`-Pmod_version=X.Y.Z` で上書き）。Minecraft バージョン / ローダーごとに 1 ターゲットで、すべての jar が `build/dist/` にコピーされます。構成、アーキテクチャ、バージョンの追加方法、移植のメモ、ゲーム内セルフテストは [BUILD.md](BUILD.md) を参照してください。

リリース: `2.0.0` のようなタグを push すると `.github/workflows/release.yml` が全ターゲットをビルドし、`publish.json` に載っている jar を [CHANGELOG.md](CHANGELOG.md) の該当バージョンの節を添えて GitHub Releases、Modrinth、CurseForge に公開します。

## ライセンス

[MIT](LICENSE) © junjun1z
