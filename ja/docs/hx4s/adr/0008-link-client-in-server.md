# ADR 0008: SSR 用に、実行時だけの依存で client を server にまとめてリンクする

- 状態: 提案（2026-12-30）
- 関連: [ADR 0006](0006-one-way-dependency-and-local-publish.md)、[module-boundaries.md](../module-boundaries.md) 2 章、[build-configuration.md](../../build-configuration.md#client-を-server-にまとめてリンクする)

## 背景

server のコードをブラウザのバンドルに入れないために、server と client を 2 つの sbt プロジェクトに分け、別々にリンクしてきた。SSR は island も描画するので、server のバンドルは両方のリンク成果物を import し、Scala ランタイムが 2 組入る。
分ける必要があるのはブラウザ用のリンクだけである。island は公開されるコードなので、server に含めても漏れるものは無い。

## 決定

- `hx4sLinkClientInServer := true` で、client を server の `Compile` の成果物にリンクする。server は `dependsOn(client % "runtime->compile")` と宣言する
- sbt-scalajs がリンクする `Compile / fullClasspath` には実行時だけの依存が入らないので、プラグインが `Runtime / fullClasspath` に差し替える。コンパイラは `dependencyClasspath` を読むので、server のコードから client を参照できないのは変わらない
- `hx4sCheckDependencies` は、client への直接の依存を求め、コンパイラから見える経路を拒否する。client → server は、どの構成でも禁止のまま
- ブラウザ用のバンドルは、これまでどおり client だけをリンクして作る
- `IslandComponents` は `scalajs:<module>.js` を import せず、注釈の付いた Scala の定義を直接参照する。client がクラスパスにある非公開の configuration `hx4s-islands` でコンパイルし、server のクラスパスには、できたクラスだけを加える
- `hx4s-vite` の `ssrLink: "server"` は、server ビルドで client をリンクしない
- この構成を推奨とし、`examples/minimal` で使う。既存のビルドにはこの依存が無いので、既定は `false` / `"client"` のままにする

## 仮想モジュールを残さない理由

最初の案は、リンクをまとめるだけで、`IslandComponents` の JavaScript の import を残していた。Scala.js のリンカーは `scalajs:<module>.js` が自分の成果物を指すことを知らないので、import が循環しうる。
island のモジュールが共有モジュールを読み込み、その共有モジュールが island を import する形で、Worker は起動時に `TypeError: (intermediate value).initClass is not a function` で失敗した。

循環するかどうかは、island と関係のないコードで変わる。リンカーの `ModuleSplitter.publicModuleDependencies`（1.22.0 で確認）は、すべての公開モジュールを、静的初期化子を持つすべてのクラスに依存させる。静的初期化子は、`@JSExportTopLevel` の `val` / `var` と `@EnableReflectiveInstantiation` に対して作られる。
そのようなクラスが `IslandComponents` に届くと、すべての island からも届く。あるアプリケーションは、次の 2 通りで失敗した。

- テスト用のリンク成果物。munit のテストスイートはリフレクションで生成され、その一部がページを描画する
- ページに届く `@JSExportTopLevel val` を 1 つ足した、本番用のリンク成果物

ビルド時の検査では、循環を報告することしかできない。直接参照なら、リンカーが依存の全体を把握するので、循環を出力しない。同じアプリケーションは、上の 2 通りでも、モジュールの読み込み中に `val` で island を描画する場合でも、起動してテストに通る。

## 代替案

| 代替案 | 採らない理由 |
| --- | --- |
| ブラウザ用も含めて 1 つのリンクにする | server のコードがブラウザ用の成果物に届く |
| 仮想モジュールを残し、循環を検査する | 普通の Scala のコードでビルドが壊れうる |
| client が起動時に登録するレジストリ | 初期化のあとでしか使えず、モジュールの読み込み中に `val` で island を描画すると失敗する |
| `IslandComponents` 用の sbt プロジェクトを分ける | 仕組みは同じだが、アプリケーションごとにプロジェクトの宣言が要る |
| まとめたリンクを既定にする | 既存のビルドが、依存を足すまで失敗する |
