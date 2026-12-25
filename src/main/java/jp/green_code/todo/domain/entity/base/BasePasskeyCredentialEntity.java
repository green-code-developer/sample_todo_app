package jp.green_code.todo.domain.entity.base;

import java.time.OffsetDateTime;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Table: passkey_credential
 */
public abstract class BasePasskeyCredentialEntity {

    /** passkey_credential_id */
    protected @Nullable Long passkeyCredentialId;

    /** passkey_account_id */
    protected @Nullable Long passkeyAccountId;

    /** credential_id */
    protected byte @Nullable [] credentialId;

    /** public_key */
    protected byte @Nullable [] publicKey;

    /** sign_count */
    protected long signCount = 0L;

    /** transports */
    protected String transports = "";

    /** aaguid */
    protected UUID aaguid = UUID.fromString("00000000-0000-0000-0000-000000000000");

    /** backup_eligible */
    protected boolean backupEligible = false;

    /** backup_state */
    protected boolean backupState = false;

    /** last_used_at */
    protected @Nullable OffsetDateTime lastUsedAt;

    /** updated_at */
    protected @Nullable OffsetDateTime updatedAt;

    /** updated_by */
    protected long updatedBy = -1L;

    /** created_at */
    protected @Nullable OffsetDateTime createdAt;

    /** created_by */
    protected long createdBy = -1L;

    public @Nullable Long getPasskeyCredentialId() {
        return passkeyCredentialId;
    }

    public void setPasskeyCredentialId(@Nullable Long passkeyCredentialId) {
        this.passkeyCredentialId = passkeyCredentialId;
    }

    public @Nullable Long getPasskeyAccountId() {
        return passkeyAccountId;
    }

    public void setPasskeyAccountId(@Nullable Long passkeyAccountId) {
        this.passkeyAccountId = passkeyAccountId;
    }

    public byte @Nullable [] getCredentialId() {
        return credentialId;
    }

    public void setCredentialId(byte @Nullable [] credentialId) {
        this.credentialId = credentialId;
    }

    public byte @Nullable [] getPublicKey() {
        return publicKey;
    }

    public void setPublicKey(byte @Nullable [] publicKey) {
        this.publicKey = publicKey;
    }

    public long getSignCount() {
        return signCount;
    }

    public void setSignCount(long signCount) {
        this.signCount = signCount;
    }

    public String getTransports() {
        return transports;
    }

    public void setTransports(String transports) {
        this.transports = transports;
    }

    public UUID getAaguid() {
        return aaguid;
    }

    public void setAaguid(UUID aaguid) {
        this.aaguid = aaguid;
    }

    public boolean getBackupEligible() {
        return backupEligible;
    }

    public void setBackupEligible(boolean backupEligible) {
        this.backupEligible = backupEligible;
    }

    public boolean getBackupState() {
        return backupState;
    }

    public void setBackupState(boolean backupState) {
        this.backupState = backupState;
    }

    public @Nullable OffsetDateTime getLastUsedAt() {
        return lastUsedAt;
    }

    public void setLastUsedAt(@Nullable OffsetDateTime lastUsedAt) {
        this.lastUsedAt = lastUsedAt;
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