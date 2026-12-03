# 更新履歴

古いバージョンも含めた完全な更新履歴は [GitHub の CHANGELOG.md](https://github.com/junjun1z/what-hit-me/blob/main/CHANGELOG.md)（英語）にあります。ダウンロード：[Modrinth](https://modrinth.com/mod/what-hit-me)、[CurseForge](https://www.curseforge.com/minecraft/mc-mods/what-hit-me)、[GitHub Releases](https://github.com/junjun1z/what-hit-me/releases)。

## 2.0.0

### 互換性のない変更

- 新しい pack 形式：すべてが[ルール](/ja/modpack/rules)になりました。`match`、任意の条件、`then` / `else` の中の動作 `name`、`hint`、`deathMessage`、`triggers`、`ignore`、`hide` です。1.3 形式のファイルは読み込まれません。[パックエディター](/ja/modpack/pack-editor)で変換か削除ができます（[1.3 のファイル](/ja/modpack/pack-folder#legacy-files)）。
- 優先順位はリストの順番だけ：項目ごとに上から最初のルールが勝ちます（[優先順位](/ja/modpack/rules#priority)）。
- What Hit Me? は同じメジャーバージョンどうしでだけ一緒に動きます（[バージョンのルール](/ja/guide/multiplayer#version-rule)）。mod を入れていないプレイヤーは参加できます。
- スクリプト API 2：`then` / `else` 付きの `addRule`、`setSetting`、`setSettingRule`、`addLock`、`disableVariable`。マップ用の関数はなくなりました（[スクリプト](/ja/modpack/scripts)）。
- コマンド：Modpack がコマンドごとに「みんな / OP のみ / 使用不可」を選べるようになりました。`/whm pack` と `/whm reload` は常に OP のみです。`/whm rename`、`/whm sethint`、`/whm ignore`、`/whm dump` はなくなりました（自分の名前・ヒント・非表示は個人モードで編集）。シングルプレイでは `/whm server` を表示しません。

### 新機能

- [`/whm stats`](/ja/player/tools) で、近接攻撃でない死因ごとに攻撃者を表示（`矢` のスケルトン / ストレイ）。非表示と隠すのルールは攻撃者ごとに効きます。
- パックエディター・個人モード・キービルダーで、マッチキーが何にも一致しない理由を入力中に表示（「名前空間 (modid:) がない … minecraft:a のことですか？」「@item: に値がない」）（[その場の確認](/ja/modpack/pack-editor#inline-checks)）。
- サーバーに送りきれない長さの個人の非表示一覧（8000 文字 / 500 キー超）は、チャットとログで 1 回お知らせします（[自分の非表示](/ja/player/settings#your-own-names-tips-and-hidden-damage)）。
- [設定とロック](/ja/modpack/settings)：設定ごとのパックの値とロックを 1 つの画面に。コマンドのロック、個人機能のロック、テンプレート出力のロック、オフにできるテンプレート変数。
- 表示スイッチとコマンドのロックの[解除条件](/ja/modpack/settings#unlock-conditions)。プレイヤーごとに判断し、解除メッセージも出せます。
- [パックエディター](/ja/modpack/pack-editor)：1 列 / 2 列のルールエディターと、各項目のルールがわかるプレビュー、ダメージ ID・mob・アイテム・ディメンションを絞り込める選択、テンプレートタブと設定タブ、個人モード、折り返すテキスト欄。
- すべてのバージョンで新しい[設定画面](/ja/player/settings)。Modpack がロックしたものや進行で解除されるものがわかります。
- `/whm help` と補完は使えるコマンドだけを表示。知らないキー・型違い・不正な値についての [pack ファイルの警告](/ja/modpack/pack-folder#warnings)。

### 修正

- `match` のないルールがすべてのダメージに一致していました。警告を出して読み飛ばすようにしました。
- 書き間違えたルールのキーを、意図したと思われるキーと一緒に知らせるようにしました。
- Forge 1.7.10 〜 1.12.2 の `/help` が古い `/whm` の使い方を表示していました。
- Modpack が位置をロックした死亡画面のパネルを、まだドラッグできていました（位置が保存されてから元に戻っていました）。ロック中のパネルは動かず、何も保存されません。`minimized` をロックすると `[-]` / `[+]` ボタンが出ません（[レイアウトのロック](/ja/modpack/settings#groups)）。
- 非表示のダメージ（`[Mute]`、個人モード、`"ignore": true` のルール）は一覧から消えるだけで、`Last 10s Total`、`/whm` の件数、`{total}` / `{total_hits}`、`/whm stats`、とどめの一撃にはまだ数えられていました。どこにも数えないようにしました。非表示のとどめの一撃の代わりには死亡メッセージを出し、非表示のダメージではトーテム / 大ダメージの通知も出しません（[非表示](/ja/modpack/names-and-tips#hiding-damage)）。
- ワイルドカード：名前空間なしのディメンションのワイルドカード（`@dim:the_*`）が何にも当てはまりませんでした。プレイヤー自身の `*@*` / `@item:*` のキーが `*` に負けることがありました。当てはまりようのないキー（`mod:<modid>`、値のない `@item:`、2 つのダメージ ID）を警告するようにしました。キービルダーが `@ITEM:` / `@entity:` を読めるようになり、`<mod>:*` ボタンは mod の絞り込みだけでも使えます。[ワイルドカード](/ja/modpack/wildcards)を参照。
- Forge 1.19 〜 1.21.5 / NeoForge 1.20.2 〜 1.21.5 のチャットのボタン：`[Mute]` がプレイヤー自身のリストではなくサーバー側のリストを変えていました（シングルプレイ・LAN・mod 入りのサーバー）。mod のないサーバーでは何も起きませんでした。`[Copy ID]` / `[Copy Recap]` / `[Details]` も同じでした。クリックした `/whm` のリンクはクライアントで実行し、`[Mute]` はすぐに反映されます。
- `[Copy Recap]` / `[Copy]` でボタンの文字（`[Copy ID] [Mute]`、`[Copy Recap]`）までコピーされていました。
- 攻撃者やダメージ ID を隠しても、そこから作るダメージ名（`Lich Bolt` など）が表示されていました。ルールで名前を付けない限り `???` と表示します（[隠す](/ja/modpack/names-and-tips#hide)）。`/whm stats` もルールに従います。
- 決して当てはまらないキー（迷い込んだ `a`、`@zombie` など）を個人モード・パックエディター・`/whm mute` で保存できていました。今は受け付けず、`ignoredDamageIds` から読み込み時に取り除きます。
