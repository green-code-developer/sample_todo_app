package jp.green_code.todo.domain.dto;

import java.util.List;

/**
 * オプションの中で、登録済みのパスキーを指すもの
 */
public record PasskeyDescriptor(String type, String id, List<String> transports) {
}
