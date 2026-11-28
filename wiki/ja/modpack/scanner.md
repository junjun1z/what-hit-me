# スキャナーと /whm test

ルールを書くにはダメージ ID が必要です。ここで紹介する道具は、**誰かがそのダメージを受ける前に** ID を一覧にし、死ななくても結果を確認できます。

## ダメージ ID スキャナー {#damage-id-scanner}

| Minecraft | ID の見つけ方 |
|---|---|
| 1.7.10 〜 1.19.3 | キャッシュがないとき（初回起動、mod の構成が変わったとき、`/whm reload`）に、バックグラウンドのスレッドが mod の jar のクラスファイルを読み（クラスは読み込みません）、ダメージソースのコンストラクターに渡される文字列 ID を集めます。サブクラスや、コンストラクター直後のセッター呼び出しも対象です。入れ子の jar は 1 段まで読みます。 |
| 1.19.4 以降 | ゲームのダメージタイプのレジストリのキーをすべて、タグの属性付きで並べます。スキャンは不要です。 |

結果は `config/whathitme/.cache/catalog_cache.json` の `scan` に保存され、次の場所に出ます：

- [パックエディター](/ja/modpack/pack-editor#pickers)のダメージ ID の選択（属性の絞り込み：火・魔法・爆発・飛び道具・防具貫通）
- `/whm search #scanned`
- `/whm test` のタブ補完

パックエディターは、登録されたすべての **mob**（ボス / 敵対 / 中立 / 友好で絞り込み）、すべての mod のすべての**アイテム**（武器 / 防具 / 道具 / 食料 / ブロック）、サーバーにあるすべての**ディメンション**（まだ誰も行っていないものも）も一覧にします。

### カタログのキャッシュ {#catalog-cache}

ダメージタイプ・mob・効果は 1 回だけ調べ、`modid:version` の並べたリストの SHA-256 と一緒に保存します。次に同じ mod で起動したときはキャッシュから読みます。mod の構成が変わるか `/whm reload` で、もう一度調べます。

## `/whm test` {#whm-test}

OP 専用。とどめの一撃を仮に作り、プレイヤーに見えるものを表示します。

```
/whm test <damage_id> [entity_id] [item_id] [dim_id] [--as <player>] [--assume <condition>]...
```

| 引数 | 意味 |
|---|---|
| `damage_id` | ダメージ ID。例：`minecraft:lava`、`mob:minecraft:zombie` |
| `entity_id` | 攻撃者（`-` = なし。`mob:` の ID では ID からエンティティを取る） |
| `item_id` | 攻撃者のメインハンドのアイテム（`-` = なし） |
| `dim_id` | ディメンション（既定：自分のいる場所） |
| `--as <player>` | オンラインのそのプレイヤーの進行度で[ルールの条件](/ja/modpack/conditions)を評価 |
| `--assume <condition>` | 条件を満たしたとみなす（`!cond` = 満たしていないとみなす）。何度でも書ける |

表示する内容：

1. **各項目がどのルールから来たか**。例：`name はルール *@minecraft:wither_skeleton (rules/bosses.json #1) から`。または `ルール: 一致なし`、`ルール: 2 件が一致しましたが、どれもここでは何も設定しません (条件を満たしていません)`
2. 隠した項目、何かを隠す側が使われているときの `強制: ...`（個人の名前・ヒント・テンプレートは使われない）、`ルールにより非表示`
3. 結果の**名前**と**ヒント**
4. 実行される**トリガー**（プレースホルダーを埋め、どのルールから来たかを付けて。**実行はしません**）
5. 使われる**死亡メッセージ**
6. **リスポーン後のチャットの要約**のプレビュー

例：

```
/whm test minecraft:lava
/whm test mob:minecraft:zombie - minecraft:iron_sword
/whm test minecraft:arrow minecraft:skeleton
/whm test twilightforest:lich_bolt twilightforest:lich - twilightforest:twilight_forest
/whm test minecraft:generic --as Steve
/whm test minecraft:generic --as Steve --assume advancement:minecraft:story/mine_diamond --assume !tag:veteran
```

[パックエディター](/ja/modpack/pack-editor#preview)は、ルールの最後に同じテストを表示します（「この攻撃ではこうなります:」）。

::: tip 出す前に確認する
pack ファイルを変えたら毎回：`/whm reload` で警告を読み、変えたキーを `/whm test` で確認します。条件があるなら、`--assume` で「満たす」と「満たさない」の両方を確認してください。
:::

![ウィザースケルトンの /whm test --as Steve：各項目のルールとチャットのプレビュー](/images/ja/whm-test.webp)
