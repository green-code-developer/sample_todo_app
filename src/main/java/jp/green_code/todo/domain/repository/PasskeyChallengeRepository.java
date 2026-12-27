package jp.green_code.todo.domain.repository;

import jp.green_code.todo.domain.entity.PasskeyChallengeEntity;
import jp.green_code.todo.domain.repository.base.BasePasskeyChallengeRepository;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Optional;

/**
 * Table: passkey_challenge
 */
@Repository
public class PasskeyChallengeRepository extends BasePasskeyChallengeRepository {
    public PasskeyChallengeRepository(RepositoryHelper helper) {
        super(helper);
    }

    /**
     * 行を削除しながら取り出す
     * 1 文で行うので、同時に呼ばれても取り出せるのは 1 つだけになる
     */
    public Optional<PasskeyChallengeEntity> take(long passkeyChallengeId) {
        var sql = """
                delete from passkey_challenge
                where passkey_challenge_id = :passkeyChallengeId
                returning %s
                """.formatted(Columns.selectAster());
        return helper.optional(sql, Map.of("passkeyChallengeId", passkeyChallengeId), PasskeyChallengeEntity.class);
    }

    public int deleteByExpiresAtBefore(OffsetDateTime threshold) {
        var sql = """
                delete from passkey_challenge
                where expires_at < :threshold
                """;
        return helper.exec(sql, Map.of("threshold", threshold));
    }
}
