package jp.green_code.todo.domain.dto;

import java.util.List;

/**
 * ログイン用のオプション。JSON にしてブラウザの navigator.credentials.get() へ渡す
 * バイナリの値は base64url で表す
 */
public record PasskeyRequestOptions(
        String rpId,
        String challenge,
        long timeout,
        List<PasskeyDescriptor> allowCredentials,
        String userVerification
) {
}
