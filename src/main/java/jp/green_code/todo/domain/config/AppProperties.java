package jp.green_code.todo.domain.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * アプリ全体の設定
 *
 * @param domain  アプリのドメイン。パスキーの RP ID に使う
 * @param url     アプリの URL。パスキーで許可するオリジンに使う
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(String name, String domain, String url, Passkey passkey) {

    /**
     * パスキーの設定
     *
     * @param retentionDays 最後のログインからアカウントを残す日数
     */
    public record Passkey(int retentionDays) {
    }
}
