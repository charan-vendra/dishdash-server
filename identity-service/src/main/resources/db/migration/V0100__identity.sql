CREATE SCHEMA IF NOT EXISTS identity;

CREATE TABLE identity.users (
  id                 uuid PRIMARY KEY,
  type               varchar(20) NOT NULL CHECK (type IN ('CUSTOMER', 'DELIVERY_PARTNER', 'RESTAURANT_STAFF', 'ADMIN')),
  status             varchar(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'SUSPENDED', 'DISABLED')),
  phone              text,
  email              text,
  name               text,
  password_hash      text,
  totp_secret_enc    text,
  totp_enabled       boolean NOT NULL DEFAULT false,
  failed_login_count integer NOT NULL DEFAULT 0,
  locked_until       timestamptz(3),
  last_login_at      timestamptz(3),
  created_at         timestamptz(3) NOT NULL DEFAULT now(),
  updated_at         timestamptz(3) NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX users_type_phone_key ON identity.users (type, phone);
CREATE UNIQUE INDEX users_type_email_key ON identity.users (type, email);
CREATE TRIGGER users_touch BEFORE UPDATE ON identity.users FOR EACH ROW EXECUTE FUNCTION shared.touch_updated_at();

CREATE TABLE identity.otp_challenges (
  id          uuid PRIMARY KEY,
  phone       text NOT NULL,
  user_type   varchar(20) NOT NULL,
  code_hash   text NOT NULL,
  expires_at  timestamptz(3) NOT NULL,
  attempts    integer NOT NULL DEFAULT 0,
  consumed_at timestamptz(3),
  created_at  timestamptz(3) NOT NULL DEFAULT now()
);
CREATE INDEX otp_challenges_phone_user_type_created_at_idx ON identity.otp_challenges (phone, user_type, created_at);
CREATE INDEX otp_challenges_expires_at_idx ON identity.otp_challenges (expires_at);

CREATE TABLE identity.refresh_tokens (
  id         uuid PRIMARY KEY,
  user_id    uuid NOT NULL REFERENCES identity.users (id) ON DELETE CASCADE,
  family_id  uuid NOT NULL,
  token_hash text NOT NULL,
  expires_at timestamptz(3) NOT NULL,
  used_at    timestamptz(3),
  revoked_at timestamptz(3),
  user_agent text,
  ip         text,
  created_at timestamptz(3) NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX refresh_tokens_token_hash_key ON identity.refresh_tokens (token_hash);
CREATE INDEX refresh_tokens_family_id_idx ON identity.refresh_tokens (family_id);
CREATE INDEX refresh_tokens_user_id_idx ON identity.refresh_tokens (user_id);
CREATE INDEX refresh_tokens_expires_at_idx ON identity.refresh_tokens (expires_at);

CREATE TABLE identity.password_reset_tokens (
  id         uuid PRIMARY KEY,
  user_id    uuid NOT NULL REFERENCES identity.users (id) ON DELETE CASCADE,
  token_hash text NOT NULL,
  expires_at timestamptz(3) NOT NULL,
  used_at    timestamptz(3),
  created_at timestamptz(3) NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX password_reset_tokens_token_hash_key ON identity.password_reset_tokens (token_hash);
CREATE INDEX password_reset_tokens_user_id_idx ON identity.password_reset_tokens (user_id);

CREATE TABLE identity.roles (
  id          uuid PRIMARY KEY,
  key         text NOT NULL,
  name        text NOT NULL,
  description text,
  is_system   boolean NOT NULL DEFAULT false
);
CREATE UNIQUE INDEX roles_key_key ON identity.roles (key);

CREATE TABLE identity.permissions (
  key         text PRIMARY KEY,
  description text NOT NULL
);

CREATE TABLE identity.role_permissions (
  role_id        uuid NOT NULL REFERENCES identity.roles (id) ON DELETE CASCADE,
  permission_key text NOT NULL REFERENCES identity.permissions (key) ON DELETE CASCADE,
  PRIMARY KEY (role_id, permission_key)
);

CREATE TABLE identity.user_roles (
  user_id uuid NOT NULL REFERENCES identity.users (id) ON DELETE CASCADE,
  role_id uuid NOT NULL REFERENCES identity.roles (id) ON DELETE CASCADE,
  PRIMARY KEY (user_id, role_id)
);
