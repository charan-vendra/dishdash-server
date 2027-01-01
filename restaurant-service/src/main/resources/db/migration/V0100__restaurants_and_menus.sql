CREATE SCHEMA IF NOT EXISTS restaurants;
CREATE SCHEMA IF NOT EXISTS catalog;

CREATE TABLE restaurants.restaurants (
  id                uuid PRIMARY KEY,
  owner_user_id     uuid NOT NULL,
  name              text NOT NULL,
  description       text,
  phone             text NOT NULL,
  email             text,
  address_line      text NOT NULL,
  landmark          text NOT NULL,
  area              text NOT NULL,
  city              text NOT NULL,
  pincode           text NOT NULL,
  latitude          numeric(9,6) NOT NULL,
  longitude         numeric(9,6) NOT NULL,
  cuisines          varchar(255)[] NOT NULL DEFAULT '{}',
  is_pure_veg       boolean NOT NULL DEFAULT false,
  prep_time_minutes integer NOT NULL DEFAULT 20,
  status            varchar(30) NOT NULL DEFAULT 'PENDING_VERIFICATION'
                    CHECK (status IN ('PENDING_VERIFICATION', 'ACTIVE', 'REJECTED', 'SUSPENDED')),
  status_reason     text,
  is_open           boolean NOT NULL DEFAULT false,
  reviewed_at       timestamptz(3),
  reviewed_by       uuid,
  created_at        timestamptz(3) NOT NULL DEFAULT now(),
  updated_at        timestamptz(3) NOT NULL DEFAULT now()
);
-- One restaurant per owner, also when the form is submitted twice at once.
CREATE UNIQUE INDEX restaurants_owner_user_id_key ON restaurants.restaurants (owner_user_id);
CREATE INDEX restaurants_status_city_idx ON restaurants.restaurants (status, city);
CREATE INDEX restaurants_status_created_at_idx ON restaurants.restaurants (status, created_at);
CREATE TRIGGER restaurants_touch BEFORE UPDATE ON restaurants.restaurants
  FOR EACH ROW EXECUTE FUNCTION shared.touch_updated_at();

CREATE TABLE restaurants.restaurant_hours (
  id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  restaurant_id uuid NOT NULL REFERENCES restaurants.restaurants (id) ON DELETE CASCADE,
  day_of_week   integer NOT NULL,
  opens_at      text NOT NULL,
  closes_at     text NOT NULL,
  is_closed     boolean NOT NULL DEFAULT false
);
CREATE UNIQUE INDEX restaurant_hours_restaurant_id_day_of_week_key
  ON restaurants.restaurant_hours (restaurant_id, day_of_week);

CREATE TABLE catalog.menu_categories (
  id            uuid PRIMARY KEY,
  restaurant_id uuid NOT NULL,
  name          text NOT NULL,
  sort_order    integer NOT NULL DEFAULT 0,
  is_active     boolean NOT NULL DEFAULT true,
  created_at    timestamptz(3) NOT NULL DEFAULT now()
);
CREATE INDEX menu_categories_restaurant_id_sort_order_idx ON catalog.menu_categories (restaurant_id, sort_order);

CREATE TABLE catalog.menu_items (
  id            uuid PRIMARY KEY,
  restaurant_id uuid NOT NULL,
  category_id   uuid NOT NULL REFERENCES catalog.menu_categories (id) ON DELETE CASCADE,
  name          text NOT NULL,
  description   text,
  price         numeric(10,2) NOT NULL,
  currency      varchar(3) NOT NULL DEFAULT 'INR',
  food_type     varchar(10) NOT NULL CHECK (food_type IN ('VEG', 'NON_VEG', 'EGG')),
  is_available  boolean NOT NULL DEFAULT true,
  image_url     text,
  sort_order    integer NOT NULL DEFAULT 0,
  created_at    timestamptz(3) NOT NULL DEFAULT now(),
  updated_at    timestamptz(3) NOT NULL DEFAULT now()
);
CREATE INDEX menu_items_restaurant_id_category_id_sort_order_idx
  ON catalog.menu_items (restaurant_id, category_id, sort_order);
CREATE INDEX menu_items_category_id_idx ON catalog.menu_items (category_id);
CREATE TRIGGER menu_items_touch BEFORE UPDATE ON catalog.menu_items
  FOR EACH ROW EXECUTE FUNCTION shared.touch_updated_at();

CREATE TABLE catalog.menu_item_variants (
  id         uuid PRIMARY KEY,
  item_id    uuid NOT NULL REFERENCES catalog.menu_items (id) ON DELETE CASCADE,
  name       text NOT NULL,
  price      numeric(10,2) NOT NULL,
  sort_order integer NOT NULL DEFAULT 0
);
CREATE INDEX menu_item_variants_item_id_idx ON catalog.menu_item_variants (item_id);

CREATE TABLE catalog.menu_add_ons (
  id           uuid PRIMARY KEY,
  item_id      uuid NOT NULL REFERENCES catalog.menu_items (id) ON DELETE CASCADE,
  name         text NOT NULL,
  price        numeric(10,2) NOT NULL,
  is_available boolean NOT NULL DEFAULT true,
  sort_order   integer NOT NULL DEFAULT 0
);
CREATE INDEX menu_add_ons_item_id_idx ON catalog.menu_add_ons (item_id);
