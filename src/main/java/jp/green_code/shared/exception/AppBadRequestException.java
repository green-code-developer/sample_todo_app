package jp.green_code.shared.exception;

import jp.green_code.shared.dto.MessageKey;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.ResponseStatus;

import static org.springframework.http.HttpStatus.BAD_REQUEST;

/**
 * 利用者の操作や入力が原因の失敗。400 を返す
 * message はログ用で、画面には出さない。画面の文言を変えたいときは messageKey を渡す
 * 不具合や障害は RuntimeException のまま投げて、500 にする
 */
@ResponseStatus(BAD_REQUEST)
public class AppBadRequestException extends RuntimeException {

    private final @Nullable MessageKey messageKey;

    public AppBadRequestException(String message) {
        super(message);
        this.messageKey = null;
    }

    public AppBadRequestException(String message, Throwable cause) {
        super(message, cause);
        this.messageKey = null;
    }

    public AppBadRequestException(String message, MessageKey messageKey) {
        super(message);
        this.messageKey = messageKey;
    }

    public @Nullable MessageKey getMessageKey() {
        return messageKey;
    }
}
