# テンプレートエディター

[テンプレート](/ja/modpack/templates)を**プレビューを見ながら**書けるゲーム内の画面です。対応しているすべてのバージョンとローダーで動き、クライアントに mod が必要です。

![テンプレートエディター](/images/ja/template-editor.webp)

![summary テンプレートを入力しているところ。プレビューは 1 文字ごとに更新され、変数はクリックで入る](/images/ja/template-editor.gif)

## 開き方

- `/whm template`
- [設定画面](/ja/player/settings)の **Templates...** ボタン（Forge / NeoForge の Mods 一覧や Mod Menu からも）

## 手順

1. 上のタブで**出力を選びます**：Hover、Line、Summary、Alert、Copy。チート有効のシングルプレイでは **Death msgs** もあります。
2. **行を編集します。** テンプレートの 1 行が 1 つの入力欄です。
   - `+ Line` で行を追加、`↑` / `↓` で移動、`✕` で削除します。
   - カーソル移動、範囲選択、Ctrl+A / C / V / X、Home / End、Backspace / Delete など、普通の文字入力の操作が使えます。
3. 右の一覧から**変数を挿入します。** 変数をクリックするとカーソルの位置に入ります。マウスを乗せると（または選ぶと）、下に 1 行の説明が出ます。変数は Damage、Damage type、Attacker、Context、Other、Script（サーバーの[スクリプト](/ja/modpack/scripts)が登録した変数。登録時の説明付き）に分かれています。
4. 行の下の**プレビューを見ます。** 実際の表示と同じ処理で描かれます：Hover はツールチップ、Line はパネルの 1 行、Summary と Alert はチャットの行、Copy は文字だけの枠です。入力するたびに更新されます。
5. **Sample death** / **Latest death** で**プレビューのデータを切り替えます**：自分の最新の死亡か、組み込みのサンプルの死亡です。
6. **保存します。**

不明な変数は入力欄で赤く表示されるので、打ち間違いにすぐ気づけます。

## ボタン

| ボタン | 動作 | 使えるとき |
|---|---|---|
| **Save** | 個人用テンプレート（`whathitme-client-templates.json`）に保存 | 出力がロックされていないとき |
| **Save to pack** | `config/whathitme/pack/templates/<output>.json` に書き込む | チート有効のシングルプレイ |
| **Reset** | この出力の個人用テンプレートを削除 | 出力がロックされていないとき |
| **Sample death** / **Latest death** | プレビューのデータを切り替え | 常に |
| **Close** | エディターを閉じる | 常に |

[パックエディターのテンプレートタブ](/ja/modpack/pack-editor#templates-tab)（**編集...**）から開くと、その出力のパック既定を編集します。ボタンは **Done**（パック既定を保存）、**Sample death** / **Latest death**、**Cancel** です。

入力欄の下の行には、表示中のテンプレートの出どころが出ます：*Your personal template*（個人用）、*Modpack template*（pack）、*Built-in output (editing starts from an example)*（組み込み。例から編集を始めます）。

## ロックされた出力

pack が[出力をロック](/ja/modpack/settings#templates)している場合、エディターは pack のテンプレートを**読み取り専用**で表示し、*Locked by the modpack (read-only)* と出ます。Save と Reset は使えません。

![テンプレートエディターでロックされた出力](/images/ja/template-editor-locked.webp)

このスクリーンショットでは書式の例も見られます：代わりの文字（`{mob_name|不明}`、`{attacker_owner|なし}`）、小数の桁数（`{damage:2}`）、`mob_` の別名（`{mob_name}`）。

## 長い行とオフにした変数 {#long-lines}

どの行も、文章に合わせて高くなる折り返しの欄なので、長い行も読めます。上下キーは、まず折り返した行の中を移動し、次の行に移ります。pack が[オフにした](/ja/modpack/settings#templates)変数は変数の一覧で灰色になり、それを使う行には「Modパックによりオフ (空になります)」と出ます。

## プレビューとルール {#rules-in-the-preview}

最新の死亡が[ルール](/ja/modpack/rules)で変わっている場合、プレビューにそう表示されます（例：`進行ルール: enforce, attacker, ...`）。ルールは[パックエディター](/ja/modpack/pack-editor)で編集し、そのプレビューか [`/whm test --as / --assume`](/ja/modpack/scanner#whm-test) で確認します。

::: tip modpack 制作者のおすすめの流れ
チート有効のシングルプレイのテストワールドでテンプレートを作り、**Save to pack** で保存して、`config/whathitme/pack/templates/` を pack にコピーします。
:::
