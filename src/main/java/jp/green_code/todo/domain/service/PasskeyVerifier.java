package jp.green_code.todo.domain.service;

import com.webauthn4j.WebAuthnManager;
import com.webauthn4j.converter.util.ObjectConverter;
import com.webauthn4j.credential.CredentialRecordImpl;
import com.webauthn4j.data.AuthenticationData;
import com.webauthn4j.data.AuthenticationParameters;
import com.webauthn4j.data.AuthenticatorTransport;
import com.webauthn4j.data.PublicKeyCredentialParameters;
import com.webauthn4j.data.PublicKeyCredentialType;
import com.webauthn4j.data.RegistrationData;
import com.webauthn4j.data.RegistrationParameters;
import com.webauthn4j.data.attestation.authenticator.AAGUID;
import com.webauthn4j.data.attestation.authenticator.AttestedCredentialData;
import com.webauthn4j.data.attestation.authenticator.COSEKey;
import com.webauthn4j.data.attestation.statement.COSEAlgorithmIdentifier;
import com.webauthn4j.data.attestation.statement.NoneAttestationStatement;
import com.webauthn4j.data.client.Origin;
import com.webauthn4j.data.client.challenge.DefaultChallenge;
import com.webauthn4j.server.ServerProperty;
import jp.green_code.shared.exception.AppBadRequestException;
import jp.green_code.todo.domain.config.AppProperties;
import jp.green_code.todo.domain.entity.PasskeyCredentialEntity;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import static java.util.Objects.requireNonNull;
import static java.util.Objects.requireNonNullElse;
import static java.util.stream.Collectors.joining;

/**
 * 認証器の応答の検証。webauthn4j に任せる
 */
@Component
public class PasskeyVerifier {

    /**
     * 受け付ける公開鍵のアルゴリズム。先のものほど優先する
     * RS256 は Windows Hello に必要。スマホを勧めたいが、Windows Hello でも登録はできるようにしておく
     */
    public static final List<COSEAlgorithmIdentifier> ALGORITHMS = List.of(COSEAlgorithmIdentifier.ES256, COSEAlgorithmIdentifier.RS256);

    private static final List<PublicKeyCredentialParameters> PUB_KEY_CRED_PARAMS = ALGORITHMS.stream()
            .map(a -> new PublicKeyCredentialParameters(PublicKeyCredentialType.PUBLIC_KEY, a)).toList();
    private static final boolean USER_VERIFICATION_REQUIRED = true;
    private static final boolean USER_PRESENCE_REQUIRED = true;
    private static final UUID UNKNOWN_AAGUID = new UUID(0, 0);

    private final ObjectConverter objectConverter = new ObjectConverter();
    // NonStrict は attestation（認証器の出自の証明）を検証しないもの。オリジンや署名などは検証する
    private final WebAuthnManager webAuthnManager = WebAuthnManager.createNonStrictWebAuthnManager(objectConverter);
    private final AppProperties appProperties;

    public PasskeyVerifier(AppProperties appProperties) {
        this.appProperties = appProperties;
    }

    /**
     * 登録の応答を検証する
     *
     * @param responseJson ブラウザの PublicKeyCredential.toJSON() の結果
     * @return 保存する値を詰めた Entity。持ち主のアカウントは呼び出し側で入れる
     */
    public PasskeyCredentialEntity verifyRegistration(String responseJson, byte[] challenge) {
        var parameters = new RegistrationParameters(serverProperty(challenge), PUB_KEY_CRED_PARAMS, USER_VERIFICATION_REQUIRED, USER_PRESENCE_REQUIRED);
        return failIfInvalid(() -> toEntity(webAuthnManager.verifyRegistrationResponseJSON(responseJson, parameters)));
    }

    /** ログインの応答を読み取る。検証はまだしない */
    public AuthenticationData parseAuthentication(String responseJson) {
        return failIfInvalid(() -> webAuthnManager.parseAuthenticationResponseJSON(responseJson));
    }

    /** ログインの応答を、保存しているパスキーで検証する。署名カウンターの検査もここで行われる */
    public void verifyAuthentication(AuthenticationData data, byte[] challenge, PasskeyCredentialEntity credential) {
        failIfInvalid(() -> webAuthnManager.verify(data, new AuthenticationParameters(
                serverProperty(challenge),
                toCredentialRecord(credential),
                null,
                USER_VERIFICATION_REQUIRED,
                USER_PRESENCE_REQUIRED)));
    }

    private ServerProperty serverProperty(byte[] challenge) {
        return ServerProperty.builder()
                .origin(new Origin(appProperties.url()))
                .rpId(appProperties.domain())
                .challenge(new DefaultChallenge(challenge))
                .build();
    }

    private PasskeyCredentialEntity toEntity(RegistrationData data) {
        var authenticatorData = requireNonNull(data.getAttestationObject()).getAuthenticatorData();
        var attested = requireNonNull(authenticatorData.getAttestedCredentialData());
        var entity = new PasskeyCredentialEntity();
        entity.setCredentialId(attested.getCredentialId());
        entity.setPublicKey(objectConverter.getCborMapper().writeValueAsBytes(attested.getCOSEKey()));
        entity.setSignCount(authenticatorData.getSignCount());
        entity.setTransports(toText(data.getTransports()));
        entity.setAaguid(requireNonNullElse(attested.getAaguid().getValue(), UNKNOWN_AAGUID));
        entity.setBackupEligible(authenticatorData.isFlagBE());
        entity.setBackupState(authenticatorData.isFlagBS());
        return entity;
    }

    private static String toText(@Nullable Set<AuthenticatorTransport> transports) {
        return transports == null ? "" : transports.stream().map(AuthenticatorTransport::getValue).sorted().collect(joining(","));
    }

    private CredentialRecordImpl toCredentialRecord(PasskeyCredentialEntity credential) {
        var attested = new AttestedCredentialData(
                new AAGUID(credential.getAaguid()),
                requireNonNull(credential.getCredentialId()),
                objectConverter.getCborMapper().readValue(requireNonNull(credential.getPublicKey()), COSEKey.class));
        return new CredentialRecordImpl(
                new NoneAttestationStatement(),
                USER_VERIFICATION_REQUIRED,
                credential.getBackupEligible(),
                credential.getBackupState(),
                credential.getSignCount(),
                attested,
                null, null, null, null);
    }

    /** 応答は外から届くので、形が崩れていて起きた例外も検証の失敗として扱う */
    private static <T> T failIfInvalid(Supplier<T> supplier) {
        try {
            return supplier.get();
        } catch (RuntimeException e) {
            throw new AppBadRequestException("検証に失敗 " + e, e);
        }
    }
}
