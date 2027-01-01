CREATE SCHEMA IF NOT EXISTS audit;

CREATE TABLE audit.audit_logs (
  id              uuid PRIMARY KEY,
  actor_id        uuid,
  actor_type      text NOT NULL,
  action          text NOT NULL,
  target_type     text,
  target_id       text,
  before          jsonb,
  after           jsonb,
  metadata        jsonb,
  ip              text,
  user_agent      text,
  request_id      text,
  created_at      timestamptz(3) NOT NULL DEFAULT now(),
  source_event_id uuid
);
CREATE INDEX audit_logs_actor_id_created_at_idx ON audit.audit_logs (actor_id, created_at);
CREATE INDEX audit_logs_target_type_target_id_idx ON audit.audit_logs (target_type, target_id);
CREATE INDEX audit_logs_action_created_at_idx ON audit.audit_logs (action, created_at);
CREATE INDEX audit_logs_created_at_idx ON audit.audit_logs (created_at);
-- The same event delivered twice is stored once.
CREATE UNIQUE INDEX audit_logs_source_event_id_key ON audit.audit_logs (source_event_id);

CREATE FUNCTION audit.reject_audit_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  RAISE EXCEPTION 'audit_logs is append-only';
END $$;
CREATE TRIGGER audit_logs_no_update_delete BEFORE UPDATE OR DELETE ON audit.audit_logs
  FOR EACH ROW EXECUTE FUNCTION audit.reject_audit_mutation();
