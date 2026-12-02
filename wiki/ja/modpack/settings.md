# 設定とロック

Modpack は、すべての設定の既定値、プレイヤーが変えてよい設定、使ってよいコマンドと個人機能、使えるテンプレート変数を決められます。すべて pack フォルダー（どの pack ファイルにも書ける `"settings"`、`"locks"`、`"disabledVariables"`）にあり、1 つの画面で編集します。[パックエディター](/ja/modpack/pack-editor)の**設定タブ**です。

![設定タブ：設定ごとに 1 行、値・解除条件の「if」・ロック](/images/ja/pack-editor-settings.webp)

## 値とロック {#values-and-locks}

`whathitme-common.cfg` と `whathitme-client.cfg` のすべてのキー（[設定ファイル](/ja/reference/configuration)を参照）に、パックの値とロックを付けられます：

```json
{
  "settings": {
    "historySize": { "value": 100 },
    "showTimestamp": { "value": false, "locked": true },
    "showInternalDamageId": { "locked": true },
    "scale": 0.7
  }
}
```

| 書き方 | 効果 |
|---|---|
| `"value"` だけ | プレイヤーの**既定値**。プレイヤーが自分で値を選んでいない間（ゲーム内でも、ファイルの編集でも）使われる |
| `"value"` + `"locked": true` | **強制**。プレイヤーは変えられない。設定画面では灰色で「Modパックがロック」と表示され、`/whm config` は断る |
| 値なしの `"locked": true` | 組み込みの既定値に固定 |
| `"key": 100` | `{ "value": 100 }` の短縮形 |

- 不正な値（型違い、範囲外、知らない選択肢）は[警告](/ja/modpack/pack-folder#warnings)を出して無視します。
- mod の入ったサーバーでは、サーバーのパックが mod を入れたすべてのクライアントについて決めます（接続中はクライアントのファイルがそれに従います）。シングルプレイとクライアントだけのときは、自分の pack フォルダーが決めます。
- ロックした表示スイッチは両方のファイルで強制されます。オンでロックすれば、プレイヤーがオフにしていても表示されます。
- 2 つのファイルが同じキーを設定したら、後のファイルが勝ちます。

設定タブの各行には、値の操作（チェックボックス、Enter で確定する数値欄、選択ボタン）、パックの値を消す **↺**、[解除条件](#unlock-conditions)の **if**、**ロック**のチェックボックスがあります。パックの値がない行は灰色です。変更はすぐに保存され、**元に戻す**で最後の変更を取り消せます。設定は、そのキーを持つ最後に読み込まれたファイルに、なければ `settings/pack-settings.json` に書かれます。

### グループ {#groups}

| グループ | 行 |
|---|---|
| **表示** | 表示スイッチ（パネル、チャットの要約、通知、防具の詳細、攻撃者、ヒント、ボタン ...） |
| **記録** | フィルター（しきい値）と記録（`historySize`、`mergeWindowSeconds`、`summarySeconds`、`recapSeconds`、`maxSnapshots`、`requireClientMod`） |
| **レイアウト** | 死亡画面のパネル（`anchorPoint`、位置、`scale`、透明度、行数） |
| **テンプレート** | 5 つのテンプレート出力のロックと、テンプレート変数のオン / オフ一覧 |
| **コマンド** | コマンドごとに使える人：みんな、OP のみ、使用不可 |
| **個人** | 個人の名前・ヒント・非表示リスト・テンプレートのロック |

`offsetX` か `offsetY` をロックすると、パネルはその位置に固定されます。プレイヤーはドラッグできず、プレイヤーのファイルにも何も保存されません。`minimized` をロックすると `[-]` / `[+]` ボタンが消えます。初期位置だけ決めて動かせるようにしたいときはロックしないでください。

グループの見出しには「n / m ロック中」と、グループ全体をロックする（すべてロック中なら解除する）チェックボックスがあります。コマンドの見出しには代わりに「n / m 変更」と出ます。検索欄はすべてのグループの行を絞り込みます。

## コマンド {#commands}

```json
{ "settings": { "command.stats": "op", "command.snapshot": "none", "command.test": "none" } }
```

コマンドの行には、ロックのチェックボックスの代わりに選択ボタンがあります：

| 値 | 使える人 | help と補完 |
|---|---|---|
| `all`（みんな） | すべてのプレイヤー | 全員に表示 |
| `op`（OP のみ） | OP（権限レベル 2、チート有効のシングルプレイ） | OP にだけ表示 |
| `none`（使用不可） | 誰も使えない（OP も） | 誰にも表示しない |

| コマンド | 初期値 | 選べるもの |
|---|---|---|
| `history`、`last`、`snapshot`、`effects`、`stats`、`search`、`togglechat`、`template`、`config` | `all` | `all`、`op`、`none` |
| `inspect`、`test` | `op` | `op`、`none` |
| `pack`、`reload` | `op` | 常に `op`（「OPのみ（固定）」と表示） |

- `/whm pack` と `/whm reload` は使用不可にできません。誰も使えなくなると、ゲーム内でパックを直せなくなるためです。pack ファイルで `"command.pack": "none"` と書いても、警告を出して無視します。
- `config` を `op` か `none` にすると、プレイヤーは設定画面と個人モードも開けなくなります。
- `"locks": { "commands": ["stats"] }` も使えます。`"command.stats": "none"` と同じ意味です。
- 間違った値（`"command.stats": "maybe"`、`"command.test": "all"`）は `/whm reload` が知らせます。`inspect` / `test` の `all` は `op` になります。

![コマンドのグループ：コマンドごとに使える人を選ぶ](/images/ja/pack-editor-settings-commands.webp)

## 個人機能 {#personal}

```json
{ "locks": { "personal": ["renames", "hints", "ignore", "templates"] } }
```

| ロック | プレイヤーが使えなくなるもの |
|---|---|
| `renames` | 自分の名前（個人モード） |
| `hints` | 自分のヒント（個人モード） |
| `ignore` | 自分の非表示（個人モード、`[Mute]`） |
| `templates` | 個人のテンプレート（すべての出力） |

ロックした個人設定は使われず、`[Mute]` ボタンは断られ、[個人モード](/ja/player/settings#your-own-names-tips-and-hidden-damage)の欄は読み取り専用になります。

## テンプレートと変数 {#templates}

```json
{
  "locks": { "templates": ["summary", "copy"] },
  "disabledVariables": ["attacker_distance", "attacker_owner"]
}
```

- ロックした出力（`hover`、`line`、`summary`、`alert`、`copy`）は常にパックのテンプレート（または組み込みの見た目）を使い、プレイヤーの `/whm templates` では読み取り専用になります。[テンプレートタブ](/ja/modpack/pack-editor#templates-tab)にも出力ごとに同じロックがあります。
- **オフにした変数**はどこでも空になります。個人とパックのテンプレート、ルールの名前・ヒント・死亡メッセージ・トリガーのコマンドでもです。プレースホルダーがすべて空の行は消え、`{var|代わり}` は代わりの文字を出します。エディターでは灰色で「Modパックによりオフ」と表示され、パックのテンプレートやルールがまだ使っていると `/whm reload` が警告します。

![テンプレートのグループ：出力のロックと変数の一覧](/images/ja/pack-editor-settings-templates.webp)

## 解除条件 {#unlock-conditions}

表示スイッチとコマンドのロックは、ルールと同じ[条件](/ja/modpack/conditions)（進捗、タグ、スコア、Game Stages、FTB Quests、Better Questing、Heracles、`script:`）でプレイヤーの進行度に合わせられます：

```json
{
  "settings": {
    "showMitigationDetails": {
      "if": ["advancement:minecraft:story/obtain_armor"],
      "value": true,
      "else": { "value": false, "locked": true },
      "message": "&a防具の詳細が解放された：攻撃にカーソルを合わせると防具が防いだ分が見える。"
    },
    "command.stats": {
      "if": ["ftbquests:1A2B3C4D5E6F7081"],
      "value": "all",
      "else": { "value": "none" },
      "message": "&a/whm stats が使えるようになった"
    }
  }
}
```

| 項目 | 意味 |
|---|---|
| `if` / `any` / `unless` | 条件（すべて / 少なくとも 1 つ / どれも満たさない） |
| `value`、`locked` | 条件を**満たす**ときの値とロック（コマンドの行では `value` が `all`、`op`、`none`） |
| `else` | **満たさない**ときの `{ "value": ..., "locked": ... }` |
| `message` | 条件を満たしたときのチャット（任意、`&` カラー、`lang:` キー） |

- 条件を付けられるのは**表示スイッチ**と **`command.<名前>`** の行だけです。レイアウト・記録・フィルターの設定は全員同じです（条件を付けても警告を出して無視）。`"command.stats": "none"` は条件のない普通の設定です。
- サーバーはオンラインのプレイヤーを数秒ごとに確認し、各プレイヤーに当てはまる値とロックを送ります。mod を入れていないプレイヤーにも、サーバーが作る出力（チャット、通知）はその人の値で作られます。
- 解除メッセージは、行が「満たさない」から「満たす」に変わったときに送られます。ログインや読み直しのときは送りません。
- プレイヤーの設定画面では、これらの行は読み取り専用で「進行で解除」または「進行で解除済み」と表示されます。
- プレイヤーがいないとき（サーバー全体の判断、クライアントだけのとき）は **満たさない** 側が使われます。

設定タブで行の **if** を押すと（条件が n 個ある行は **if n** と表示）ダイアログが開きます。条件（**+ 条件...** は条件の選択を開き、**+ 手入力** は空の行を追加）、満たすときと満たさないときの値とロック（コマンドでは使える人）、解除メッセージ、**条件を削除**（満たすときの値を普通の設定として残す）があります。条件のある行は「条件による」と表示され、ロックのチェックボックスはダイアログで決まります。

![showMitigationDetails の解除条件ダイアログ](/images/ja/pack-editor-unlock.webp)

![値とロックを設定し、解除条件を追加するところ](/images/ja/pack-editor-settings.gif)

## スクリプトから {#from-scripts}

スクリプトは実行時にこれらをすべて行えます：`setSetting(key, value, locked)`、`setSettingRule(key, json)`、`addLock(group, name)`、`disableVariable(name)`。[スクリプト連携](/ja/modpack/scripts)を参照してください。スクリプトが追加したロックは設定タブに表示されますが、そこでは外せません。

## 権限 {#permissions}

What Hit Me? には権限ノードはありません。バニラの OP レベルを使います：

| 誰が | できること |
|---|---|
| 全員 | `all` のコマンド（初期値ではプレイヤー用コマンドすべて）、個人の `/whm config` と個人モード、ワールドの `/whm config` の表示、`/whm template` |
| **OP**（権限レベル 2、またはチート有効のシングルプレイ） | さらに `op` のコマンド（初期値では `inspect`、`test`）、`reload`、`/whm pack`、ワールドの `/whm config` の変更 |
| サーバーのコンソール | サーバー側のすべて。ルールのトリガーはコンソールの権限で実行される |

::: info ロックは OP より強い
ロックした設定や使用不可のコマンドは、OP も含めて誰もゲーム内で使ったり変えたりできません。OP はパックエディターの設定タブでロックや選択そのものを変えるか、pack ファイルを編集して `/whm reload` します。
:::
