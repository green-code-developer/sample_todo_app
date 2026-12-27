package jp.green_code.todo.domain.service;

import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import static java.time.format.DateTimeFormatter.ofPattern;

/**
 * ニックネームの初期値（例：パンダ1220）
 * 登録し直したときに、端末に残った古いパスキーと見分けられるように、毎回違う名前にする
 */
public class PasskeyNicknameSuggester {

    private static final List<String> ANIMALS = List.of(
            "アルパカ", "イルカ", "ウサギ", "カピバラ", "カワウソ", "カンガルー", "キリン", "コアラ",
            "シマエナガ", "ハムスター", "ハリネズミ", "パンダ", "フクロウ", "ペンギン", "ラッコ", "レッサーパンダ"
    );

    private PasskeyNicknameSuggester() {
    }

    public static String suggest(LocalDate today) {
        return ANIMALS.get(ThreadLocalRandom.current().nextInt(ANIMALS.size())) + ofPattern("MMdd").format(today);
    }
}
