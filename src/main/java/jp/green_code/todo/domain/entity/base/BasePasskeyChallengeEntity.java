package jp.green_code.todo.domain.entity.base;

import java.time.OffsetDateTime;
import org.jspecify.annotations.Nullable;

/**
 * Table: passkey_challenge
 */
public abstract class BasePasskeyChallengeEntity {

    /** passkey_challenge_id */
    protected @Nullable Long passkeyChallengeId;

    /** challenge */
    protected byte @Nullable [] challenge;

    /** ceremony */
    protected @Nullable String ceremony;

    /** expires_at */
    protected @Nullable OffsetDateTime expiresAt;

    /** updated_at */
    protected @Nullable OffsetDateTime updatedAt;

    /** updated_by */
    protected long updatedBy = -1L;

    /** created_at */
    protected @Nullable OffsetDateTime createdAt;

    /** created_by */
    protected long createdBy = -1L;

    public @Nullable Long getPasskeyChallengeId() {
        return passkeyChallengeId;
    }

    public void setPasskeyChallengeId(@Nullable Long passkeyChallengeId) {
        this.passkeyChallengeId = passkeyChallengeId;
    }

    public byte @Nullable [] getChallenge() {
        return challenge;
    }

    public void setChallenge(byte @Nullable [] challenge) {
        this.challenge = challenge;
    }

    public @Nullable String getCeremony() {
        return ceremony;
    }

    public void setCeremony(@Nullable String ceremony) {
        this.ceremony = ceremony;
    }

    public @Nullable OffsetDateTime getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(@Nullable OffsetDateTime expiresAt) {
        this.expiresAt = expiresAt;
    }

    public @Nullable OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(@Nullable OffsetDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }

    public long getUpdatedBy() {
        return updatedBy;
    }

    public void setUpdatedBy(long updatedBy) {
        this.updatedBy = updatedBy;
    }

    public @Nullable OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(@Nullable OffsetDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public long getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(long createdBy) {
        this.createdBy = createdBy;
    }
}