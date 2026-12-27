package jp.green_code.todo.presentation.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jp.green_code.todo.domain.service.PasskeyAccountService;
import org.jspecify.annotations.NonNull;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

import static jp.green_code.todo.presentation.security.PasskeySession.currentLogin;

/**
 * ログイン中のアカウントがまだあるかを、リクエストのたびに確かめる
 * あれば Controller で使えるようにリクエストへ入れ、なければログアウトさせて未ログインとして続ける
 * <p>
 * Bean にすると todo の URL にも適用されるので、SecurityConfig の中で作る
 */
public class PasskeyAccountFilter extends OncePerRequestFilter {

    /** PasskeyAccountEntity が入る。未ログインなら入らない */
    public static final String PASSKEY_ACCOUNT = "passkeyAccount";

    private final PasskeyAccountService passkeyAccountService;
    private final PasskeySession passkeySession;

    public PasskeyAccountFilter(PasskeyAccountService passkeyAccountService, PasskeySession passkeySession) {
        this.passkeyAccountService = passkeyAccountService;
        this.passkeySession = passkeySession;
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
        currentLogin().ifPresent(login -> passkeyAccountService.findAccount(login.passkeyAccountId()).ifPresentOrElse(
                account -> request.setAttribute(PASSKEY_ACCOUNT, account),
                () -> passkeySession.logout(request)));
        chain.doFilter(request, response);
    }
}
