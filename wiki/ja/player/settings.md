# 設定画面

## 開き方 {#opening-it}

| バージョン / ローダー | 方法 |
|---|---|
| すべてのバージョンとローダー | `/whm config`（引数なし） |
| Forge、NeoForge | Mods 一覧 > What Hit Me? > Config |
| Fabric | Mod Menu > What Hit Me? > 設定アイコン（[Mod Menu](https://modrinth.com/mod/modmenu) を入れているときだけ。必須ではありません） |

どれも同じ画面を開きます。Minecraft 1.7.10 から 26.3 まで、すべてのバージョンで同じです。

![設定画面：表示グループの値、Modパックがロックした行、進行で解除された行](/images/ja/config.webp)

## 中身 {#what-is-in-it}

| グループ | 内容 | ファイル |
|---|---|---|
| **表示** | パネル・詳細表示・チャットに出すもの（ダメージ、防具の詳細、攻撃者、ヒント、ボタン ...） | `whathitme-client.cfg` |
| **記録** | 自分用のフィルター（最小ダメージ、大ダメージのしきい値） | `whathitme-client.cfg` |
| **レイアウト** | 死亡画面のパネルの位置・大きさ・透明度・行数 | `whathitme-client.cfg` |
| **コマンド** | 使える `/whm` コマンド（読み取り専用） | Modpack が決める |
| **個人** | 自分の名前・ヒント・非表示・テンプレートを使えるか（読み取り専用） | Modpack が決める |
| **ワールド / サーバー** | ワールド（シングルプレイ）の記録と表示のスイッチ、または mod のないサーバーでの自分の記録用 | `whathitme-common.cfg` |

グループの見出しをクリックすると開きます。すべてのキーは[設定ファイル](/ja/reference/configuration)で説明しています。行にカーソルを合わせると、説明・組み込みの既定値・Modパックの既定値が出ます。

- **値はすぐに保存されます。** スイッチはクリックで切り替わり、数値は入力して Enter で確定し、選択肢（パネルの基準位置）は小さな一覧が開きます。
- **↺** で Modパックの既定値（Modパックが決めていなければ組み込みの既定値）に戻ります。値を変えた行に出ます。
- 検索欄はすべてのグループの行を絞り込みます。
- **Esc** か **完了** で閉じます。

### Modパックが決める行 {#rows-the-modpack-decides}

| 右側の表示 | 意味 |
|---|---|
| `Modパックがロック`（灰色） | Modパックが値を固定しています。ここでも `/whm config` でも変えられません。 |
| `進行で解除`（水色） | 値が進行度（クエスト、ステージ、進捗 ...）で決まり、まだ解除されていません。 |
| `進行で解除済み`（水色） | 進行度で解除されました。値は引き続き Modパックが決めます。 |
| `OPのみ` | チートなしのシングルプレイでのワールドの設定。 |
| `使用可` / `Modパックがロック`（コマンド、個人） | そのコマンドや個人機能を使えるかどうか。 |

![コマンドと個人のグループ：使用可、Modパックがロック、進行で解除](/images/ja/config-commands.webp)

Modpack 制作者は、これらすべてを[パックエディターの設定タブ](/ja/modpack/settings)で設定します。

### ワールド / サーバー {#world-server}

- **シングルプレイ**（OP、つまりチート有効）：行を編集できます。変更は内蔵サーバーに送られ、保存されてすぐに使われます。
- **mod の入った専用サーバー**：「サーバーが設定します」という説明の行が 1 つだけ出ます。OP はサーバーの設定を[パックエディター](/ja/modpack/pack-editor)（設定タブ）で変えます。
- **mod のないサーバー**：行は自分のクライアントの記録を決めます。

::: tip 表示するには両方のファイルが必要
要素が表示されるのは、**両方**のファイル（`whathitme-client.cfg` とワールド / サーバーのファイル）でオンのときだけです。自分のスイッチがオンなのに出ないときは、pack かサーバーがオフにしています。
:::

## ボタン {#buttons}

- **テンプレート...** は、個人用テンプレートの[テンプレートエディター](/ja/modpack/template-editor)を開きます。
- **パックエディター...** は[パックエディター](/ja/modpack/pack-editor)を開きます。OP には Modpack のルール・テンプレート・設定が、それ以外の人には**個人モード**（下）が開きます。

ワールドの外（タイトル画面の Mods 一覧）ではどちらも設定画面の中で開き、ワールドの中では設定画面の上に開いて Esc で戻ります。

## 自分の名前・ヒント・非表示 {#your-own-names-tips-and-hidden-damage}

パックエディターの個人モード（`/whm pack personal`、または OP でないときの **パックエディター...**）は、自分のエントリを[マッチキー](/ja/modpack/match-keys)ごとに 1 つずつ並べます：

- **名前** - ダメージ名の代わりに表示
- **ヒント** - ヒントの代わりに表示
- **非表示** - そのダメージを自分には表示しない（`/whm ignore` や `[Mute]` ボタンと同じ）

![個人モード：自分の名前・ヒント・非表示とプレビュー](/images/ja/pack-editor-personal.webp)

エントリは自分にだけ使われ、`whathitme-client.cfg` に保存されます。Modpack のルールより優先されますが、Modpack がその種類のエントリをロックしているとき（欄が灰色で「（Modパックがロック中）」）と、ルールがその攻撃の項目を隠しているときは除きます。コマンドでも同じことができます：

```
/whm rename mob:minecraft:creeper &aクリーパー（逃げろ！）
/whm sethint minecraft:fall 跳ぶ前に下を見よう。
/whm ignore minecraft:sweet_berry_bush
/whm rename mob:minecraft:creeper          （文字なし：エントリを削除）
```

## コマンドで設定を変える {#changing-settings-with-commands}

```
/whm config                       画面を開く（mod なしのプレイヤーには設定の一覧）
/whm config showTimestamp         今の値を表示
/whm config showTimestamp false   変更
/whm config showTimestamp toggle  切り替え（true / false / on / off / toggle）
```

個人のキーは誰でも変えられます。ロックされたキーと進行度で決まるキーは、メッセージ付きで断られます。ワールド / サーバーのキーは誰でも見られ、変えられるのは OP です（mod を入れたクライアントからは `/whm server config <key> <value>`）。[コマンド一覧](/ja/reference/commands)を参照してください。

## キー割り当て {#key-bindings}

What Hit Me? は**キー割り当てを追加しません**。すべて死亡画面（マウス）、チャット（クリック / ホバー）、`/whm` コマンドで操作するので、ほかの mod の操作とぶつかることはありません。

## 言語 {#language}

mod は Minecraft の言語に従います。収録：English、日本語、简体中文、繁體中文、한국어、Русский、Deutsch、Français、Español、Português (Brasil)。mod を入れていないプレイヤーには、サーバーが送る英語の文章が表示されます。
