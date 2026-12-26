# sample_todo_app

Spring Boot + PostgreSQL + Thymeleaf の Todo アプリ。サンプルとして公開している（https://todo.green-code.jp）。
**主役は todo。** それ以外（パスキーなど）は、このドメインを借りて技術を試す「おまけ」として扱う。

## 文書

- [docs/spec.md](docs/spec.md) — todo の仕様。**todo のことだけを書く。** おまけの内容は混ぜない
- [docs/specs/](docs/specs/) — おまけの spec。1 つにつき 1 フォルダ（雛形: [TEMPLATE.md](docs/specs/TEMPLATE.md)）
- [docs/backlog.md](docs/backlog.md) — まだ固まっていない要望のメモ
- [README.md](README.md) — セットアップと起動の手順

## 進め方

1. spec を先に書く（todo の変更は `docs/spec.md`、おまけは `docs/specs/`）
2. 人間の承認を得てから実装する
3. テストを通す
4. spec を薄くする。コード、DDL、テストを見れば分かることを消し、要件、設計の要点、理由を残す

曖昧な点は推測で実装せず、確認する。

## コマンド

```bash
make docker                          # 開発用 DB の起動
make run                             # 起動。http://localhost:61120
./gradlew build                      # ErrorProne / NullAway とテストを含む
cd spring_jdbc_codegen && ./gen.sh   # Entity / Repository の再生成
```

## 注意

- **文書は backlog も含めてすべて公開される。** 自分用のメモではなく、他の人が読む前提で書く
- コメント・ログ・UI 文言・コミットメッセージは日本語で書く
- `entity/base` と `repository/base` は自動生成。直接編集しない
- DDL は新しいファイルを足す。既存のファイルは書き換えない
