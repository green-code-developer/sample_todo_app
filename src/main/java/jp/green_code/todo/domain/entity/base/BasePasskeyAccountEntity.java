package jp.green_code.todo.domain.entity.base;

import java.time.OffsetDateTime;
import org.jspecify.annotations.Nullable;

/**
 * Table: passkey_account
 */
public abstract class BasePasskeyAccountEntity {

    /** passkey_account_id */
    protected @Nullable Long passkeyAccountId;

    /** name */
    protected @Nullable String name;

    /** user_handle */
    protected byte @Nullable [] userHandle;

    /** last_login_at */
    protected @Nullable OffsetDateTime lastLoginAt;

    /** updated_at */
    protected @Nullable OffsetDateTime updatedAt;

    /** updated_by */
    protected long updatedBy = -1L;

    /** created_at */
    protected @Nullable OffsetDateTime createdAt;

    /** created_by */
    protected long createdBy = -1L;

    public @Nullable Long getPasskeyAccountId() {
        return passkeyAccountId;
    }

    public void setPasskeyAccountId(@Nullable Long passkeyAccountId) {
        this.passkeyAccountId = passkeyAccountId;
    }

    public @Nullable String getName() {
        return name;
    }

    public void setName(@Nullable String name) {
        this.name = name;
    }

    public byte @Nullable [] getUserHandle() {
        return userHandle;
    }

    public void setUserHandle(byte @Nullable [] userHandle) {
        this.userHandle = userHandle;
    }

    public @Nullable OffsetDateTime getLastLoginAt() {
        return lastLoginAt;
    }

    public void setLastLoginAt(@Nullable OffsetDateTime lastLoginAt) {
        this.lastLoginAt = lastLoginAt;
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