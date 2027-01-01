CREATE SCHEMA IF NOT EXISTS uploads;

CREATE TABLE uploads.uploads (
  id            uuid PRIMARY KEY,
  owner_user_id uuid NOT NULL,
  purpose       text NOT NULL,
  object_key    text NOT NULL,
  content_type  text NOT NULL,
  size_bytes    integer NOT NULL,
  status        varchar(20) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'READY')),
  created_at    timestamptz(3) NOT NULL DEFAULT now(),
  completed_at  timestamptz(3)
);
CREATE UNIQUE INDEX uploads_object_key_key ON uploads.uploads (object_key);
CREATE INDEX uploads_owner_user_id_status_idx ON uploads.uploads (owner_user_id, status);
CREATE INDEX uploads_status_created_at_idx ON uploads.uploads (status, created_at);
