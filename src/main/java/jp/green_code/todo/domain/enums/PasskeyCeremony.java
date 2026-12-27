package jp.green_code.todo.domain.enums;

/**
 * チャレンジの用途。value は passkey_challenge.ceremony に入る値
 */
public enum PasskeyCeremony {
    /** 登録と追加 */
    REGISTRATION("registration"),
    /** ログイン */
    AUTHENTICATION("authentication");

    private final String value;

    PasskeyCeremony(String value) {
        this.value = value;
    }

    public String getValue() {
        return value;
    }
}
