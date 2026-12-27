package jp.green_code.todo.presentation.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.session.jdbc.PostgreSqlJdbcIndexedSessionRepositoryCustomizer;

/**
 * Spring Session 設定
 */
@Configuration
public class SessionConfig {

    /**
     * セッションの値を追加する SQL を upsert（ON CONFLICT DO UPDATE）に変える
     * 初期設定の INSERT では、同じブラウザから同時にリクエストが届くと、主キーの重複で片方が 500 になる
     */
    @Bean
    public PostgreSqlJdbcIndexedSessionRepositoryCustomizer sessionRepositoryCustomizer() {
        return new PostgreSqlJdbcIndexedSessionRepositoryCustomizer();
    }
}
