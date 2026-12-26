package jp.green_code.todo.presentation.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jp.green_code.shared.component.LogFormatter;
import jp.green_code.shared.component.MessageComponent;
import jp.green_code.shared.dto.MessageKey;
import jp.green_code.shared.dto.Notification;
import jp.green_code.shared.exception.AppBadRequestException;
import jp.green_code.todo.domain.entity.PasskeyAccountEntity;
import jp.green_code.todo.domain.service.PasskeyAccountService.LoginResult;
import jp.green_code.todo.domain.service.PasskeyAccountService;
import jp.green_code.todo.presentation.security.PasskeyLogin;
import jp.green_code.todo.presentation.security.PasskeySession;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.function.Supplier;

import static java.util.Objects.requireNonNull;
import static java.util.Objects.requireNonNullElse;
import static jp.green_code.shared.dto.Notification.NOTIFICATION;
import static jp.green_code.shared.dto.Notification.NotificationType.NOTIFICATION_SUCCESS;
import static jp.green_code.shared.util.ThreadLocalUtil.callerMethodName;
import static jp.green_code.todo.presentation.controller.PasskeyController.INDEX_PATH;
import static jp.green_code.todo.presentation.security.PasskeyAccountFilter.PASSKEY_ACCOUNT;
import static jp.green_code.todo.presentation.security.PasskeySession.ADD_CHALLENGE_ID;
import static jp.green_code.todo.presentation.security.PasskeySession.AUTHENTICATION_CHALLENGE_ID;
import static org.slf4j.LoggerFactory.getLogger;
import static org.springframework.web.servlet.support.RequestContextUtils.getOutputFlashMap;
import static org.springframework.web.servlet.support.RequestContextUtils.saveOutputFlashMap;

/**
 * ブラウザの JavaScript から呼ぶ、登録、パスキーの追加、ログインの API
 * ここでは、リクエスト・セッション・応答のやり取りだけを行う。処理の順番は PasskeyAccountService に書く
 * ログインの状態が合っているかは、SecurityConfig で検査する
 * <p>
 * いずれも「オプションの発行」→「ブラウザが認証器を呼ぶ」→「応答の検証」の順に進む
 */
@RestController
@RequestMapping(INDEX_PATH)
public class PasskeyApiController {

    private final PasskeyAccountService passkeyAccountService;
    private final PasskeySession passkeySession;
    private final MessageComponent messageComponent;
    private final LogFormatter logFormatter;
    private final Logger log = getLogger(this.getClass());

    public PasskeyApiController(PasskeyAccountService passkeyAccountService, PasskeySession passkeySession, MessageComponent messageComponent, LogFormatter logFormatter) {
        this.passkeyAccountService = passkeyAccountService;
        this.passkeySession = passkeySession;
        this.messageComponent = messageComponent;
        this.logFormatter = logFormatter;
    }

    public record RegistrationOptionsRequest(@Nullable String name) {
    }

    /** 登録用オプションの発行 */
    @PostMapping("/guest/registration/options")
    public ResponseEntity<Object> registrationOptions(HttpSession session, @RequestBody RegistrationOptionsRequest body) {
        return respond("notification.registration-failed", () -> {
            var previousId = passkeySession.registrationChallengeId(session);
            var issued = passkeyAccountService.issueRegistrationOptions(previousId, body.name());
            passkeySession.setPendingRegistration(session, issued.pending());
            return ResponseEntity.ok(issued.options());
        });
    }

    /** 登録の検証と保存 */
    @PostMapping("/guest/registration")
    public ResponseEntity<Object> registration(HttpServletRequest request, HttpServletResponse response, HttpSession session, @RequestBody String responseJson) {
        return respond("notification.registration-failed", () -> {
            var pending = passkeySession.takePendingRegistration(session).orElseThrow(() -> new AppBadRequestException("登録の途中の情報がセッションにない"));
            var result = passkeyAccountService.signUp(pending, responseJson);
            login(request, response, result);
            return success(request, response, "notification.complete-signup");
        });
    }

    /** パスキーの追加用オプションの発行 */
    @PostMapping("/member/add/options")
    public ResponseEntity<Object> addOptions(HttpSession session, @RequestAttribute(PASSKEY_ACCOUNT) PasskeyAccountEntity account) {
        var previousId = passkeySession.challengeId(session, ADD_CHALLENGE_ID);
        var issued = passkeyAccountService.issueAddOptions(previousId, account);
        passkeySession.setChallengeId(session, ADD_CHALLENGE_ID, issued.passkeyChallengeId());
        return ResponseEntity.ok(issued.options());
    }

    /** パスキーの追加の検証と保存 */
    @PostMapping("/member/add")
    public ResponseEntity<Object> add(HttpServletRequest request, HttpServletResponse response, HttpSession session, @RequestAttribute(PASSKEY_ACCOUNT) PasskeyAccountEntity account, @RequestBody String responseJson) {
        return respond("notification.registration-failed", () -> {
            var passkeyChallengeId = takeChallengeId(session, ADD_CHALLENGE_ID);
            var passkeyAccountId = requireNonNull(account.getPasskeyAccountId());
            passkeyAccountService.addCredential(passkeyAccountId, passkeyChallengeId, responseJson);
            return success(request, response, "notification.complete-passkey-add");
        });
    }

    /** ログイン用オプションの発行 */
    @PostMapping("/guest/authentication/options")
    public ResponseEntity<Object> authenticationOptions(HttpSession session) {
        var previousId = passkeySession.challengeId(session, AUTHENTICATION_CHALLENGE_ID);
        var issued = passkeyAccountService.issueAuthenticationOptions(previousId);
        passkeySession.setChallengeId(session, AUTHENTICATION_CHALLENGE_ID, issued.passkeyChallengeId());
        return ResponseEntity.ok(issued.options());
    }

    /** ログインの検証 */
    @PostMapping("/guest/authentication")
    public ResponseEntity<Object> authentication(HttpServletRequest request, HttpServletResponse response, HttpSession session, @RequestBody String responseJson) {
        return respond("notification.login-failed", () -> {
            var passkeyChallengeId = takeChallengeId(session, AUTHENTICATION_CHALLENGE_ID);
            var result = passkeyAccountService.login(passkeyChallengeId, responseJson);
            login(request, response, result);
            return success(request, response, "notification.complete-login");
        });
    }

    /**
     * 処理を実行する。AppBadRequestException で失敗したら、ログを出して 400 を返す
     * 画面に出すメッセージは、例外が持つものを先に使い、なければ failedMessageKey を使う
     */
    private ResponseEntity<Object> respond(String failedMessageKey, Supplier<ResponseEntity<Object>> action) {
        try {
            return action.get();
        } catch (AppBadRequestException e) {
            log.warn(logFormatter.error(callerMethodName(), e.toString()));
            var messageKey = requireNonNullElse(e.getMessageKey(), new MessageKey(failedMessageKey));
            return failure(messageKey);
        }
    }

    private long takeChallengeId(HttpSession session, String attribute) {
        return passkeySession.takeChallengeId(session, attribute).orElseThrow(() -> new AppBadRequestException("チャレンジの ID がセッションにない"));
    }

    private void login(HttpServletRequest request, HttpServletResponse response, LoginResult result) {
        var account = result.account();
        var passkeyAccountId = requireNonNull(account.getPasskeyAccountId());
        var loggedInAt = requireNonNull(account.getLastLoginAt());
        var login = new PasskeyLogin(passkeyAccountId, result.passkeyCredentialId(), loggedInAt);
        passkeySession.login(request, response, login);
    }

    /** 案内画面を開き直させ、そこで通知メッセージを出す */
    private static ResponseEntity<Object> success(HttpServletRequest request, HttpServletResponse response, String messageKey) {
        getOutputFlashMap(request).put(NOTIFICATION, new Notification(NOTIFICATION_SUCCESS, new MessageKey(messageKey)));
        saveOutputFlashMap(INDEX_PATH, request, response);
        return ResponseEntity.ok(Map.of("redirectUrl", INDEX_PATH));
    }

    private ResponseEntity<Object> failure(MessageKey messageKey) {
        return ResponseEntity.badRequest().body(Map.of("message", messageComponent.getMessage(messageKey)));
    }
}
