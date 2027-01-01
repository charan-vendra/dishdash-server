CREATE SCHEMA IF NOT EXISTS push;

CREATE TABLE push.device_tokens (
  id           uuid PRIMARY KEY,
  user_id      uuid NOT NULL,
  app_kind     text NOT NULL,
  token        text NOT NULL,
  platform     text NOT NULL,
  locale       text NOT NULL DEFAULT 'en',
  created_at   timestamptz(3) NOT NULL DEFAULT now(),
  last_seen_at timestamptz(3) NOT NULL DEFAULT now(),
  disabled_at  timestamptz(3)
);
CREATE UNIQUE INDEX device_tokens_token_key ON push.device_tokens (token);
CREATE INDEX device_tokens_user_id_idx ON push.device_tokens (user_id);
