package jp.green_code.todo.domain.repository;

import jp.green_code.todo.domain.entity.PasskeyAccountEntity;
import jp.green_code.todo.domain.repository.base.BasePasskeyAccountRepository;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Optional;

/**
 * Table: passkey_account
 */
@Repository
public class PasskeyAccountRepository extends BasePasskeyAccountRepository {
    public PasskeyAccountRepository(RepositoryHelper helper) {
        super(helper);
    }

    /**
     * 行をロックして取得する
     * 既存のアカウントに書き込む処理は、トランザクションの冒頭でこれを呼ぶ。同じアカウントへの処理が 1 つずつ順に進む
     */
    public Optional<PasskeyAccountEntity> findByPkForUpdate(long passkeyAccountId) {
        var sql = """
                select %s
                from passkey_account
                where passkey_account_id = :passkeyAccountId
                for update
                """.formatted(Columns.selectAster());
        return helper.optional(sql, Map.of("passkeyAccountId", passkeyAccountId), PasskeyAccountEntity.class);
    }

    /**
     * 最後のログインが threshold より前のアカウントを削除する。パスキーは外部キーの on delete cascade で一緒に消える
     * 1 文で消すのでロックは要らない。同時にログインして期限が延びた行は、PostgreSQL が条件を確かめ直すので消えない
     */
    public int deleteByLastLoginAtBefore(OffsetDateTime threshold) {
        var sql = """
                delete from passkey_account
                where last_login_at < :threshold
                """;
        return helper.exec(sql, Map.of("threshold", threshold));
    }
}
