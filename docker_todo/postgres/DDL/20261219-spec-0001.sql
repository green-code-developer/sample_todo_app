/* 2026/12/19 パスキー認証（docs/specs/0001-パスキー認証） */
/* todo のテーブルとは関連付けない */

/* アカウント */
create table passkey_account (
  passkey_account_id bigserial primary key,
  name text not null,
  user_handle bytea not null unique,
  last_login_at timestamp with time zone not null,
  updated_at timestamp with time zone not null default now(),
  updated_by bigint not null default -1,
  created_at timestamp with time zone not null default now(),
  created_by bigint not null default -1
);
create trigger trigger_passkey_account_refresh_meta_columns
    before insert or update on passkey_account for each row
        execute function refresh_meta_columns();

/* パスキー。1 つのアカウントが複数持てる */
create table passkey_credential (
  passkey_credential_id bigserial primary key,
  passkey_account_id bigint not null,
  credential_id bytea not null unique,
  public_key bytea not null,
  sign_count bigint not null default 0,
  transports text not null default '',
  aaguid uuid not null default '00000000-0000-0000-0000-000000000000',
  backup_eligible boolean not null default false,
  backup_state boolean not null default false,
  last_used_at timestamp with time zone,
  updated_at timestamp with time zone not null default now(),
  updated_by bigint not null default -1,
  created_at timestamp with time zone not null default now(),
  created_by bigint not null default -1,
  foreign key (passkey_account_id) references passkey_account(passkey_account_id) on delete cascade
);
create index passkey_credential_ix1 on passkey_credential (passkey_account_id);
create trigger trigger_passkey_credential_refresh_meta_columns
    before insert or update on passkey_credential for each row
        execute function refresh_meta_columns();

/* チャレンジ。検証を始めるときに取り出して消すので、二度使えない */
create table passkey_challenge (
  passkey_challenge_id bigserial primary key,
  challenge bytea not null,
  ceremony text not null check (ceremony in ('registration', 'authentication')),
  expires_at timestamp with time zone not null,
  updated_at timestamp with time zone not null default now(),
  updated_by bigint not null default -1,
  created_at timestamp with time zone not null default now(),
  created_by bigint not null default -1
);
create trigger trigger_passkey_challenge_refresh_meta_columns
    before insert or update on passkey_challenge for each row
        execute function refresh_meta_columns();
