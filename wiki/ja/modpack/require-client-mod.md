# バージョンと requireClientMod

## バージョンのルール {#version-rule}

What Hit Me? は**同じメジャーバージョン**どうしでだけ一緒に動きます。この確認は常に有効です：

- **1.x のクライアント**が 2.0 のサーバーに入ると切断されます：「このサーバーは What Hit Me? 2.0 を使っています。クライアントの What Hit Me? を 2.0 に更新して再接続してください（外して参加することもできます）。」
- **2.0 のクライアント**は 1.x のサーバーから抜けます：「このサーバーは古い What Hit Me? (1.x) を使っています。ここで遊ぶにはクライアントも What Hit Me? 1.x にするか、Mod を外してください。」
- mod を**入れていない**クライアントは、`requireClientMod` がオンでない限り 2.0 のサーバーに入れます（サーバーだけのモード）。

![2.0 のサーバーが 1.x のクライアントに出すメッセージ](/images/ja/version-kick.webp)

## requireClientMod {#requireclientmod}

クライアントに What Hit Me? 2.x が**ない**プレイヤーを断るサーバーの設定です。

```
# whathitme-common.cfg、カテゴリ tracking
B:requireClientMod=true
```

パックの設定（`"settings": { "requireClientMod": { "value": true, "locked": true } }`、[設定タブ](/ja/modpack/settings)の「記録」グループ）でも、ゲーム内（OP）で `/whm config requireClientMod true`（mod を入れたクライアントからは `/whm server config requireClientMod true`）でも設定できます。既定は `false` です。

### プレイヤーに見えるもの {#what-players-see}

![mod を入れていないプレイヤーに見えるもの](/images/ja/require-client-mod.webp)

mod を入れていないプレイヤーは次のメッセージで切断されます：

> このサーバーに入るにはクライアントに What Hit Me? 2.0 以降が必要です。導入してから再接続してください。

### 仕組み {#how-it-works}

すべてのローダーとバージョンで、サーバーはプレイヤーの参加から最大 **5 秒**、クライアントの hello パケットを待ちます。送ってこなかったクライアントは上のメッセージで切断されます。参加ごとにタイマーが 1 つだけで、tick の処理はありません。サーバーログには `[What Hit Me?] <名前> has no What Hit Me? (requireClientMod): disconnected` と出ます。

### 使いどころ {#when-to-use-it}

- [ルール](/ja/modpack/rules)が、**バニラの死亡メッセージ**から分かってしまうもの（攻撃者など）を隠していて、サーバーが **Forge か NeoForge**。
- Forge / NeoForge でルールが[死亡メッセージ](/ja/modpack/death-messages)を設定していて、全員に見せたい。
- どうせパックに mod が入っているので、全員にすべての機能（パネル、翻訳）を使ってほしい。

**Fabric** のサーバーは全員の死亡メッセージを置き換えるので、この設定が必要なのは最後の理由のときだけです。

## 死亡メッセージの警告 {#the-death-message-warning}

Forge か NeoForge のサーバーは、次のとき起動時と `/whm reload` で警告をログに出します（`/whm reload` の出力にも出ます）：

- ルールが `death_message` を隠しているか `deathMessage` を設定していて、**かつ**
- `requireClientMod` が `false`。

```
On Forge 1.20.1, players without What Hit Me? still see the vanilla death message; set requireClientMod=true to hide it from everyone.
```

Fabric では表示されません。
