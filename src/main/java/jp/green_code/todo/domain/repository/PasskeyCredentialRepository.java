package jp.green_code.todo.domain.repository;

import jp.green_code.todo.domain.entity.PasskeyCredentialEntity;
import jp.green_code.todo.domain.repository.base.BasePasskeyCredentialRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Table: passkey_credential
 */
@Repository
public class PasskeyCredentialRepository extends BasePasskeyCredentialRepository {
    public PasskeyCredentialRepository(RepositoryHelper helper) {
        super(helper);
    }

    /** アカウントが持つパスキーを登録日時の昇順で返す */
    public List<PasskeyCredentialEntity> findByPasskeyAccountId(long passkeyAccountId) {
        var sql = """
                select %s
                from passkey_credential
                where passkey_account_id = :passkeyAccountId
                order by created_at, passkey_credential_id
                """.formatted(Columns.selectAster());
        return helper.list(sql, Map.of("passkeyAccountId", passkeyAccountId), PasskeyCredentialEntity.class);
    }

    public Optional<PasskeyCredentialEntity> findByCredentialId(byte[] credentialId) {
        var sql = """
                select %s
                from passkey_credential
                where credential_id = :credentialId
                """.formatted(Columns.selectAster());
        return helper.optional(sql, Map.of("credentialId", credentialId), PasskeyCredentialEntity.class);
    }
}
