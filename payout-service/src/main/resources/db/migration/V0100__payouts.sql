CREATE SCHEMA IF NOT EXISTS payouts;

CREATE TABLE payouts.payout_accounts (
  id                 uuid PRIMARY KEY,
  beneficiary_type   varchar(30) NOT NULL CHECK (beneficiary_type IN ('RESTAURANT', 'COURIER')),
  beneficiary_id     uuid NOT NULL,
  holder_name        text NOT NULL,
  method             varchar(30) NOT NULL CHECK (method IN ('BANK', 'UPI')),
  account_number_enc text,
  account_last4      text,
  ifsc               text,
  upi_id             text,
  status             varchar(30) NOT NULL DEFAULT 'PENDING_VERIFICATION'
                     CHECK (status IN ('PENDING_VERIFICATION', 'VERIFIED', 'REJECTED')),
  status_reason      text,
  reviewed_by        uuid,
  reviewed_at        timestamptz(3),
  created_at         timestamptz(3) NOT NULL DEFAULT now(),
  updated_at         timestamptz(3) NOT NULL DEFAULT now()
);
CREATE INDEX payout_accounts_status_created_at_idx ON payouts.payout_accounts (status, created_at DESC);
CREATE UNIQUE INDEX payout_accounts_beneficiary_type_beneficiary_id_key
  ON payouts.payout_accounts (beneficiary_type, beneficiary_id);
CREATE TRIGGER payout_accounts_touch BEFORE UPDATE ON payouts.payout_accounts
  FOR EACH ROW EXECUTE FUNCTION shared.touch_updated_at();

CREATE TABLE payouts.payouts (
  id               uuid PRIMARY KEY,
  beneficiary_type varchar(30) NOT NULL CHECK (beneficiary_type IN ('RESTAURANT', 'COURIER')),
  beneficiary_id   uuid NOT NULL,
  amount           numeric(10,2) NOT NULL,
  currency         varchar(3) NOT NULL DEFAULT 'INR',
  status           varchar(30) NOT NULL DEFAULT 'PROCESSING'
                   CHECK (status IN ('PROCESSING', 'PAID', 'FAILED', 'REVERSED')),
  provider         text NOT NULL,
  failure_reason   text,
  bank_reference   text,
  submitted_at     timestamptz(3),
  paid_at          timestamptz(3),
  created_at       timestamptz(3) NOT NULL DEFAULT now(),
  updated_at       timestamptz(3) NOT NULL DEFAULT now()
);
CREATE INDEX payouts_beneficiary_type_beneficiary_id_created_at_idx
  ON payouts.payouts (beneficiary_type, beneficiary_id, created_at DESC);
CREATE INDEX payouts_status_created_at_idx ON payouts.payouts (status, created_at);
CREATE TRIGGER payouts_touch BEFORE UPDATE ON payouts.payouts
  FOR EACH ROW EXECUTE FUNCTION shared.touch_updated_at();

-- The ledger. payout_id is null while the money is still owed.
CREATE TABLE payouts.earnings (
  id                 uuid PRIMARY KEY,
  order_id           uuid NOT NULL,
  order_number       integer NOT NULL,
  beneficiary_type   varchar(30) NOT NULL CHECK (beneficiary_type IN ('RESTAURANT', 'COURIER')),
  beneficiary_id     uuid NOT NULL,
  gross              numeric(10,2) NOT NULL,
  commission_percent numeric(5,2) NOT NULL,
  commission         numeric(10,2) NOT NULL,
  net                numeric(10,2) NOT NULL,
  payout_id          uuid REFERENCES payouts.payouts (id),
  created_at         timestamptz(3) NOT NULL DEFAULT now()
);
CREATE INDEX earnings_beneficiary_type_beneficiary_id_payout_id_idx
  ON payouts.earnings (beneficiary_type, beneficiary_id, payout_id);
CREATE INDEX earnings_payout_id_idx ON payouts.earnings (payout_id);
-- An order earns each side once, however often we hear that it was delivered.
CREATE UNIQUE INDEX earnings_order_id_beneficiary_type_key ON payouts.earnings (order_id, beneficiary_type);
