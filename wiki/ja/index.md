---
layout: home

hero:
  name: What Hit Me?
  text: 何にやられたのか、ひと目でわかる。
  tagline: Forge・Fabric・NeoForge（1.7.10 - 26.3）対応の Minecraft mod。死因をわかりやすい言葉で説明します。どんな modpack でも動き、必須の前提 mod はありません。
  image:
    src: /images/icon_128.png
    alt: What Hit Me? のアイコン
  actions:
    - theme: brand
      text: はじめる
      link: /ja/guide/getting-started
    - theme: alt
      text: プレイヤー向けガイド
      link: /ja/player/death-screen
    - theme: alt
      text: Modpack 制作者向け
      link: /ja/modpack/

features:
  - title: 死亡画面のまとめ
    details: とどめの一撃、攻撃してきた相手とその mod、直前 30 秒間の全ダメージ、防具で軽減する前と後のダメージ、対策のヒント。各行にマウスを乗せると詳細が出ます。
    link: /ja/player/death-screen
  - title: クライアントだけでも、サーバーだけでも
    details: サーバーだけ、クライアントだけ、両方。どの組み合わせでも動き、各プレイヤーにはそのクライアントで使える一番よいモードが選ばれます。
    link: /ja/guide/multiplayer
  - title: Modpack のためのルール
    details: "1 種類のエントリだけ：マッチキー、任意の条件、満たすとき / 満たさないときの動作（名前・ヒント・死亡メッセージ・コマンド・非表示・隠す）。項目ごとに上から最初のルールが勝ちます。"
    link: /ja/modpack/rules
  - title: 進行度で解放
    details: ボスのクエストを終えるまで ??? と表示したり、防具の詳細やコマンドをクエスト・ステージ・進捗・スコア・スクリプトで解放したりできます。
    link: /ja/modpack/settings
  - title: 設定とロックを 1 か所に
    details: すべての設定について、パックの値とロックを同じ行に。グループ分けされ、コマンドと個人機能のロック、オフにできるテンプレート変数もあります。
    link: /ja/modpack/settings
  - title: ゲーム内パックエディター
    details: 1 列 / 2 列のルールとライブプレビュー、ダメージ ID・mob・アイテム・ディメンションを絞り込める選択、テンプレートタブと設定タブ。サーバーが保存し、バックアップと元に戻す機能付き。
    link: /ja/modpack/pack-editor
  - title: テンプレートと死亡メッセージ
    details: すべての表示をテンプレートで書き換え、ライブプレビューで編集でき、ルールごとにバニラの死亡メッセージも置き換えられます。
    link: /ja/modpack/templates
  - title: スクリプトとクエスト mod
    details: KubeJS・CraftTweaker・MineTweaker でルール・設定・条件・変数を追加。FTB Quests・Better Questing・Heracles・Game Stages の進行度を直接読み取ります。どれも任意です。
    link: /ja/guide/integrations
  - title: 軽くて安全
    details: 記録するのはプレイヤーだけ。サーバーの tick 処理なし、通信は死亡時と要求時だけ。他 mod の壊れたデータでもクラッシュしないよう、すべての処理を保護しています。
    link: /ja/guide/
---

<div class="vp-doc" style="max-width: 960px; margin: 48px auto 0; padding: 0 24px;">

## 実際の動き

![What Hit Me? の動作：死亡画面のまとめ、詳細表示、リスポーン後のチャット要約](/images/hero.gif)

## どこから読む？

| あなたは… | おすすめのページ |
|---|---|
| プレイヤー | [死亡画面のパネル](/ja/player/death-screen)、[チャットの要約と通知](/ja/player/chat)、[コマンド一覧](/ja/reference/commands) |
| サーバー管理者 | [インストール](/ja/guide/getting-started)、[クライアント・サーバーの組み合わせ](/ja/guide/multiplayer)、[設定ファイル](/ja/reference/configuration) |
| Modpack 制作者 | [概要](/ja/modpack/)、[pack フォルダー](/ja/modpack/pack-folder)、[レシピ集](/ja/cookbook) |

**ダウンロード：** [Modrinth](https://modrinth.com/mod/what-hit-me) · [CurseForge](https://www.curseforge.com/minecraft/mc-mods/what-hit-me) · [GitHub Releases](https://github.com/junjun1z/what-hit-me/releases)

::: tip バージョンについて
この Wiki は **What Hit Me? 2.0** の内容です。クライアントとサーバーは同じメジャーバージョン（2.x どうし）でだけ一緒に動きます。mod を入れていないプレイヤーは参加できます。[クライアント・サーバーの組み合わせ](/ja/guide/multiplayer#version-rule)を参照してください。
:::

</div>
