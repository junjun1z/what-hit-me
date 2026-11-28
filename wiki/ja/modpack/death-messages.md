# 死亡メッセージ

選んだ死亡について、バニラの死亡メッセージ（「Steve was slain by Zombie」）を独自の文章に置き換えます。[ルール](/ja/modpack/rules)の動作 `deathMessage` です。死亡メッセージを設定するルールがない死亡は、バニラのメッセージのままです。

## 書き方 {#writing-them}

```json
{
  "rules": [
    { "match": "mekanism:acid", "then": { "deathMessage": "{player}は酸に溶けた" } },
    { "match": "*@twilightforest:lich", "if": ["advancement:twilightforest:progress_lich"],
      "then": { "deathMessage": "{player}はリッチに出し抜かれた" },
      "else": { "deathMessage": "{player}は闇の中で何かに出会った" } },
    { "match": "minecraft:lava @dim:minecraft:the_nether", "then": { "deathMessage": "&c{player}はネザーの一部になった" } }
  ]
}
```

- この死亡について `deathMessage` を設定する**上から最初のルール**が勝ちます（[優先順位](/ja/modpack/rules#priority)）。条件があれば、満たすときと満たさないときで別のメッセージにできます。
- **値**は 1 行の[テンプレート](/ja/modpack/templates)です：すべてのテンプレート変数、`{変数|代わりの文字}`、`&` の色、`lang:` キーが使えます。
- `lang:` キー：Forge / NeoForge では mod 入りの各クライアントがキーを翻訳します（その人の言語とリソースパック）。Fabric 1.19.4 以降ではサーバーがキーを翻訳として送るので、キーを持つクライアント（リソースパックや mod）は What Hit Me? がなくても自分の言語の文章を見られます。キーを持たないクライアントにはサーバーが知っている英語の文章が、サーバーも知らないキーならキーそのものが表示されます。それより古い Fabric ではサーバーの英語の文章を送ります。翻訳文ではバニラの死亡メッセージと同じく `%1$s`（プレイヤー）、`%2$s`（攻撃者）、`%3$s`（ダメージ名）を使ってください。`{変数}` が埋まるのは What Hit Me? 自身が文章を組み立てる場所だけです。

よく使う変数：`{player}`、`{name}`、`{attacker_name}`、`{weapon}`、`{damage_name}`、`{dimension}`、`{death_message}`（バニラの文章）。

```json
"mob:minecraft:zombie @item:*sword*": "{player}は{weapon|刃物}を持った{attacker_name}に斬られた"
```

## 対応表 {#support-matrix}

![カスタム死亡メッセージ。死亡画面とチャットの両方に出る（Fabric 1.21.1）](/images/ja/death-message.webp)

| サーバー | mod ありのプレイヤー | mod なしのプレイヤー | 死亡画面 | サーバーのログ |
|---|---|---|---|---|
| **Fabric**（全バージョン） | カスタム | カスタム | カスタム | カスタム |
| **Forge / NeoForge**（全バージョン） | カスタム（クライアントがバニラのチャット行を置き換え） | **バニラのまま** | カスタム（Forge 1.7.10 は死亡画面にメッセージが出ない） | `[What Hit Me?] Death message: ...` の行 |

違いがある理由：Fabric ではゲームが死亡メッセージを作る場所で mod が書き換えられるので、全員に届きます。Forge と NeoForge にはそのためのイベントがないため、サーバーがカスタムの文章を mod 入りのクライアントに送り、クライアントが該当するチャット行と死亡画面の文章を置き換えます。mod なしのプレイヤーにはバニラのメッセージが見えます。

::: warning Forge / NeoForge のサーバー
バニラのメッセージを**誰にも**見せたくない場合（たとえばルールで倒した相手を隠しているとき）は、[`requireClientMod`](/ja/modpack/require-client-mod) をオンにしてください。オンにしないと、サーバーは起動時と `/whm reload` 時に警告をログに出します。
:::

死亡のまとめ（`/whm last`、パネル）には、プレイヤーが実際に見たメッセージが引用されます。

## 隠した死亡メッセージ {#hidden-death-messages}

ルールが `death_message` を隠し、`deathMessage` を設定するルールがない場合は、中立的な組み込みのメッセージを使います。

| 倒した相手 | メッセージ |
|---|---|
| エンティティ | `{player} was killed by {name}` —— `{name}` はルールの名前（例：`???`） |
| エンティティなし | `{player} died` |

これらは mod 入りのプレイヤーには翻訳されて表示されます（10 言語）。Fabric では 1.19.4 以降、英語を予備にした翻訳として送られ、それより古い Fabric では英語です。mod なしのプレイヤーには英語で表示されます。

ルールが設定した `deathMessage` は、常に組み込みの隠しメッセージより優先されます。

## 確認 {#testing}

```
/whm test mekanism:acid
/whm test minecraft:generic twilightforest:lich --as Steve
```

`/whm test` とパックエディターの[プレビュー](/ja/modpack/rules#preview)で、使われる死亡メッセージとそのルールを確認できます。
