import assert from 'node:assert/strict';
import { execFileSync, spawn } from 'node:child_process';
import { randomInt, randomUUID } from 'node:crypto';
import { after, before, beforeEach, test } from 'node:test';
import { setTimeout as sleep } from 'node:timers/promises';
import { io } from 'socket.io-client';
import { checked, problems, spec } from './contract.mjs';

/**
 * THE WHOLE PRODUCT, AS THE APPS USE IT.
 *
 * Plays a customer, a restaurant, a delivery partner and the admin team through a complete order against the running system,
 * using only HTTP and sockets through the gateway: sign-in by the SMS code printed in the log, onboarding, photo and document
 * uploads, an online payment, the delivery, push notifications, live updates, earnings and a payout. Every answer is checked
 * against openapi.json.
 *
 * Needs `docker compose up -d --wait`. It makes new people each time, so it can be run again and again.
 */
const BASE = process.env.BASE_URL ?? 'http://localhost:3000';
const ADMIN = {
  email: process.env.SEED_ADMIN_EMAIL ?? 'admin@dishdash.local',
  password: process.env.SEED_ADMIN_PASSWORD ?? 'dishdash-local-admin',
};
const ROOT = new URL('..', import.meta.url).pathname;
const SERVICES = [
  'gateway-server', 'identity-service', 'restaurant-service', 'order-service', 'payment-service', 'payout-service',
  'delivery-service', 'notification-service', 'media-service', 'audit-service', 'realtime-service',
];
const PNG = Buffer.concat([Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]), Buffer.alloc(80, 5)]);

// Somewhere of our own each run, so that earlier restaurants and partners are not in the way.
const LAT = 16 + Math.random() / 2;
const KITCHEN = { latitude: LAT, longitude: 80.648 };
const NEARBY = { latitude: LAT + 0.014, longitude: 80.648 };
const HOME = { latitude: LAT + 0.017, longitude: 80.648 };
const phone = () => `9${String(randomInt(1e9)).padStart(9, '0')}`;

// ── the services' logs

const log = [];
let logs;
const sockets = [];

before(async () => {
  logs = spawn('docker', ['compose', 'logs', '-f', '--no-color', '--tail', '0', ...SERVICES], { cwd: ROOT });
  let rest = '';
  logs.stdout.on('data', (d) => {
    const parts = (rest + d).split('\n');
    rest = parts.pop();
    log.push(...parts);
  });
  await sleep(1500);
});
after(() => {
  sockets.forEach((s) => s.close());
  logs.kill();
});

/** All these people share one address, so without this the sign-in limits (correctly) stop the test. */
beforeEach(() => {
  const script = "for _, k in ipairs(redis.call('KEYS', 'rl:*')) do redis.call('DEL', k) end";
  execFileSync('docker', ['compose', 'exec', '-T', 'redis', 'redis-cli', 'EVAL', script, '0'], { cwd: ROOT });
});

async function eventually(what, fn, ms = 20_000) {
  const end = Date.now() + ms;
  for (;;) {
    const v = await fn();
    if (v) return v;
    if (Date.now() > end) throw new Error(`Timed out waiting for ${what}`);
    await sleep(150);
  }
}
const logged = (re) =>
  eventually(`the log line ${re}`, () => {
    for (const line of log) {
      const m = re.exec(line);
      if (m) return m;
    }
  });

// ── HTTP, as the apps' clients do it

async function call(method, path, { token, body, headers } = {}) {
  const res = await fetch(BASE + path, {
    method,
    headers: {
      ...(body !== undefined && { 'content-type': 'application/json' }),
      ...(token && { authorization: `Bearer ${token}` }),
      ...headers,
    },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const text = await res.text();
  let json;
  try {
    json = JSON.parse(text);
  } catch {
    /* not JSON */
  }
  return { status: res.status, json, text };
}
async function ok(method, path, options = {}, status = 200) {
  const r = await call(method, path, options);
  assert.equal(r.status, status, `${method} ${path} -> ${r.status} (wanted ${status}): ${r.text.slice(0, 300)}`);
  assert.deepEqual(problems(method, path, status, r.json), [], `${method} ${path} does not match openapi.json`);
  return r.json;
}
async function refused(method, path, options, status, code) {
  const r = await call(method, path, options);
  assert.equal(r.status, status, r.text);
  assert.equal(r.json.error.code, code);
}

/** Signs in the way a phone does: ask for a code, read it from the "SMS", send it back. */
async function signIn(number, userType) {
  await ok('POST', '/api/v1/auth/otp/request', { body: { phone: number, userType } }, 202);
  const [, code] = await logged(new RegExp(`\\[DEV SMS\\] to=\\+91${number} text="(\\d{6})`));
  const r = await ok('POST', '/api/v1/auth/otp/verify', { body: { phone: number, userType, code } });
  assert.equal(r.isNewUser, true);
  return r.accessToken;
}

const adminLogin = async (email, password) =>
  (await ok('POST', '/api/v1/admin/auth/login', { body: { email, password } })).accessToken;

/** Invites a colleague, who sets a password through the link and signs in. */
async function colleague(superAdmin, roleKey) {
  const email = `${roleKey.toLowerCase()}-${randomUUID().slice(0, 8)}@dishdash.local`;
  const { setupLink } = await ok(
    'POST', '/api/v1/admin/staff', { token: superAdmin, body: { email, name: 'Colleague', roleKeys: [roleKey] } }, 201);
  const password = `pw-${randomUUID()}`;
  await ok(
    'POST', '/api/v1/admin/auth/password-reset/confirm',
    { body: { token: new URL(setupLink).searchParams.get('token'), newPassword: password } }, 204);
  return adminLogin(email, password);
}

/** Photo or document: ask for an address, send the bytes there, say it is done. */
async function upload(token, purpose) {
  const made = await ok(
    'POST', '/api/v1/uploads', { token, body: { purpose, contentType: 'image/png', sizeBytes: PNG.length } }, 201);
  const put = await fetch(made.upload.url, { method: 'PUT', headers: made.upload.headers, body: PNG });
  assert.equal(put.status, 204);
  const done = await ok('POST', `/api/v1/uploads/${made.id}/complete`, { token });
  return { id: made.id, url: done.url };
}
const download = async (url) => Buffer.from(await (await fetch(url)).arrayBuffer());

/** Connects a phone; returns everything it hears. */
const listen = (token) =>
  new Promise((resolve, reject) => {
    const heard = [];
    const s = io(`${BASE}/realtime`, { transports: ['websocket'], auth: { token }, reconnection: false });
    sockets.push(s);
    s.onAny((event, payload) => heard.push({ event, payload }));
    s.on('connect', () => resolve(heard));
    s.on('connect_error', reject);
  });

const address = (at) => ({ contactName: 'Ravi', contactPhone: '9848011111', addressLine: 'Flat 4B, Sai Residency', ...at });
const key = () => ({ 'Idempotency-Key': randomUUID().replace(/-/g, '') });

// ── the tests

test('every documented operation is served, and is closed to strangers', async () => {
  const open = [];
  for (const [path, operations] of Object.entries(spec.paths))
    for (const method of Object.keys(operations)) {
      const url = path.replace(/\{[^}]+\}/g, randomUUID());
      const r = await call(method.toUpperCase(), url, method === 'get' ? {} : { body: {} });
      assert.ok(!/^Cannot /.test(r.json?.error?.message ?? ''), `${method} ${path} is not served`);
      assert.ok(r.status < 500, `${method} ${path} -> ${r.status}`);
      if (r.status !== 401) open.push(`${method} ${path}`);
    }
  assert.deepEqual(open.sort(), [
    'get /api/v1/uploads/local/file',
    'post /api/v1/admin/auth/login',
    'post /api/v1/admin/auth/password-reset/confirm',
    'post /api/v1/admin/auth/password-reset/request',
    'post /api/v1/auth/otp/request',
    'post /api/v1/auth/otp/verify',
    'post /api/v1/auth/refresh',
    'post /api/v1/payments/return',
    'post /api/v1/payments/webhook',
    'post /api/v1/payouts/webhook',
    'put /api/v1/uploads/local',
  ]);
});

test('a socket needs a valid token', async () => {
  await assert.rejects(listen('garbage'), /UNAUTHORIZED/);
});

test('a customer order from sign-up to delivery, and everyone is paid', async () => {
  // ── the team
  const superAdmin = await adminLogin(ADMIN.email, ADMIN.password);
  const ops = await colleague(superAdmin, 'DELIVERY_OPERATIONS_ADMIN');
  const finance = await colleague(superAdmin, 'FINANCE_ADMIN');

  // ── three people sign in by SMS code
  const owner = await signIn(phone(), 'RESTAURANT_STAFF');
  const courier = await signIn(phone(), 'DELIVERY_PARTNER');
  const customer = await signIn(phone(), 'CUSTOMER');
  assert.equal((await ok('GET', '/api/v1/auth/me', { token: customer })).name, null);
  await ok('PATCH', '/api/v1/auth/me', { token: customer, body: { name: 'Ravi Kumar' } });
  for (const token of [owner, courier, customer])
    await ok('POST', '/api/v1/devices',
      { token, body: { token: `ExponentPushToken[${randomUUID()}]`, platform: 'android', locale: 'en' } }, 204);

  // ── the restaurant joins: profile, approval, open, menu with a real photo
  const name = `Kalyani ${randomUUID().slice(0, 8)}`;
  const restaurant = await ok('POST', '/api/v1/restaurant/profile', {
    token: owner,
    body: {
      name, description: 'Dum biryani, the Vijayawada way', phone: '98480 22338', addressLine: '12-4-5, Eluru Road',
      landmark: 'Opp. Benz Circle flyover', area: 'Benz Circle', city: 'Vijayawada', pincode: '520010', ...KITCHEN,
      cuisines: ['Biryani', 'Andhra Meals'], isPureVeg: false, prepTimeMinutes: 25,
    },
  }, 201);
  await ok('POST', `/api/v1/admin/restaurants/${restaurant.id}/approve`, { token: superAdmin });
  await ok('PUT', '/api/v1/restaurant/open', { token: owner, body: { isOpen: true } });
  const category = await ok('POST', '/api/v1/restaurant/menu/categories', { token: owner, body: { name: 'Mains' } }, 201);
  const photo = await upload(owner, 'menu-image');
  const item = await ok('POST', '/api/v1/restaurant/menu/items', {
    token: owner,
    body: { categoryId: category.id, name: 'Idli', price: '40', foodType: 'VEG', imageUrl: photo.url },
  }, 201);
  assert.equal(item.imageUrl, photo.url);
  assert.ok((await download(photo.url)).equals(PNG));

  // ── the delivery partner joins: profile, private documents, approval, online
  const partner = await ok('POST', '/api/v1/delivery/profile', {
    token: courier,
    body: { name: 'Suresh Kumar', phone: '9848022338', vehicleType: 'SCOOTER', vehicleNumber: 'AP39AB1234' },
  }, 201);
  for (const kind of ['ID_PROOF', 'DRIVING_LICENCE', 'VEHICLE_RC']) {
    const doc = await upload(courier, 'partner-document');
    assert.equal(doc.url, null, 'private: no public address');
    await ok('PUT', `/api/v1/delivery/documents/${kind}`, { token: courier, body: { uploadId: doc.id } });
  }
  const view = await ok('GET', `/api/v1/admin/delivery-partners/${partner.id}/documents/ID_PROOF/view`, { token: ops });
  assert.ok((await download(view.url)).equals(PNG));
  await ok('POST', `/api/v1/admin/delivery-partners/${partner.id}/approve`, { token: ops });
  await ok('PUT', '/api/v1/delivery/online', { token: courier, body: { isOnline: true, ...NEARBY } });

  // ── the customer finds the restaurant, orders and pays
  const customerHears = await listen(customer);
  const courierHears = await listen(courier);
  const found = await ok(
    'GET', `/api/v1/discovery/restaurants?lat=${HOME.latitude}&lng=${HOME.longitude}`, { token: customer });
  assert.ok(found.items.some((r) => r.id === restaurant.id));
  await ok('GET', `/api/v1/discovery/restaurants/${restaurant.id}`, { token: customer });
  const lines = [{ itemId: item.id, quantity: 2 }];
  await ok('POST', '/api/v1/orders/quote', { token: customer, body: { restaurantId: restaurant.id, lines, ...HOME } });
  const wanted = { restaurantId: restaurant.id, lines, paymentMethod: 'ONLINE', address: address(HOME) };
  await refused('POST', '/api/v1/orders', { token: customer, headers: key(), body: { ...wanted, paymentMethod: 'COD' } },
    400, 'CASH_ON_DELIVERY_UNAVAILABLE');
  const order = await ok('POST', '/api/v1/orders', { token: customer, headers: key(), body: wanted }, 201);
  assert.equal(order.status, 'PENDING_PAYMENT');
  const kitchenSees = async () => (await ok('GET', '/api/v1/restaurant/orders', { token: owner })).items;
  assert.equal((await kitchenSees()).length, 0, 'not before it is paid');
  await ok('POST', `/api/v1/payments/orders/${order.id}/start`, { token: customer });
  await ok('POST', `/api/v1/payments/orders/${order.id}/simulate/success`, { token: customer });
  await logged(new RegExp(`\\[DEV PUSH\\] restaurant: New order #${order.number}\\b`));
  await eventually('a live update to the customer',
    () => customerHears.some((h) => h.event === 'order.updated' && h.payload.orderId === order.id));
  assert.equal((await kitchenSees()).length, 1);

  // ── the restaurant cooks, the partner delivers
  const kitchen = (step) => ok('POST', `/api/v1/restaurant/orders/${order.id}/${step}`, { token: owner });
  const ride = (step) => ok('POST', `/api/v1/delivery/jobs/${order.id}/${step}`, { token: courier });
  await kitchen('accept');
  await logged(/\[DEV PUSH\] delivery: New order near you/);
  await eventually('a live nudge to the partner', () => courierHears.some((h) => h.event === 'jobs.changed'));
  const jobs = await ok('GET', '/api/v1/delivery/jobs/available', { token: courier });
  assert.ok(jobs.items.some((j) => j.id === order.id));
  await ride('claim');
  await kitchen('preparing');
  await kitchen('ready');
  await logged(/\[DEV PUSH\] delivery: Order is ready for pickup/);
  await ride('pickup');
  await ok('PUT', '/api/v1/delivery/location', { token: courier, body: NEARBY });
  const tracking = await ok('GET', `/api/v1/tracking/orders/${order.id}`, { token: customer });
  assert.ok(JSON.stringify(tracking).includes(String(NEARBY.longitude)));
  await ride('deliver');
  await logged(/\[DEV PUSH\] customer: Delivered/);
  await eventually('a live "delivered"', () => customerHears.some((h) => h.payload.status === 'DELIVERED'));
  const final = await ok('GET', `/api/v1/orders/${order.id}`, { token: customer });
  assert.equal(final.status, 'DELIVERED');
  assert.equal(final.courierName, 'Suresh Kumar');

  // ── everyone has earned their share
  const earned = (who, token) =>
    eventually(`the ${who} earning`, async () => {
      const s = await ok('GET', `/api/v1/${who}/payouts/summary`, { token });
      return Number(s.owed) > 0 && Number(s.owed);
    });
  const owed = await earned('restaurant', owner);
  assert.equal(owed.toFixed(2), (Number(final.subtotal) * 0.9).toFixed(2));
  assert.equal((await earned('delivery', courier)).toFixed(2), (Number(final.deliveryFee) * 0.95).toFixed(2));
  await ok('GET', '/api/v1/restaurant/payouts/earnings', { token: owner });

  // ── a bank account, verified by finance, and the daily payout
  const account = await ok('PUT', '/api/v1/restaurant/payouts/account', {
    token: owner,
    body: { holderName: 'Kalyani Biryani House', method: 'BANK', accountNumber: '123456789012', ifsc: 'SBIN0001234' },
  });
  await ok('POST', `/api/v1/admin/payouts/accounts/${account.id}/verify`, { token: finance });
  // One order is far below the 3,000 minimum, so top the ledger up.
  execFileSync('docker', ['compose', 'exec', '-T', 'postgres', 'psql', '-U', 'dishdash', '-d', 'payout', '-c',
    `INSERT INTO payouts.earnings (id, order_id, order_number, beneficiary_type, beneficiary_id, gross, commission_percent,
       commission, net) VALUES (gen_random_uuid(), gen_random_uuid(), 99999, 'RESTAURANT', '${restaurant.id}', 3200, 0, 0, 3200)`,
  ], { cwd: ROOT });
  const run = await ok('POST', '/api/v1/admin/payouts/run', { token: finance });
  assert.ok(run.started >= 1);
  const history = async () => (await ok('GET', '/api/v1/restaurant/payouts/history', { token: owner })).items[0];
  const payout = await history();
  assert.equal(payout.status, 'PROCESSING');
  // The callback only names the payout; the server asks the provider what really happened.
  await ok('POST', '/api/v1/payouts/webhook', { body: { payoutId: payout.id, event: 'TRANSFER_SUCCESS' } });
  const paid = await eventually('the payout to be paid', async () => {
    const p = await history();
    return p.status === 'PAID' && p;
  });
  assert.equal(paid.amount, (owed + 3200).toFixed(2));

  // ── the back office sees it all
  for (const path of ['customers', 'restaurants', 'delivery-partners', 'orders', 'staff', 'roles', 'ops/live'])
    await ok('GET', `/api/v1/admin/${path}`, { token: superAdmin });
  for (const path of ['payments', 'payments/summary', 'payouts', 'payouts/accounts', 'payouts/manual'])
    await ok('GET', `/api/v1/admin/${path}`, { token: finance });
  await ok('GET', `/api/v1/admin/orders/${order.id}`, { token: superAdmin });
  const audited = await eventually('the audit trail', async () => {
    const r = await ok('GET', '/api/v1/admin/audit-logs', { token: superAdmin });
    return r.items.some((a) => a.targetId === account.id) && r;
  });
  assert.ok(audited.items.length > 3);
});

test('a rejected order is refunded', async () => {
  const superAdmin = await adminLogin(ADMIN.email, ADMIN.password);
  const owner = await signIn(phone(), 'RESTAURANT_STAFF');
  const customer = await signIn(phone(), 'CUSTOMER');
  await ok('PATCH', '/api/v1/auth/me', { token: customer, body: { name: 'Lakshmi' } });
  const restaurant = await ok('POST', '/api/v1/restaurant/profile', {
    token: owner,
    body: {
      name: `Sai ${randomUUID().slice(0, 8)}`, phone: '9848022338', addressLine: '1, Eluru Road',
      landmark: 'Near the market', area: 'Benz Circle',
      city: 'Vijayawada', pincode: '520010', ...KITCHEN, cuisines: ['Tiffins'], isPureVeg: true, prepTimeMinutes: 10,
    },
  }, 201);
  await ok('POST', `/api/v1/admin/restaurants/${restaurant.id}/approve`, { token: superAdmin });
  await ok('PUT', '/api/v1/restaurant/open', { token: owner, body: { isOpen: true } });
  const category = await ok('POST', '/api/v1/restaurant/menu/categories', { token: owner, body: { name: 'All' } }, 201);
  const item = await ok('POST', '/api/v1/restaurant/menu/items',
    { token: owner, body: { categoryId: category.id, name: 'Dosa', price: '60', foodType: 'VEG' } }, 201);
  const order = await ok('POST', '/api/v1/orders', {
    token: customer, headers: key(),
    body: {
      restaurantId: restaurant.id, lines: [{ itemId: item.id, quantity: 1 }], paymentMethod: 'ONLINE',
      address: address(HOME),
    },
  }, 201);
  await ok('POST', `/api/v1/payments/orders/${order.id}/start`, { token: customer });
  await ok('POST', `/api/v1/payments/orders/${order.id}/simulate/success`, { token: customer });
  await ok('POST', `/api/v1/restaurant/orders/${order.id}/reject`, { token: owner, body: { reason: 'Out of batter' } });
  const payment = await eventually('the refund request', async () => {
    const p = await ok('GET', `/api/v1/payments/orders/${order.id}`, { token: customer });
    return p.status.startsWith('REFUND') && p;
  });
  assert.match(payment.status, /REFUND_REQUESTED|REFUNDED/);
  assert.notEqual((await ok('GET', `/api/v1/orders/${order.id}`, { token: customer })).status, 'PLACED');
});

test('and through all of it, no service logged an error', () => {
  const errors = log.filter((l) => /\sERROR\s/.test(l));
  assert.deepEqual(errors.slice(0, 10), []);
  console.log(`checked against openapi.json: ${checked.size} operations`);
});
