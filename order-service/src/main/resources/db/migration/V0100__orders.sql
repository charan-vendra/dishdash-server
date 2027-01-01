CREATE SCHEMA IF NOT EXISTS orders;

-- The restaurant's and courier's details are a snapshot: an order keeps showing what was true when it was made.
CREATE TABLE orders.orders (
  id                   uuid PRIMARY KEY,
  number               serial NOT NULL,
  customer_id          uuid NOT NULL,
  restaurant_id        uuid NOT NULL,
  restaurant_name      text NOT NULL,
  restaurant_address   text NOT NULL DEFAULT '',
  restaurant_phone     text NOT NULL DEFAULT '',
  restaurant_latitude  double precision NOT NULL DEFAULT 0,
  restaurant_longitude double precision NOT NULL DEFAULT 0,
  courier_user_id      uuid,
  courier_name         text,
  courier_phone        text,
  courier_vehicle      text,
  courier_assigned_at  timestamptz(3),
  status               varchar(30) NOT NULL CHECK (status IN (
                         'PENDING_PAYMENT', 'PAYMENT_FAILED', 'PLACED', 'ACCEPTED', 'PREPARING', 'READY_FOR_PICKUP',
                         'PICKED_UP', 'DELIVERED', 'REJECTED', 'CANCELLED', 'REFUND_PENDING', 'REFUNDED')),
  payment_method       varchar(10) NOT NULL CHECK (payment_method IN ('COD', 'ONLINE')),
  subtotal             numeric(10,2) NOT NULL,
  delivery_fee         numeric(10,2) NOT NULL,
  platform_fee         numeric(10,2) NOT NULL,
  tax                  numeric(10,2) NOT NULL,
  total                numeric(10,2) NOT NULL,
  currency             varchar(3) NOT NULL DEFAULT 'INR',
  contact_name         text,
  contact_phone        text NOT NULL,
  address_line         text NOT NULL,
  landmark             text,
  address_latitude     double precision NOT NULL,
  address_longitude    double precision NOT NULL,
  distance_km          double precision NOT NULL,
  note                 text,
  status_reason        text,
  version              integer NOT NULL DEFAULT 1,
  created_at           timestamptz(3) NOT NULL DEFAULT now(),
  updated_at           timestamptz(3) NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX orders_number_key ON orders.orders (number);
CREATE INDEX orders_customer_id_created_at_idx ON orders.orders (customer_id, created_at DESC);
CREATE INDEX orders_restaurant_id_status_created_at_idx ON orders.orders (restaurant_id, status, created_at DESC);
CREATE INDEX orders_status_created_at_idx ON orders.orders (status, created_at DESC);
CREATE INDEX orders_courier_user_id_status_idx ON orders.orders (courier_user_id, status);
CREATE TRIGGER orders_touch BEFORE UPDATE ON orders.orders FOR EACH ROW EXECUTE FUNCTION shared.touch_updated_at();

CREATE TABLE orders.order_items (
  id           uuid PRIMARY KEY,
  order_id     uuid NOT NULL REFERENCES orders.orders (id) ON DELETE CASCADE,
  menu_item_id uuid NOT NULL,
  name         text NOT NULL,
  variant_name text,
  food_type    text NOT NULL,
  quantity     integer NOT NULL,
  unit_price   numeric(10,2) NOT NULL,
  add_ons      jsonb NOT NULL DEFAULT '[]',
  line_total   numeric(10,2) NOT NULL
);
CREATE INDEX order_items_order_id_idx ON orders.order_items (order_id);

CREATE TABLE orders.order_status_history (
  id          uuid PRIMARY KEY,
  order_id    uuid NOT NULL REFERENCES orders.orders (id) ON DELETE CASCADE,
  from_status varchar(30),
  to_status   varchar(30) NOT NULL,
  actor_type  text NOT NULL,
  actor_id    uuid,
  reason      text,
  at          timestamptz(3) NOT NULL DEFAULT now()
);
CREATE INDEX order_status_history_order_id_at_idx ON orders.order_status_history (order_id, at);

CREATE TABLE orders.idempotency_keys (
  user_id      uuid NOT NULL,
  key          text NOT NULL,
  request_hash text NOT NULL,
  order_id     uuid NOT NULL,
  created_at   timestamptz(3) NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, key)
);
