package jp.green_code.shared.dto;

import java.io.Serializable;

public record Notification(NotificationType type, MessageKey messageKey) implements Serializable {
    public static final String NOTIFICATION = "notification";

    public enum NotificationType {
        NOTIFICATION_SUCCESS, NOTIFICATION_ERROR
    }
}
