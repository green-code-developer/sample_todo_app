package jp.green_code.todo.presentation.config;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jp.green_code.todo.domain.service.PasskeyAccountService;
import jp.green_code.todo.presentation.security.PasskeyAccountFilter;
import jp.green_code.todo.presentation.security.PasskeySession;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.RequestCacheConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;

import java.io.IOException;

import static jp.green_code.todo.presentation.controller.PasskeyController.STALE_PATH;

/**
 * Spring Security 設定
 *
 * SecurityFilterChain は URL ごとの設定のまとまりで、ここでは 2 つに分けている
 * 1 つのリクエストに使われるのは、@Order の順に見て最初に URL が合った 1 つだけ。2 つの設定が混ざることはない
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final String CONTENT_SECURITY_POLICY = "default-src 'self'";

    /** /passkey 以下の設定。ログインの状態を検査する */
    @Bean
    @Order(1)
    public SecurityFilterChain passkeyFilterChain(HttpSecurity http, PasskeyAccountService passkeyAccountService, PasskeySession passkeySession) throws Exception {
        http.securityMatcher("/passkey/**");
        applyCommon(http);

        // 呼べる状態を URL で決める。画面とサーバーでログインの状態が違うときは、エラーになる
        http.authorizeHttpRequests(authorize -> authorize
            .requestMatchers("/passkey/guest/**").anonymous()      // 未ログインのみ
            .requestMatchers("/passkey/member/**").authenticated() // ログイン中のみ
            .anyRequest().permitAll());                            // いつでも

        // 上の検査や CSRF の検査で断ったときの応答。理由は分けず、画面が古いことだけを伝える
        //   authenticationEntryPoint：未ログインで断ったとき
        //   accessDeniedHandler：それ以外で断ったとき
        http.exceptionHandling(handling -> handling
            .authenticationEntryPoint((request, response, e) -> showStalePage(request, response))
            .accessDeniedHandler((request, response, e) -> showStalePage(request, response)));
        // ログイン後に元の URL へ戻す機能は使わない
        http.requestCache(RequestCacheConfigurer::disable);

        // アカウントが消えていてもログアウトだけは行えるように、CSRF の検査のあとに置く
        http.addFilterAfter(new PasskeyAccountFilter(passkeyAccountService, passkeySession), CsrfFilter.class);

        return http.build();
    }

    /** それ以外（todo）の設定。デモアプリではユーザ認証を行わない */
    @Bean
    @Order(2)
    public SecurityFilterChain todoFilterChain(HttpSecurity http) throws Exception {
        http.securityMatcher("/**");
        applyCommon(http);
        http.authorizeHttpRequests(authorize -> authorize.anyRequest().permitAll());
        return http.build();
    }

    /** 両方に共通の設定 */
    private static void applyCommon(HttpSecurity http) throws Exception {
        // CSP 有効化
        http.headers(headers -> headers.contentSecurityPolicy(
            config -> config.policyDirectives(CONTENT_SECURITY_POLICY)));
        // csrf 有効化
        http.csrf(csrf -> csrf.csrfTokenRepository(new HttpSessionCsrfTokenRepository()));
    }

    /** ログイン画面へリダイレクトせず、403 と、画面が古いことを伝える画面を返す */
    private static void showStalePage(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        request.getRequestDispatcher(STALE_PATH).forward(request, response);
    }
}
