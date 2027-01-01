CREATE SCHEMA IF NOT EXISTS delivery;

CREATE TABLE delivery.delivery_partners (
  id             uuid PRIMARY KEY,
  user_id        uuid NOT NULL,
  name           text NOT NULL,
  phone          text NOT NULL,
  vehicle_type   varchar(30) NOT NULL CHECK (vehicle_type IN ('BICYCLE', 'SCOOTER', 'MOTORCYCLE')),
  vehicle_number text,
  status         varchar(30) NOT NULL DEFAULT 'PENDING_VERIFICATION'
                 CHECK (status IN ('PENDING_VERIFICATION', 'ACTIVE', 'REJECTED', 'SUSPENDED')),
  status_reason  text,
  reviewed_by    uuid,
  reviewed_at    timestamptz(3),
  is_online      boolean NOT NULL DEFAULT false,
  last_latitude  double precision,
  last_longitude double precision,
  last_seen_at   timestamptz(3),
  created_at     timestamptz(3) NOT NULL DEFAULT now(),
  updated_at     timestamptz(3) NOT NULL DEFAULT now()
);
-- One profile per account, also when the form is submitted twice at once.
CREATE UNIQUE INDEX delivery_partners_user_id_key ON delivery.delivery_partners (user_id);
CREATE INDEX delivery_partners_status_created_at_idx ON delivery.delivery_partners (status, created_at DESC);
-- Who can take an order right now.
CREATE INDEX delivery_partners_available_idx ON delivery.delivery_partners (last_seen_at)
  WHERE is_online AND status = 'ACTIVE';
CREATE TRIGGER delivery_partners_touch BEFORE UPDATE ON delivery.delivery_partners
  FOR EACH ROW EXECUTE FUNCTION shared.touch_updated_at();

-- Only which upload it is; the private file itself belongs to media-service.
CREATE TABLE delivery.partner_documents (
  id              uuid PRIMARY KEY,
  partner_user_id uuid NOT NULL,
  kind            varchar(30) NOT NULL CHECK (kind IN ('ID_PROOF', 'DRIVING_LICENCE', 'VEHICLE_RC')),
  upload_id       uuid NOT NULL,
  content_type    text NOT NULL,
  created_at      timestamptz(3) NOT NULL DEFAULT now(),
  updated_at      timestamptz(3) NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX partner_documents_partner_user_id_kind_key ON delivery.partner_documents (partner_user_id, kind);
