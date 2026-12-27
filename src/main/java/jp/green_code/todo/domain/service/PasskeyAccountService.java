package jp.green_code.todo.domain.service;

import com.webauthn4j.data.AuthenticationData;
import jp.green_code.shared.component.LogFormatter;
import jp.green_code.shared.dto.MessageKey;
import jp.green_code.shared.exception.AppBadRequestException;
import jp.green_code.todo.domain.config.AppProperties;
import jp.green_code.todo.domain.dto.PasskeyCreationOptions;
import jp.green_code.todo.domain.dto.PasskeyRequestOptions;
import jp.green_code.todo.domain.entity.PasskeyAccountEntity;
import jp.green_code.todo.domain.entity.PasskeyCredentialEntity;
import jp.green_code.todo.domain.repository.PasskeyAccountRepository;
import jp.green_code.todo.domain.repository.PasskeyCredentialRepository;
import jp.green_code.todo.domain.service.PasskeyChallengeService.IssuedOptions;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.Serializable;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static java.util.Objects.requireNonNull;
import static jp.green_code.shared.util.ThreadLocalUtil.methodName;
import static jp.green_code.shared.util.ValidationUtil.textMaxLength;
import static jp.green_code.shared.util.ValidationUtil.textMinLength;
import static jp.green_code.shared.util.ValidationUtil.validateRequired;
import static jp.green_code.todo.domain.enums.PasskeyCeremony.AUTHENTICATION;
import static jp.green_code.todo.domain.enums.PasskeyCeremony.REGISTRATION;
import static jp.green_code.todo.domain.repository.base.BasePasskeyAccountRepository.Columns.LAST_LOGIN_AT;
import static jp.green_code.todo.domain.repository.base.BasePasskeyCredentialRepository.Columns.BACKUP_STATE;
import static jp.green_code.todo.domain.repository.base.BasePasskeyCredentialRepository.Columns.LAST_USED_AT;
import static jp.green_code.todo.domain.repository.base.BasePasskeyCredentialRepository.Columns.SIGN_COUNT;
import static jp.green_code.todo.domain.service.PasskeyChallengeService.randomBytes;
import static org.slf4j.LoggerFactory.getLogger;

/**
 * アカウントとパスキーの登録・ログイン・削除。Controller から呼ぶ処理の順番は、ここに書く
 * <p>
 * チャレンジを取り出すメソッドだけは、クラスのトランザクションから外す（NOT_SUPPORTED）
 *   取り出しを先に確定させ、検証と保存はそのあと transactionTemplate で別のトランザクションにするため。
 *   同じトランザクションにすると、検証の失敗で取り出しまで取り消され、同じチャレンジをもう一度使えてしまう
 * 既存のアカウントに書き込む処理は、トランザクションの冒頭で findByPkForUpdate を呼んで 1 つずつ順に進める
 * 行を触る順番は、アカウント → パスキーに揃える（デッドロックを防ぐため）
 */
@Service
@Transactional(rollbackFor = Exception.class)
public class PasskeyAccountService {

    private final PasskeyAccountRepository passkeyAccountRepository;
    private final PasskeyCredentialRepository passkeyCredentialRepository;
    private final PasskeyChallengeService passkeyChallengeService;
    private final PasskeyVerifier passkeyVerifier;
    private final TransactionTemplate transactionTemplate;
    private final AppProperties appProperties;
    private final ZoneId zoneId;
    private final LogFormatter logFormatter;
    private final Logger log = getLogger(this.getClass());

    public PasskeyAccountService(PasskeyAccountRepository passkeyAccountRepository, PasskeyCredentialRepository passkeyCredentialRepository, PasskeyChallengeService passkeyChallengeService, PasskeyVerifier passkeyVerifier, TransactionTemplate transactionTemplate, AppProperties appProperties, ZoneId zoneId, LogFormatter logFormatter) {
        this.passkeyAccountRepository = passkeyAccountRepository;
        this.passkeyCredentialRepository = passkeyCredentialRepository;
        this.passkeyChallengeService = passkeyChallengeService;
        this.passkeyVerifier = passkeyVerifier;
        this.transactionTemplate = transactionTemplate;
        this.appProperties = appProperties;
        this.zoneId = zoneId;
        this.logFormatter = logFormatter;
    }

    public Optional<PasskeyAccountEntity> findAccount(long passkeyAccountId) {
        return passkeyAccountRepository.findByPk(passkeyAccountId);
    }

    public List<PasskeyCredentialEntity> findCredentials(long passkeyAccountId) {
        return passkeyCredentialRepository.findByPasskeyAccountId(passkeyAccountId);
    }

    /** オプションを発行してから検証が届くまで、セッションに持つ登録の途中の情報 */
    @SuppressWarnings("ArrayRecordComponent")
    public record PendingRegistration(long passkeyChallengeId, String name, byte[] userHandle) implements Serializable {
    }

    public record RegistrationOptions(PendingRegistration pending, PasskeyCreationOptions options) {
    }

    /**
     * 登録用のオプションを発行する
     *
     * @param previousId 同じセッションで前に発行したチャレンジ
     * @throws AppBadRequestException 名前が正しくない。messageKey にエラーメッセージを入れる
     */
    public RegistrationOptions issueRegistrationOptions(@Nullable Long previousId, @Nullable String name) {
        var validated = validateRequired(name, List.of(textMinLength(1), textMaxLength(30)));
        if (name == null || !validated.ok()) {
            var messageKey = validated.errors().getFirst().messageKey();
            throw new AppBadRequestException("名前が正しくない", messageKey);
        }
        var userHandle = randomBytes();
        var issued = passkeyChallengeService.issueCreationOptions(previousId, userHandle, name, List.of());
        var pending = new PendingRegistration(issued.passkeyChallengeId(), name, userHandle);
        return new RegistrationOptions(pending, issued.options());
    }

    /** 登録またはログインに成功したアカウントと、使ったパスキー */
    public record LoginResult(PasskeyAccountEntity account, long passkeyCredentialId) {
    }

    /** アカウントとパスキーを同時に登録する */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public LoginResult signUp(PendingRegistration pending, String responseJson) {
        var challenge = passkeyChallengeService.take(pending.passkeyChallengeId(), REGISTRATION);
        var credential = passkeyVerifier.verifyRegistration(responseJson, challenge);

        var account = new PasskeyAccountEntity();
        account.setName(pending.name());
        account.setUserHandle(pending.userHandle());
        account.setLastLoginAt(OffsetDateTime.now(zoneId));
        transactionTemplate.executeWithoutResult(status -> {
            passkeyAccountRepository.insertExceptPk(account);
            var passkeyAccountId = requireNonNull(account.getPasskeyAccountId());
            insertCredential(passkeyAccountId, credential);
        });

        log.info(logFormatter.end(methodName(), toLogString(account, credential)));
        var passkeyCredentialId = requireNonNull(credential.getPasskeyCredentialId());
        return new LoginResult(account, passkeyCredentialId);
    }

    /**
     * パスキーの追加用のオプションを発行する
     *
     * @param previousId 同じセッションで前に発行したチャレンジ
     */
    public IssuedOptions<PasskeyCreationOptions> issueAddOptions(@Nullable Long previousId, PasskeyAccountEntity account) {
        var passkeyAccountId = requireNonNull(account.getPasskeyAccountId());
        var userHandle = requireNonNull(account.getUserHandle());
        var name = requireNonNull(account.getName());
        var registered = findCredentials(passkeyAccountId);
        // 同じ user_handle で作ることで、どのパスキーを使っても同じアカウントになる
        return passkeyChallengeService.issueCreationOptions(previousId, userHandle, name, registered);
    }

    /** 既存のアカウントにパスキーを追加する */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void addCredential(long passkeyAccountId, long passkeyChallengeId, String responseJson) {
        var challenge = passkeyChallengeService.take(passkeyChallengeId, REGISTRATION);
        var credential = passkeyVerifier.verifyRegistration(responseJson, challenge);

        var account = transactionTemplate.execute(status -> {
            var locked = lockAccount(passkeyAccountId);
            insertCredential(passkeyAccountId, credential);
            return locked;
        });

        log.info(logFormatter.end(methodName(), toLogString(account, credential)));
    }

    private String toLogString(PasskeyAccountEntity account, PasskeyCredentialEntity credential) {
        return "passkeyAccountId=%d,name=%s,aaguid=%s".formatted(
                account.getPasskeyAccountId(),
                account.getName(),
                credential.getAaguid());
    }

    private void insertCredential(long passkeyAccountId, PasskeyCredentialEntity credential) {
        credential.setPasskeyAccountId(passkeyAccountId);
        try {
            passkeyCredentialRepository.insertExceptPk(credential);
        } catch (DuplicateKeyException e) {
            throw new AppBadRequestException("credential_id が登録済み", e);
        }
    }

    /**
     * ログイン用のオプションを発行する
     *
     * @param previousId 同じセッションで前に発行したチャレンジ
     */
    public IssuedOptions<PasskeyRequestOptions> issueAuthenticationOptions(@Nullable Long previousId) {
        return passkeyChallengeService.issueRequestOptions(previousId);
    }

    /** パスキーを検証し、成功したらログインの記録を更新する */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public LoginResult login(long passkeyChallengeId, String responseJson) {
        var challenge = passkeyChallengeService.take(passkeyChallengeId, AUTHENTICATION);
        var data = passkeyVerifier.parseAuthentication(responseJson);

        var result = transactionTemplate.execute(status -> {
            // 持ち主をロックしてから読み直す。ロックを待つ間に、他の画面から削除されることがあるため
            var passkeyAccountId = requireNonNull(findCredential(data).getPasskeyAccountId());
            var locked = lockAccount(passkeyAccountId);
            var credential = findCredential(data);

            if (!Arrays.equals(locked.getUserHandle(), data.getUserHandle())) {
                throw new AppBadRequestException("userHandle がパスキーの持ち主と違う");
            }
            passkeyVerifier.verifyAuthentication(data, challenge, credential);

            var now = OffsetDateTime.now(zoneId);
            var authenticatorData = requireNonNull(data.getAuthenticatorData());
            credential.setSignCount(authenticatorData.getSignCount());
            credential.setBackupState(authenticatorData.isFlagBS());
            credential.setLastUsedAt(now);
            passkeyCredentialRepository.updateInclude(credential, SIGN_COUNT, BACKUP_STATE, LAST_USED_AT);
            locked.setLastLoginAt(now);
            passkeyAccountRepository.updateInclude(locked, LAST_LOGIN_AT);
            var passkeyCredentialId = requireNonNull(credential.getPasskeyCredentialId());
            return new LoginResult(locked, passkeyCredentialId);
        });

        log.info(logFormatter.end(methodName(), "passkeyAccountId=%d".formatted(result.account().getPasskeyAccountId())));
        return result;
    }

    /** サーバーから消えても、パソコンやスマホのパスキーは残る。登録し直すように案内する */
    private static AppBadRequestException notRegistered(String message) {
        return new AppBadRequestException(message, new MessageKey("notification.login-not-registered"));
    }

    private PasskeyCredentialEntity findCredential(AuthenticationData data) {
        return passkeyCredentialRepository.findByCredentialId(data.getCredentialId())
                .orElseThrow(() -> notRegistered("credential_id が未登録"));
    }

    private PasskeyAccountEntity lockAccount(long passkeyAccountId) {
        return passkeyAccountRepository.findByPkForUpdate(passkeyAccountId)
                .orElseThrow(() -> notRegistered("アカウントがすでに消えている"));
    }

    public enum DeleteResult {
        DELETED,
        /** 最後の 1 件なので削除しなかった */
        LAST_ONE,
        /** 自分のものではない、またはすでに消えている */
        NOT_FOUND
    }

    /** パスキーを 1 件削除する。最後の 1 件は消さない */
    public DeleteResult deleteCredential(long passkeyAccountId, long passkeyCredentialId) {
        if (passkeyAccountRepository.findByPkForUpdate(passkeyAccountId).isEmpty()) {
            return DeleteResult.NOT_FOUND;
        }
        var credentials = findCredentials(passkeyAccountId);
        if (credentials.stream().noneMatch(c -> passkeyCredentialId == requireNonNull(c.getPasskeyCredentialId()))) {
            return DeleteResult.NOT_FOUND;
        }
        if (credentials.size() == 1) {
            return DeleteResult.LAST_ONE;
        }
        passkeyCredentialRepository.deleteByPk(passkeyCredentialId);
        log.info(logFormatter.end(methodName(), "passkeyAccountId=%d,passkeyCredentialId=%d".formatted(passkeyAccountId, passkeyCredentialId)));
        return DeleteResult.DELETED;
    }

    /**
     * アカウントを全てのパスキーごと削除する。パスキーは外部キーの on delete cascade で一緒に消える
     *
     * @return 削除したら true。すでに消えていたら false
     */
    public boolean deleteAccount(long passkeyAccountId) {
        if (passkeyAccountRepository.findByPkForUpdate(passkeyAccountId).isEmpty()) {
            return false;
        }
        passkeyAccountRepository.deleteByPk(passkeyAccountId);
        log.info(logFormatter.end(methodName(), "passkeyAccountId=%d".formatted(passkeyAccountId)));
        return true;
    }

    /** 最後のログインから一定の日数を過ぎたアカウントを削除する */
    public int deleteExpiredAccounts() {
        return passkeyAccountRepository.deleteByLastLoginAtBefore(OffsetDateTime.now(zoneId).minusDays(appProperties.passkey().retentionDays()));
    }
}
