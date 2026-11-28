# Modpack 制作者向け：概要

## What Hit Me? を入れる理由

- **「何に殺されたの？」という質問が減ります。** プレイヤー自身が攻撃者、その mod、ダメージの種類を確認できます。
- **pack の危険をプレイヤーに案内できます。** ダメージの種類・攻撃者・武器・ディメンションごとに、独自の名前とヒントを付けられます。
- **進むまで秘密にしておけます。** ボスのクエストを終えるまでは `???` と表示してヒントも出さず、防具の詳細やコマンドを進行度で解放できます。
- **途中から入れても安全です。** 前提 mod なし、ワールドデータなし、ブロックやアイテムなし、参加時のチャットなし。いつでも外せます。
- **MIT ライセンス**なので、許可なくどの pack にも入れられます。

## カスタマイズできること

| やりたいこと | 使うもの | ページ |
|---|---|---|
| ダメージにわかりやすい名前を付ける、独自のヒントを書く | ルールの動作 `name`、`hint` | [名前・ヒント・非表示・隠す](/ja/modpack/names-and-tips) |
| 邪魔な記録を隠す（サボテン、mod の継続ダメージ） | ルールの動作 `ignore` | [名前・ヒント・非表示・隠す](/ja/modpack/names-and-tips#hiding-damage) |
| バニラの死亡メッセージを置き換える | ルールの動作 `deathMessage` | [死亡メッセージ](/ja/modpack/death-messages) |
| 死んだときにコマンドを実行する | ルールの動作 `triggers` | [トリガー](/ja/modpack/death-triggers) |
| プレイヤーが進むまで秘密にする | ルールの条件、`else`、`hide` | [ルール](/ja/modpack/rules)、[条件](/ja/modpack/conditions) |
| 攻撃者・武器・ディメンションで分ける | マッチキー | [マッチキー](/ja/modpack/match-keys) |
| 既定値を決める、設定をロックする | `settings` | [設定とロック](/ja/modpack/settings) |
| コマンドと個人機能をロックする | `locks` | [設定とロック](/ja/modpack/settings#commands) |
| 設定とコマンドを進行度で解放する | 解除条件 | [設定とロック](/ja/modpack/settings#unlock-conditions) |
| パネル・詳細・要約・通知・コピー文を書き換える | `templates` | [テンプレート](/ja/modpack/templates) |
| テンプレート変数をオフにする | `disabledVariables` | [設定とロック](/ja/modpack/settings#templates) |
| すべてのクライアントに mod を必須にする | `requireClientMod` | [バージョンと requireClientMod](/ja/modpack/require-client-mod) |
| クエストの進行度を使う（FTB Quests、Better Questing、Heracles、Game Stages） | 条件 | [クエスト mod](/ja/modpack/quest-mods) |
| KubeJS / CraftTweaker / MineTweaker から動かす | スクリプト API 2 | [スクリプト連携](/ja/modpack/scripts) |
| pack のダメージ ID をすべて調べる | スキャナー、選択 | [スキャナーと /whm test](/ja/modpack/scanner) |
| ここまでの設定をゲーム内で編集する | `/whm pack` | [パックエディター](/ja/modpack/pack-editor) |

## 5 分でわかる使い方 {#quick-start-5-minutes}

1. mod を入れてゲーム（またはサーバー）を一度起動します。`config/whathitme/pack/` がコメントアウトされた例と一緒に作られます。
2. pack の何かで死んで、とどめの一撃にマウスを乗せ、`[Copy ID]` をクリックします。または `/whm pack` を開いて **+ 追加** と **選択...** で、すべてのダメージ ID・mob・アイテム・ディメンションを探せます。
3. `config/whathitme/pack/mypack.json` を作ります（パックエディターなら **完了** を押すだけ）。

   ```json
   {
     "rules": [
       { "match": "minecraft:outOfWorld", "then": { "name": "&5奈落" } },
       { "match": "mob:minecraft:creeper", "then": { "hint": "クリーパーはシューッと鳴ってから爆発する。走って離れよう！" } }
     ]
   }
   ```

4. `/whm reload`（OP）を実行します。読み込んだ pack ファイルの数と問題が表示されます。パックエディターは自分で読み直します。
5. 死ななくても結果を確認できます：`/whm test mob:minecraft:creeper`、またはパックエディターのルールの下のプレビュー。

## 値の決まり方 {#where-values-come-from}

```
ルール（pack ファイル、次にスクリプト）：項目ごとに上から最初のルール
        |  プレイヤー自身の名前・ヒント・非表示が勝つ（ロックされているか、ルールが隠しているときは除く）
テンプレート：個人 > pack > 組み込み（出力がロックされていなければ）
設定：ロックされた pack の値 > プレイヤー自身の値 > pack の値 > 組み込みの既定値
```

- **表示スイッチ：** プレイヤーのファイルとワールド / サーバーのファイルの両方でオンのときだけ表示されます。
- **自動ヒント**は、ヒントを設定するルールがなく、ヒントが隠されていないときに出ます。

## modpack に入れるとき {#shipping-it-in-a-modpack}

- `config/whathitme/pack/` フォルダー（ルール、テンプレート、設定）を同梱します。`whathitme-common.cfg` は、そこでワールドの設定を変えたときだけ同梱します。pack の設定に書く方がおすすめです。
- パネルの配置を固定したいのでなければ、`whathitme-client.cfg` は同梱**しない**でください。プレイヤーが変更するファイルです。
- `.cache/` は同梱してもしなくても構いません。自動で作り直されます。`.backup/`（パックエディターのバックアップ）は同梱しないでください。
- 専用サーバーでは、サーバーのファイルが使われ、その結果が mod 入りの全クライアントに送られます。
- クライアントとサーバーには What Hit Me? の同じメジャーバージョン（2.x）が必要です。mod を入れていないプレイヤーは参加できます。

::: tip 翻訳
ルールの名前・ヒント・死亡メッセージとテンプレートの行は、どれも翻訳キーにできます：`lang:mypack.hint.lava`。キーをリソースパック（または pack のアセット読み込みの仕組み）に入れれば、各プレイヤーが自分の言語で読めます。
:::
