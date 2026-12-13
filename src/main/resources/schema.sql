-- StayHub database schema (SQLite). Money is stored as integer minor units (piasters), dates as ISO text.
CREATE TABLE IF NOT EXISTS hotels (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  name TEXT NOT NULL,
  city TEXT NOT NULL,
  address TEXT,
  star_rating INTEGER NOT NULL DEFAULT 3 CHECK (star_rating BETWEEN 1 AND 5),
  description TEXT,
  status TEXT NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','ACTIVE','SUSPENDED','REJECTED','CLOSED')),
  policy_type TEXT NOT NULL DEFAULT 'MODERATE' CHECK (policy_type IN ('FLEXIBLE','MODERATE','STRICT','NON_REFUNDABLE')),
  free_cancellation_hours INTEGER NOT NULL DEFAULT 72 CHECK (free_cancellation_hours >= 0),
  penalty_percent INTEGER NOT NULL DEFAULT 50 CHECK (penalty_percent BETWEEN 0 AND 100)
);
CREATE TABLE IF NOT EXISTS users (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  name TEXT NOT NULL,
  email TEXT NOT NULL UNIQUE,
  phone TEXT,
  password_hash TEXT NOT NULL,
  role TEXT NOT NULL CHECK (role IN ('GUEST','RECEPTIONIST','HOUSEKEEPING','MANAGER','SUPPORT','ADMIN')),
  active INTEGER NOT NULL DEFAULT 1,
  national_id TEXT,
  hotel_id INTEGER REFERENCES hotels(id)
);
CREATE TABLE IF NOT EXISTS amenities (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL UNIQUE);
CREATE TABLE IF NOT EXISTS hotel_amenities (
  hotel_id INTEGER NOT NULL REFERENCES hotels(id), amenity_id INTEGER NOT NULL REFERENCES amenities(id),
  PRIMARY KEY (hotel_id, amenity_id)
);
CREATE TABLE IF NOT EXISTS room_types (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  hotel_id INTEGER NOT NULL REFERENCES hotels(id),
  name TEXT NOT NULL,
  capacity INTEGER NOT NULL CHECK (capacity > 0),
  base_price_minor INTEGER NOT NULL CHECK (base_price_minor > 0),
  UNIQUE (hotel_id, name)
);
CREATE TABLE IF NOT EXISTS seasonal_rates (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  room_type_id INTEGER NOT NULL REFERENCES room_types(id),
  from_date TEXT NOT NULL, to_date TEXT NOT NULL, price_minor INTEGER NOT NULL CHECK (price_minor > 0),
  CHECK (to_date >= from_date)
);
CREATE TABLE IF NOT EXISTS rooms (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  hotel_id INTEGER NOT NULL REFERENCES hotels(id),
  room_type_id INTEGER NOT NULL REFERENCES room_types(id),
  number TEXT NOT NULL,
  floor INTEGER NOT NULL DEFAULT 0,
  cleaning_status TEXT NOT NULL DEFAULT 'CLEAN' CHECK (cleaning_status IN ('CLEAN','DIRTY','CLEANING','OUT_OF_SERVICE')),
  occupied INTEGER NOT NULL DEFAULT 0,
  active INTEGER NOT NULL DEFAULT 1,
  UNIQUE (hotel_id, number)
);
CREATE TABLE IF NOT EXISTS extra_services (
  id INTEGER PRIMARY KEY AUTOINCREMENT, hotel_id INTEGER NOT NULL REFERENCES hotels(id),
  name TEXT NOT NULL, price_minor INTEGER NOT NULL CHECK (price_minor >= 0), active INTEGER NOT NULL DEFAULT 1
);
CREATE TABLE IF NOT EXISTS promotions (
  id INTEGER PRIMARY KEY AUTOINCREMENT, hotel_id INTEGER NOT NULL REFERENCES hotels(id),
  code TEXT NOT NULL, discount_percent INTEGER NOT NULL CHECK (discount_percent BETWEEN 1 AND 100),
  valid_from TEXT NOT NULL, valid_to TEXT NOT NULL, active INTEGER NOT NULL DEFAULT 1,
  UNIQUE (hotel_id, code), CHECK (valid_to >= valid_from)
);
CREATE TABLE IF NOT EXISTS reservations (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  guest_id INTEGER NOT NULL REFERENCES users(id),
  hotel_id INTEGER NOT NULL REFERENCES hotels(id),
  check_in TEXT NOT NULL, check_out TEXT NOT NULL,
  guest_count INTEGER NOT NULL CHECK (guest_count > 0),
  status TEXT NOT NULL CHECK (status IN ('PENDING','CONFIRMED','CHECKED_IN','COMPLETED','CANCELLED','EXPIRED','NO_SHOW')),
  hold_expires_at TEXT,
  total_minor INTEGER NOT NULL CHECK (total_minor >= 0),
  source TEXT NOT NULL DEFAULT 'ONLINE' CHECK (source IN ('ONLINE','WALK_IN')),
  policy_type TEXT NOT NULL, free_cancellation_hours INTEGER NOT NULL, penalty_percent INTEGER NOT NULL,
  promo_code TEXT, special_requests TEXT,
  created_at TEXT NOT NULL,
  CHECK (check_out > check_in)
);
CREATE TABLE IF NOT EXISTS reservation_rooms (
  reservation_id INTEGER NOT NULL REFERENCES reservations(id),
  room_id INTEGER NOT NULL REFERENCES rooms(id),
  nightly_rate_minor INTEGER NOT NULL CHECK (nightly_rate_minor > 0),
  PRIMARY KEY (reservation_id, room_id)
);
CREATE TABLE IF NOT EXISTS payments (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  reservation_id INTEGER NOT NULL REFERENCES reservations(id),
  amount_minor INTEGER NOT NULL, method TEXT,
  type TEXT NOT NULL CHECK (type IN ('CHARGE','REFUND')),
  status TEXT NOT NULL CHECK (status IN ('PENDING','APPROVED','DECLINED')),
  paid_at TEXT, gateway_ref TEXT
);
CREATE TABLE IF NOT EXISTS invoices (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  reservation_id INTEGER NOT NULL UNIQUE REFERENCES reservations(id),
  tax_minor INTEGER NOT NULL DEFAULT 0, total_minor INTEGER NOT NULL DEFAULT 0, finalized INTEGER NOT NULL DEFAULT 0
);
CREATE TABLE IF NOT EXISTS invoice_lines (
  id INTEGER PRIMARY KEY AUTOINCREMENT, invoice_id INTEGER NOT NULL REFERENCES invoices(id),
  description TEXT NOT NULL, amount_minor INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS maintenance_issues (
  id INTEGER PRIMARY KEY AUTOINCREMENT, room_id INTEGER NOT NULL REFERENCES rooms(id), description TEXT NOT NULL,
  status TEXT NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN','CLOSED')), reported_by INTEGER REFERENCES users(id), reported_at TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS reviews (
  id INTEGER PRIMARY KEY AUTOINCREMENT, reservation_id INTEGER NOT NULL UNIQUE REFERENCES reservations(id),
  hotel_id INTEGER NOT NULL REFERENCES hotels(id), guest_id INTEGER NOT NULL REFERENCES users(id),
  rating INTEGER NOT NULL CHECK (rating BETWEEN 1 AND 5), comment TEXT, hidden INTEGER NOT NULL DEFAULT 0, manager_reply TEXT
);
CREATE TABLE IF NOT EXISTS complaints (
  id INTEGER PRIMARY KEY AUTOINCREMENT, reservation_id INTEGER NOT NULL REFERENCES reservations(id),
  guest_id INTEGER NOT NULL REFERENCES users(id), agent_id INTEGER REFERENCES users(id),
  text TEXT NOT NULL,
  status TEXT NOT NULL DEFAULT 'SUBMITTED' CHECK (status IN ('SUBMITTED','ASSIGNED','IN_REVIEW','REFUND_PROCESSING','RESOLVED','CLOSED')),
  resolution TEXT, created_at TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS notifications (
  id INTEGER PRIMARY KEY AUTOINCREMENT, user_id INTEGER NOT NULL REFERENCES users(id),
  type TEXT NOT NULL CHECK (type IN ('CONFIRMATION','CANCELLATION','MODIFICATION','REMINDER','DECISION','PENALTY')),
  message TEXT NOT NULL, sent_at TEXT, delivered INTEGER NOT NULL DEFAULT 0
);
CREATE TABLE IF NOT EXISTS audit_log (
  id INTEGER PRIMARY KEY AUTOINCREMENT, user_id INTEGER, action TEXT NOT NULL, entity_ref TEXT, at TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS platform_settings (
  id INTEGER PRIMARY KEY CHECK (id = 1), tax_rate TEXT NOT NULL DEFAULT '14.00', commission_rate TEXT NOT NULL DEFAULT '10.00'
);
INSERT OR IGNORE INTO platform_settings (id, tax_rate, commission_rate) VALUES (1, '14.00', '10.00');

-- Indexes that support CON-3 (search and overlap checks)
CREATE INDEX IF NOT EXISTS idx_hotels_city ON hotels (city, status);
CREATE INDEX IF NOT EXISTS idx_rooms_type ON rooms (hotel_id, room_type_id, active);
CREATE INDEX IF NOT EXISTS idx_rr_room ON reservation_rooms (room_id);
CREATE INDEX IF NOT EXISTS idx_res_dates ON reservations (status, check_in, check_out);
CREATE INDEX IF NOT EXISTS idx_res_guest ON reservations (guest_id);
CREATE INDEX IF NOT EXISTS idx_res_hold ON reservations (status, hold_expires_at);
