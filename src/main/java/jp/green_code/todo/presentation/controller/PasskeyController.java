package jp.green_code.todo.presentation.controller;

import jakarta.servlet.http.HttpServletRequest;
import jp.green_code.shared.dto.MessageKey;
import jp.green_code.shared.dto.Notification.NotificationType;
import jp.green_code.shared.dto.Notification;
import jp.green_code.todo.domain.config.AppProperties;
import jp.green_code.todo.domain.entity.PasskeyAccountEntity;
import jp.green_code.todo.domain.entity.PasskeyCredentialEntity;
import jp.green_code.todo.domain.service.PasskeyAccountService;
import jp.green_code.todo.domain.service.PasskeyAuthenticatorNames;
import jp.green_code.todo.domain.service.PasskeyNicknameSuggester;
import jp.green_code.todo.presentation.security.PasskeyLogin;
import jp.green_code.todo.presentation.security.PasskeySession;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.UUID;

import static java.time.format.DateTimeFormatter.ofPattern;
import static java.util.Objects.requireNonNull;
import static jp.green_code.shared.component.DateComponent.FORMAT_YMD;
import static jp.green_code.shared.component.DateComponent.FORMAT_YMD_HM;
import static jp.green_code.shared.dto.Notification.NOTIFICATION;
import static jp.green_code.shared.dto.Notification.NotificationType.NOTIFICATION_ERROR;
import static jp.green_code.shared.dto.Notification.NotificationType.NOTIFICATION_SUCCESS;
import static jp.green_code.todo.presentation.security.PasskeyAccountFilter.PASSKEY_ACCOUNT;
import static jp.green_code.todo.presentation.security.PasskeySession.currentLogin;
import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.NOT_FOUND;

/**
 * パスキーの画面と、ログアウト・削除
 */
@Controller
@RequestMapping(PasskeyController.INDEX_PATH)
public class PasskeyController {

    public static final String INDEX_PATH = "/passkey";
    public static final String STALE_PATH = INDEX_PATH + "/stale";

    private final PasskeyAccountService passkeyAccountService;
    private final PasskeySession passkeySession;
    private final AppProperties appProperties;
    private final ZoneId zoneId;

    public PasskeyController(PasskeyAccountService passkeyAccountService, PasskeySession passkeySession, AppProperties appProperties, ZoneId zoneId) {
        this.passkeyAccountService = passkeyAccountService;
        this.passkeySession = passkeySession;
        this.appProperties = appProperties;
        this.zoneId = zoneId;
    }

    /** 案内画面。未ログインなら登録とログイン、ログイン中ならアカウントの情報とパスキーの一覧を出す */
    @GetMapping
    public ModelAndView index(@RequestAttribute(name = PASSKEY_ACCOUNT, required = false) @Nullable PasskeyAccountEntity account) {
        var mav = new ModelAndView("passkey/index");
        mav.addObject("account", account);
        mav.addObject("retentionDays", appProperties.passkey().retentionDays());
        if (account == null) {
            mav.addObject("suggestedName", PasskeyNicknameSuggester.suggest(LocalDate.now(zoneId)));
        } else {
            var login = currentLogin().orElseThrow();
            var credentials = passkeyAccountService.findCredentials(requireNonNull(account.getPasskeyAccountId()));
            var expiresAt = requireNonNull(account.getLastLoginAt()).plusDays(appProperties.passkey().retentionDays());
            mav.addObject("loggedInAt", format(login.loggedInAt(), FORMAT_YMD_HM));
            mav.addObject("expiresOn", format(expiresAt, FORMAT_YMD));
            mav.addObject("credentials", credentials.stream().map(c -> toRow(c, login)).toList());
        }
        return mav;
    }

    /**
     * パスキーの一覧の 1 件
     *
     * @param usedForLogin 今回のログインに使ったパスキーなら true
     */
    public record CredentialRow(long passkeyCredentialId, boolean usedForLogin, String createdAt, String lastUsedAt, boolean backupEligible, boolean backupState, String transports, UUID aaguid, String authenticatorName) {
    }

    private CredentialRow toRow(PasskeyCredentialEntity entity, PasskeyLogin login) {
        long passkeyCredentialId = requireNonNull(entity.getPasskeyCredentialId());
        return new CredentialRow(
                passkeyCredentialId,
                passkeyCredentialId == login.passkeyCredentialId(),
                format(entity.getCreatedAt(), FORMAT_YMD_HM),
                format(entity.getLastUsedAt(), FORMAT_YMD_HM),
                entity.getBackupEligible(),
                entity.getBackupState(),
                entity.getTransports(),
                entity.getAaguid(),
                PasskeyAuthenticatorNames.find(entity.getAaguid()).orElse(""));
    }

    private String format(@Nullable OffsetDateTime dateTime, String pattern) {
        return dateTime == null ? "" : ofPattern(pattern).format(dateTime.atZoneSameInstant(zoneId));
    }

    /** ログアウト */
    @PostMapping("/logout")
    public String logout(HttpServletRequest request, RedirectAttributes redirectAttributes) {
        passkeySession.logout(request);
        return redirect(redirectAttributes, NOTIFICATION_SUCCESS, "notification.complete-logout");
    }

    /** パスキーの 1 件削除 */
    @PostMapping("/member/delete")
    public String delete(@RequestAttribute(PASSKEY_ACCOUNT) PasskeyAccountEntity account, @RequestParam long passkeyCredentialId, RedirectAttributes redirectAttributes) {
        return switch (passkeyAccountService.deleteCredential(requireNonNull(account.getPasskeyAccountId()), passkeyCredentialId)) {
            case DELETED -> redirect(redirectAttributes, NOTIFICATION_SUCCESS, "notification.complete-passkey-delete");
            case LAST_ONE -> redirect(redirectAttributes, NOTIFICATION_ERROR, "notification.last-passkey");
            case NOT_FOUND -> throw new ResponseStatusException(NOT_FOUND);
        };
    }

    /** 全て削除してログアウト。消すものがなければログアウトだけを行う */
    @PostMapping("/delete-all")
    public String deleteAll(HttpServletRequest request, @RequestAttribute(name = PASSKEY_ACCOUNT, required = false) @Nullable PasskeyAccountEntity account, RedirectAttributes redirectAttributes) {
        var deleted = account != null && passkeyAccountService.deleteAccount(requireNonNull(account.getPasskeyAccountId()));
        passkeySession.logout(request);
        return redirect(redirectAttributes, NOTIFICATION_SUCCESS, deleted ? "notification.complete-account-delete" : "notification.complete-logout");
    }

    /** 画面が古いことを伝える画面。SecurityConfig から、元のリクエストのメソッドのまま移ってくる */
    @RequestMapping("/stale")
    @ResponseStatus(FORBIDDEN)
    public String stale() {
        return "passkey/stale";
    }

    private static String redirect(RedirectAttributes redirectAttributes, NotificationType type, String messageKey) {
        redirectAttributes.addFlashAttribute(NOTIFICATION, new Notification(type, new MessageKey(messageKey)));
        return "redirect:" + INDEX_PATH;
    }
}
