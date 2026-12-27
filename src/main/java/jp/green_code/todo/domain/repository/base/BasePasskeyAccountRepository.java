package jp.green_code.todo.domain.repository.base;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import jp.green_code.todo.domain.entity.PasskeyAccountEntity;
import jp.green_code.todo.domain.repository.ColumnDefinition;
import jp.green_code.todo.domain.repository.RepositoryHelper;
import static java.lang.String.join;
import static java.util.stream.Collectors.joining;

/**
 * Table: passkey_account
 */
public abstract class BasePasskeyAccountRepository {

    protected final RepositoryHelper helper;

    public static class Columns {
        public static final ColumnDefinition PASSKEY_ACCOUNT_ID = new ColumnDefinition("passkey_account_id", "passkeyAccountId", "java.lang.Long", "bigserial", -5, 19, 1, false, true, null, null, false, false);
        public static final ColumnDefinition NAME = new ColumnDefinition("name", "name", "java.lang.String", "text", 12, 2147483647, null, false, false, null, null, false, false);
        public static final ColumnDefinition USER_HANDLE = new ColumnDefinition("user_handle", "userHandle", "byte[]", "bytea", -2, 2147483647, null, false, false, null, null, false, false);
        public static final ColumnDefinition LAST_LOGIN_AT = new ColumnDefinition("last_login_at", "lastLoginAt", "java.time.OffsetDateTime", "timestamptz", 93, 35, null, false, false, null, null, false, false);
        public static final ColumnDefinition UPDATED_AT = new ColumnDefinition("updated_at", "updatedAt", "java.time.OffsetDateTime", "timestamptz", 93, 35, null, false, true, null, null, true, false);
        public static final ColumnDefinition UPDATED_BY = new ColumnDefinition("updated_by", "updatedBy", "java.lang.Long", "int8", -5, 19, null, false, true, null, null, false, false);
        public static final ColumnDefinition CREATED_AT = new ColumnDefinition("created_at", "createdAt", "java.time.OffsetDateTime", "timestamptz", 93, 35, null, false, true, null, null, true, false);
        public static final ColumnDefinition CREATED_BY = new ColumnDefinition("created_by", "createdBy", "java.lang.Long", "int8", -5, 19, null, false, true, null, null, false, false);

        public static final Map<String, ColumnDefinition> MAP = new LinkedHashMap<>();

        static {
            MAP.put("passkey_account_id", PASSKEY_ACCOUNT_ID);
            MAP.put("name", NAME);
            MAP.put("user_handle", USER_HANDLE);
            MAP.put("last_login_at", LAST_LOGIN_AT);
            MAP.put("updated_at", UPDATED_AT);
            MAP.put("updated_by", UPDATED_BY);
            MAP.put("created_at", CREATED_AT);
            MAP.put("created_by", CREATED_BY);
        }

        public static String selectAster() {
            return MAP.values().stream().map(ColumnDefinition::toSelectColumn).collect(joining(", "));
        }
    }

    public BasePasskeyAccountRepository(RepositoryHelper helper) {
        this.helper = helper;
    }

    /** 他テーブルのカラム、重複指定、PK 指定を弾く */
    protected List<ColumnDefinition> validateColumns(ColumnDefinition first, ColumnDefinition[] rest, boolean rejectPk) {
        var columns = new ArrayList<ColumnDefinition>();
        columns.add(first);
        columns.addAll(Arrays.asList(rest));
        var names = new HashSet<String>();
        for (var c : columns) {
            if (rejectPk && c.getPrimaryKeySeq() != null) {
                throw new IllegalArgumentException("PK は指定できません: " + c.getColumnName());
            }
            if (Columns.MAP.get(c.getColumnName()) != c) {
                throw new IllegalArgumentException("passkey_account のカラムではありません: " + c.getColumnName());
            }
            if (!names.add(c.getColumnName())) {
                throw new IllegalArgumentException("カラムが重複しています: " + c.getColumnName());
            }
        }
        return columns;
    }

    protected List<String> toInsertColumns(Set<String> excludeColumns) {
        return Columns.MAP.values().stream()
                .filter(c -> !excludeColumns.contains(c.getColumnName()))
                .map(c -> "\"%s\"".formatted(c.getColumnName()))
                .toList();
    }

    protected List<String> toInsertValues(Set<String> excludeColumns) {
        return Columns.MAP.values().stream()
                .filter(c -> !excludeColumns.contains(c.getColumnName()))
                .map(ColumnDefinition::toParamColumn)
                .toList();
    }

    protected Set<String> toInsertReturning(Set<String> excludeColumns) {
        var res = new LinkedHashSet<String>();
        for (var c : Columns.MAP.values()) {
            if (c.isReturning() || excludeColumns.contains(c.getColumnName())) {
                res.add(c.getColumnName());
            }
        }
        return res;
    }

    protected void copyReturningValues(PasskeyAccountEntity entity, PasskeyAccountEntity returning, Set<String> returningColumns) {
        if (returningColumns.contains("passkey_account_id")) {
            entity.setPasskeyAccountId(returning.getPasskeyAccountId());
        }
        if (returningColumns.contains("name")) {
            entity.setName(returning.getName());
        }
        if (returningColumns.contains("user_handle")) {
            entity.setUserHandle(returning.getUserHandle());
        }
        if (returningColumns.contains("last_login_at")) {
            entity.setLastLoginAt(returning.getLastLoginAt());
        }
        if (returningColumns.contains("updated_at")) {
            entity.setUpdatedAt(returning.getUpdatedAt());
        }
        if (returningColumns.contains("updated_by")) {
            entity.setUpdatedBy(returning.getUpdatedBy());
        }
        if (returningColumns.contains("created_at")) {
            entity.setCreatedAt(returning.getCreatedAt());
        }
        if (returningColumns.contains("created_by")) {
            entity.setCreatedBy(returning.getCreatedBy());
        }
    }

    protected int execWithReturning(List<String> sql, Map<String, Object> param, PasskeyAccountEntity entity, Set<String> returningColumns) {
        if (returningColumns.isEmpty()) {
            return this.helper.exec(sql, param);
        }
        var returningClause = returningColumns.stream().map(c -> Objects.requireNonNull(Columns.MAP.get(c), "Unknown column " + c).toSelectColumn()).collect(joining(", "));
        sql.add("returning %s".formatted(returningClause));
        var ret = this.helper.optional(sql, param, PasskeyAccountEntity.class);
        ret.ifPresent(r -> copyReturningValues(entity, r, returningColumns));
        return ret.isPresent() ? 1 : 0;
    }

    /** 全カラムをINSERT 対象とする */
    public int insertAllColumns(PasskeyAccountEntity entity) {
        return doInsert(entity, Set.of());
    }

    /** 指定したカラムをINSERT 対象から外し、DB の既定値を使う */
    public int insertExcept(PasskeyAccountEntity entity, ColumnDefinition first, ColumnDefinition... rest) {
        var exclude = new LinkedHashSet<String>();
        validateColumns(first, rest, false).forEach(c -> exclude.add(c.getColumnName()));
        return doInsert(entity, exclude);
    }

    /** PK をINSERT 対象から外し、DB に値を決めさせる */
    public int insertExceptPk(PasskeyAccountEntity entity) {
        return insertExcept(entity, Columns.PASSKEY_ACCOUNT_ID);
    }

    protected int doInsert(PasskeyAccountEntity entity, Set<String> excludeColumns) {
        var sql = new ArrayList<String>();
        sql.add("insert into \"passkey_account\"");
        var insertColumns = toInsertColumns(excludeColumns);
        if (insertColumns.isEmpty()) {
            sql.add("DEFAULT VALUES");
        } else {
            sql.add("(%s)".formatted(join(", ", insertColumns)));
            sql.add("values (%s)".formatted(join(", ", toInsertValues(excludeColumns))));
        }
        var param = entityToParam(entity);
        return execWithReturning(sql, param, entity, toInsertReturning(excludeColumns));
    }

    public static Map<String, Object> entityToParam(PasskeyAccountEntity entity) {
        var param = new HashMap<String, Object>();
        param.put("passkeyAccountId", entity.getPasskeyAccountId());
        param.put("name", entity.getName());
        param.put("userHandle", entity.getUserHandle());
        param.put("lastLoginAt", entity.getLastLoginAt());
        param.put("updatedAt", entity.getUpdatedAt());
        param.put("updatedBy", entity.getUpdatedBy());
        param.put("createdAt", entity.getCreatedAt());
        param.put("createdBy", entity.getCreatedBy());
        return param;
    }

    /** PK を除く全カラムを更新する */
    public int updateAllColumns(PasskeyAccountEntity entity) {
        return doUpdate(entity, Columns.MAP.values().stream().filter(c -> c.getPrimaryKeySeq() == null).toList());
    }

    /** 指定したカラムだけを更新する */
    public int updateInclude(PasskeyAccountEntity entity, ColumnDefinition first, ColumnDefinition... rest) {
        return doUpdate(entity, validateColumns(first, rest, true));
    }

    protected int doUpdate(PasskeyAccountEntity entity, List<ColumnDefinition> setColumns) {
        var sql = new ArrayList<String>();
        var param = entityToParam(entity);
        var setClause = setColumns.stream().map(BaseColumnDefinition::toUpdateSetClause).collect(joining(", "));
        sql.add("update \"passkey_account\"");
        sql.add("set %s".formatted(setClause));
        param.put("__pk1", entity.getPasskeyAccountId());
        sql.add("where \"passkey_account_id\" = :__pk1");
        return execWithReturning(sql, param, entity, Set.of("updated_at", "created_at"));
    }

    public Optional<PasskeyAccountEntity> findByPk(Long passkeyAccountId) {
        var __sql = new ArrayList<String>();
        __sql.add("select %s".formatted(Columns.selectAster()));
        __sql.add("from \"passkey_account\"");
        __sql.add("where \"passkey_account_id\" = :passkeyAccountId");

        var __param = new HashMap<String, Object>();
        __param.put("passkeyAccountId", passkeyAccountId);

        return this.helper.optional(__sql, __param, PasskeyAccountEntity.class);
    }

    public int deleteByPk(Long passkeyAccountId) {
        var __sql = new ArrayList<String>();
        __sql.add("delete from \"passkey_account\"");
        __sql.add("where \"passkey_account_id\" = :passkeyAccountId");

        var __param = new HashMap<String, Object>();
        __param.put("passkeyAccountId", passkeyAccountId);

        return this.helper.exec(__sql, __param);
    }
}