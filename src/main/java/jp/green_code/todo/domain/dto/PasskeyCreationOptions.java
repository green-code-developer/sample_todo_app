package jp.green_code.todo.domain.dto;

import java.util.List;

/**
 * 登録用のオプション。JSON にしてブラウザの navigator.credentials.create() へ渡す
 * バイナリの値は base64url で表す
 */
public record PasskeyCreationOptions(
        Rp rp,
        User user,
        String challenge,
        List<PubKeyCredParam> pubKeyCredParams,
        long timeout,
        List<PasskeyDescriptor> excludeCredentials,
        AuthenticatorSelection authenticatorSelection,
        String attestation
) {
    public record Rp(String id, String name) {
    }

    public record User(String id, String name, String displayName) {
    }

    public record PubKeyCredParam(String type, long alg) {
    }

    public record AuthenticatorSelection(String residentKey, String userVerification) {
    }
}
