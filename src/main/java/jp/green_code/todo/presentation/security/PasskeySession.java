package jp.green_code.todo.presentation.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jp.green_code.todo.domain.service.PasskeyAccountService.PendingRegistration;
import org.jspecify.annotations.Nullable;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationToken;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/**
 * パスキーで使うセッションの読み書き
 */
@Component
public class PasskeySession {

    private static final String PENDING_REGISTRATION = "passkeyPendingRegistration";
    /** チャレンジの ID を入れる属性。用途が混ざらないように分ける */
    public static final String ADD_CHALLENGE_ID = "passkeyAddChallengeId";
    public static final String AUTHENTICATION_CHALLENGE_ID = "passkeyAuthenticationChallengeId";

    private final SecurityContextRepository securityContextRepository = new HttpSessionSecurityContextRepository();

    /**
     * ログイン状態にする
     * セッションは作り直す。ログイン前のセッション ID を使い続けると、その ID を知る他人に乗っ取られるため
     */
    public void login(HttpServletRequest request, HttpServletResponse response, long passkeyAccountId, OffsetDateTime loggedInAt) {
        logout(request);
        var login = new PasskeyLogin(passkeyAccountId, loggedInAt);
        var context = SecurityContextHolder.createEmptyContext();
        // パスキーの検証は済んでいるので、認証済みとして入れる
        context.setAuthentication(new PreAuthenticatedAuthenticationToken(login, null, List.of()));
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, request, response);
    }

    public void logout(HttpServletRequest request) {
        var session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();
    }

    public static Optional<PasskeyLogin> currentLogin() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getPrincipal() instanceof PasskeyLogin login ? Optional.of(login) : Optional.empty();
    }

    /** 登録用に前に発行したチャレンジ */
    public @Nullable Long registrationChallengeId(HttpSession session) {
        return session.getAttribute(PENDING_REGISTRATION) instanceof PendingRegistration pending ? pending.passkeyChallengeId() : null;
    }

    public void setPendingRegistration(HttpSession session, PendingRegistration pending) {
        session.setAttribute(PENDING_REGISTRATION, pending);
    }

    public Optional<PendingRegistration> takePendingRegistration(HttpSession session) {
        var value = session.getAttribute(PENDING_REGISTRATION);
        session.removeAttribute(PENDING_REGISTRATION);
        return value instanceof PendingRegistration pending ? Optional.of(pending) : Optional.empty();
    }

    /** 追加用またはログイン用に前に発行したチャレンジ */
    public @Nullable Long challengeId(HttpSession session, String attribute) {
        return session.getAttribute(attribute) instanceof Long id ? id : null;
    }

    public void setChallengeId(HttpSession session, String attribute, long passkeyChallengeId) {
        session.setAttribute(attribute, passkeyChallengeId);
    }

    public Optional<Long> takeChallengeId(HttpSession session, String attribute) {
        var id = challengeId(session, attribute);
        session.removeAttribute(attribute);
        return Optional.ofNullable(id);
    }
}
