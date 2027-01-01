CREATE SCHEMA IF NOT EXISTS payments;

CREATE TABLE payments.payments (
  id                  uuid PRIMARY KEY,
  order_id            uuid NOT NULL,
  customer_id         uuid NOT NULL,
  amount              numeric(10,2) NOT NULL,
  currency            varchar(3) NOT NULL DEFAULT 'INR',
  provider            text NOT NULL,
  provider_ref        text NOT NULL,
  status              varchar(30) NOT NULL DEFAULT 'CREATED'
                      CHECK (status IN ('CREATED', 'SUCCEEDED', 'FAILED', 'REFUND_REQUIRED', 'REFUND_REQUESTED',
                                        'REFUNDED', 'REFUND_FAILED')),
  failure_reason      text,
  gateway_payment_id  text,
  intent_uri          text,
  refund_token        text,
  refund_requested_at timestamptz(3),
  settled_at          timestamptz(3),
  created_at          timestamptz(3) NOT NULL DEFAULT now(),
  updated_at          timestamptz(3) NOT NULL DEFAULT now()
);
-- One payment per order, also when the app starts it twice at once.
CREATE UNIQUE INDEX payments_order_id_key ON payments.payments (order_id);
CREATE UNIQUE INDEX payments_provider_ref_key ON payments.payments (provider_ref);
CREATE INDEX payments_customer_id_created_at_idx ON payments.payments (customer_id, created_at DESC);
CREATE INDEX payments_created_at_idx ON payments.payments (created_at DESC);
-- What the background jobs look for.
CREATE INDEX payments_unfinished_idx ON payments.payments (status, updated_at)
  WHERE status IN ('CREATED', 'REFUND_REQUIRED', 'REFUND_REQUESTED');
CREATE TRIGGER payments_touch BEFORE UPDATE ON payments.payments
  FOR EACH ROW EXECUTE FUNCTION shared.touch_updated_at();
