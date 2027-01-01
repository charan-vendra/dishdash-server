-- Every service database has this schema: the transactional outbox, the inbox and the scheduler locks.
CREATE SCHEMA IF NOT EXISTS shared;

-- Events this service has to tell the others about, written in the same transaction as the change they describe.
CREATE TABLE shared.outbox_events (
  id             uuid PRIMARY KEY,
  seq            bigint GENERATED ALWAYS AS IDENTITY,
  topic          text NOT NULL,
  type           text NOT NULL,
  aggregate_type text NOT NULL,
  aggregate_id   text NOT NULL,
  payload        jsonb NOT NULL,
  occurred_at    timestamptz(3) NOT NULL DEFAULT now(),
  published_at   timestamptz(3)
);
CREATE INDEX outbox_events_unpublished_idx ON shared.outbox_events (seq) WHERE published_at IS NULL;
CREATE INDEX outbox_events_published_at_idx ON shared.outbox_events (published_at) WHERE published_at IS NOT NULL;

-- Events received from Kafka and stored before the offset is committed, so none is lost however long a handler fails.
CREATE TABLE shared.inbox_events (
  id              uuid PRIMARY KEY,
  seq             bigint GENERATED ALWAYS AS IDENTITY,
  type            text NOT NULL,
  aggregate_type  text NOT NULL,
  aggregate_id    text NOT NULL,
  payload         jsonb NOT NULL,
  occurred_at     timestamptz(3) NOT NULL,
  received_at     timestamptz(3) NOT NULL DEFAULT now(),
  processed_at    timestamptz(3),
  attempts        int NOT NULL DEFAULT 0,
  next_attempt_at timestamptz(3) NOT NULL DEFAULT now(),
  last_error      text,
  failed_at       timestamptz(3)
);
CREATE INDEX inbox_events_due_idx ON shared.inbox_events (next_attempt_at, seq) WHERE processed_at IS NULL AND failed_at IS NULL;
CREATE INDEX inbox_events_processed_at_idx ON shared.inbox_events (processed_at) WHERE processed_at IS NOT NULL;

-- One row per handler that has finished an event: a retry skips the handlers that already succeeded.
CREATE TABLE shared.processed_events (
  handler      text NOT NULL,
  event_id     uuid NOT NULL,
  processed_at timestamptz(3) NOT NULL DEFAULT now(),
  PRIMARY KEY (handler, event_id)
);

-- ShedLock: a scheduled job runs on one replica at a time.
CREATE TABLE shared.shedlock (
  name       varchar(64) PRIMARY KEY,
  lock_until timestamptz(3) NOT NULL,
  locked_at  timestamptz(3) NOT NULL,
  locked_by  text NOT NULL
);

-- updated_at is kept by the database, so no code path can forget it. Used by triggers in each service's own tables.
CREATE FUNCTION shared.touch_updated_at() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  NEW.updated_at = now();
  RETURN NEW;
END $$;
