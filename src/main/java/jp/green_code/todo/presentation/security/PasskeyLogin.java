package jp.green_code.todo.presentation.security;

import org.springframework.security.core.AuthenticatedPrincipal;

import java.io.Serializable;
import java.time.OffsetDateTime;

/**
 * セッションに持つログイン情報
 * アカウント名は持たない。アカウントを消したあとも、他のブラウザのセッションは DB に残るため
 *
 * @param passkeyCredentialId このセッションのログインに使ったパスキー
 * @param loggedInAt          このセッションでログインした日時
 */
public record PasskeyLogin(long passkeyAccountId, long passkeyCredentialId, OffsetDateTime loggedInAt) implements AuthenticatedPrincipal, Serializable {

    /** Spring Session が spring_session.principal_name に保存する */
    @Override
    public String getName() {
        return String.valueOf(passkeyAccountId);
    }
}
