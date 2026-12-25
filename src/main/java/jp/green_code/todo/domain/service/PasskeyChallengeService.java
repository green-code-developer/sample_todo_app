package jp.green_code.todo.domain.service;

import jp.green_code.shared.exception.AppBadRequestException;
import jp.green_code.todo.domain.config.AppProperties;
import jp.green_code.todo.domain.dto.PasskeyCreationOptions.AuthenticatorSelection;
import jp.green_code.todo.domain.dto.PasskeyCreationOptions.PubKeyCredParam;
import jp.green_code.todo.domain.dto.PasskeyCreationOptions.Rp;
import jp.green_code.todo.domain.dto.PasskeyCreationOptions.User;
import jp.green_code.todo.domain.dto.PasskeyCreationOptions;
import jp.green_code.todo.domain.dto.PasskeyDescriptor;
import jp.green_code.todo.domain.dto.PasskeyRequestOptions;
import jp.green_code.todo.domain.entity.PasskeyChallengeEntity;
import jp.green_code.todo.domain.entity.PasskeyCredentialEntity;
import jp.green_code.todo.domain.enums.PasskeyCeremony;
import jp.green_code.todo.domain.repository.PasskeyChallengeRepository;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Base64;
import java.util.List;

import static java.util.Objects.requireNonNull;
import static jp.green_code.todo.domain.enums.PasskeyCeremony.AUTHENTICATION;
import static jp.green_code.todo.domain.enums.PasskeyCeremony.REGISTRATION;

/**
 * チャレンジの発行と取り出し
 * 発行したチャレンジは、ブラウザへ渡すオプションに入れて返す
 */
@Service
@Transactional(rollbackFor = Exception.class)
public class PasskeyChallengeService {

    /** 端末のパスキー一覧で、消してよいものだと分かるようにする。末尾は切り詰められることがあるので前に付ける */
    public static final String USER_NAME_PREFIX = "【検証用・削除可】";

    private static final Duration EXPIRES_IN = Duration.ofMinutes(5);
    private static final String PUBLIC_KEY = "public-key";
    private static final String REQUIRED = "required";
    private static final int RANDOM_LENGTH = 32;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final PasskeyChallengeRepository passkeyChallengeRepository;
    private final AppProperties appProperties;
    private final ZoneId zoneId;

    public PasskeyChallengeService(PasskeyChallengeRepository passkeyChallengeRepository, AppProperties appProperties, ZoneId zoneId) {
        this.passkeyChallengeRepository = passkeyChallengeRepository;
        this.appProperties = appProperties;
        this.zoneId = zoneId;
    }

    public record IssuedOptions<T>(long passkeyChallengeId, T options) {
    }

    /**
     * 登録またはパスキーの追加のオプションを発行する
     *
     * @param previousId 同じセッションで前に発行したチャレンジ。あれば消して置き換える
     * @param registered 同じアカウントに登録済みのパスキー。同じ端末への二重登録を防ぐ
     */
    public IssuedOptions<PasskeyCreationOptions> issueCreationOptions(@Nullable Long previousId, byte[] userHandle, String name, List<PasskeyCredentialEntity> registered) {
        var challenge = randomBytes();
        var userName = USER_NAME_PREFIX + name;
        var passkeyChallengeId = save(REGISTRATION, challenge, previousId);
        var options = new PasskeyCreationOptions(
                new Rp(appProperties.domain(), appProperties.name()),
                new User(base64url(userHandle), userName, userName),
                base64url(challenge),
                PasskeyVerifier.ALGORITHMS.stream().map(a -> new PubKeyCredParam(PUBLIC_KEY, a.getValue())).toList(),
                EXPIRES_IN.toMillis(),
                registered.stream().map(PasskeyChallengeService::toDescriptor).toList(),
                new AuthenticatorSelection(REQUIRED, REQUIRED),
                "none");
        return new IssuedOptions<>(passkeyChallengeId, options);
    }

    /**
     * ログインのオプションを発行する
     *
     * @param previousId 同じセッションで前に発行したチャレンジ。あれば消して置き換える
     */
    public IssuedOptions<PasskeyRequestOptions> issueRequestOptions(@Nullable Long previousId) {
        var challenge = randomBytes();
        var passkeyChallengeId = save(AUTHENTICATION, challenge, previousId);
        var options = new PasskeyRequestOptions(
                appProperties.domain(),
                base64url(challenge),
                EXPIRES_IN.toMillis(),
                // 空にすると、認証器にあるパスキーから利用者が選ぶ
                List.of(),
                REQUIRED);
        return new IssuedOptions<>(passkeyChallengeId, options);
    }

    private long save(PasskeyCeremony ceremony, byte[] challenge, @Nullable Long previousId) {
        if (previousId != null) {
            passkeyChallengeRepository.deleteByPk(previousId);
        }
        var entity = new PasskeyChallengeEntity();
        entity.setChallenge(challenge);
        entity.setCeremony(ceremony.getValue());
        entity.setExpiresAt(OffsetDateTime.now(zoneId).plus(EXPIRES_IN));
        passkeyChallengeRepository.insertExceptPk(entity);
        return requireNonNull(entity.getPasskeyChallengeId());
    }

    /**
     * チャレンジを取り出す。同じものは二度取り出せない
     * 検証とは別のトランザクションで呼ぶこと（PasskeyAccountService のコメントを参照）
     */
    @Transactional(noRollbackFor = AppBadRequestException.class)
    public byte[] take(long passkeyChallengeId, PasskeyCeremony ceremony) {
        var entity = passkeyChallengeRepository.take(passkeyChallengeId)
                .orElseThrow(() -> new AppBadRequestException("チャレンジがない、または使用済み"));
        if (!ceremony.getValue().equals(entity.getCeremony())) {
            throw new AppBadRequestException("チャレンジの用途が違う");
        }
        if (requireNonNull(entity.getExpiresAt()).isBefore(OffsetDateTime.now(zoneId))) {
            throw new AppBadRequestException("チャレンジの有効期限切れ");
        }
        return requireNonNull(entity.getChallenge());
    }

    /** 取り消しなどで使われず、有効期限を過ぎたものを削除する */
    public int deleteExpired() {
        return passkeyChallengeRepository.deleteByExpiresAtBefore(OffsetDateTime.now(zoneId));
    }

    private static PasskeyDescriptor toDescriptor(PasskeyCredentialEntity entity) {
        var transports = entity.getTransports().isEmpty() ? List.<String>of() : List.of(entity.getTransports().split(",", -1));
        return new PasskeyDescriptor(PUBLIC_KEY, base64url(requireNonNull(entity.getCredentialId())), transports);
    }

    private static String base64url(byte[] value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
    }

    /** チャレンジと user_handle に使う乱数 */
    public static byte[] randomBytes() {
        var bytes = new byte[RANDOM_LENGTH];
        RANDOM.nextBytes(bytes);
        return bytes;
    }
}
