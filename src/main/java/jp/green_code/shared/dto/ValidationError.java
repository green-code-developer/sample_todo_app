package jp.green_code.shared.dto;

import java.io.Serializable;

public record ValidationError(
        String code, MessageKey messageKey
) implements Serializable {
    public ValidationError(MessageKey messageKey) {
        this(messageKey.key(), messageKey);
    }
}
