import assert from 'node:assert/strict';
import test from 'node:test';
import { D, createSnapshot, csvColumns, example, prepareBond, projectDemand, reprice, snapshotStatus, solveYield } from './engine.js';
import { batchStats, csvEncode, priceBatchRecord, readCsv, safeSpreadsheetText } from './batch.js';

const near = (value, expected, tolerance = '0.00000001') => {
  assert.ok(value.minus(expected).abs().lte(tolerance), `${value} is not within ${tolerance} of ${expected}`);
};

test('regular semiannual bond prices to par when coupon equals yield', () => {
  const bond = prepareBond({ ...example, settlementDate: '2026-06-15', marketYield: example.couponRate });
  const result = reprice(bond);
  assert.equal(result.clean.toFixed(8), '1000.00000000');
  assert.equal(result.accrued.toString(), '0');
  assert.equal(result.flows.length, 12);
  assert.equal(result.flows.at(-1).principal.toString(), '1000');
  assert.equal(result.flows[0].date.toISOString().slice(0, 10), '2026-12-15');
});

test('settlement accrues the current coupon and reconciles clean, dirty and PV', () => {
  const result = reprice(prepareBond(example));
  near(result.accrued, new D('26.25').mul(92).div(183));
  assert.ok(result.clean.plus(result.accrued).eq(result.dirty));
  near(D.sum(...result.flows.map(flow => flow.pv)), result.dirty);
  assert.ok(result.macaulay.gt(result.modified));
});

test('one-year zero-coupon analytics match closed-form values', () => {
  const bond = prepareBond({ ...example, frequency: 'ZERO_COUPON', couponRate: '0',
    issueDate: '2025-06-15', settlementDate: '2025-06-15', maturityDate: '2026-06-15', marketYield: '5' });
  const result = reprice(bond);
  near(result.clean, new D(1000).div('1.05'));
  near(result.macaulay, 1);
  near(result.modified, new D(1).div('1.05'));
  near(result.convexity, new D(2).div(new D('1.05').pow(2)));
  assert.equal(result.flows.length, 1);
  assert.equal(result.flows[0].coupon.toString(), '0');
});

test('repricing is monotone and YTM round trips from an independent clean price', () => {
  const bond = prepareBond(example);
  const down = reprice(bond, new D('0.038'));
  const up = reprice(bond, new D('0.058'));
  assert.ok(down.clean.gt(reprice(bond).clean));
  assert.ok(up.clean.lt(reprice(bond).clean));
  near(solveYield(bond, up.clean), '0.058', '0.0000000001');
});

test('duration and convexity match numerical sensitivities around the base yield', () => {
  const bond = prepareBond(example);
  const step = new D('0.00001');
  const base = reprice(bond);
  const down = reprice(bond, bond.marketYield.minus(step), false).raw;
  const up = reprice(bond, bond.marketYield.plus(step), false).raw;
  near(base.modified, down.minus(up).div(step.mul(2)).div(base.raw), '0.0000001');
  near(base.convexity, up.plus(down).minus(base.raw.mul(2)).div(step.pow(2)).div(base.raw), '0.0000001');
});

test('month-end dates roll correctly, and dates, conventions and yields are validated', () => {
  const bond = prepareBond({ ...example, issueDate: '2025-12-31', settlementDate: '2025-12-31', maturityDate: '2026-04-30', frequency: 'MONTHLY' });
  assert.deepEqual(bond.flows.map(flow => flow.date.toISOString().slice(0, 10)), ['2026-01-31', '2026-02-28', '2026-03-31', '2026-04-30']);
  assert.throws(() => prepareBond({ ...example, maturityDate: '2032-02-30' }), /valid date/);
  assert.throws(() => prepareBond({ ...example, settlementDate: example.maturityDate }), /settlement must be before maturity/);
  assert.throws(() => prepareBond({ ...example, dayCount: 'toString' }), /day-count/);
  assert.throws(() => prepareBond({ ...example, marketYield: '' }), /Market yield/);
  assert.throws(() => prepareBond({ ...example, frequency: 'ZERO_COUPON' }), /0% coupon/);
});

test('snapshot freshness is enforced without falling back to a manual yield', () => {
  const input = { ...example, source: 'snapshot' };
  const descriptor = { provider: 'Test source', version: '1', origin: 'SIMULATED', snapshotYield: '4.5' };
  const recent = createSnapshot({ ...descriptor, asOf: new Date(Date.now() - 60000).toISOString().slice(0, 16) });
  const stale = createSnapshot({ ...descriptor, asOf: new Date(Date.now() - 7200000).toISOString().slice(0, 16) });
  assert.equal(snapshotStatus(recent).label, 'Fresh');
  assert.ok(prepareBond(input, recent).marketYield.eq('.045'));
  assert.throws(() => prepareBond(input, stale), /older than 60 minutes/);
  assert.throws(() => prepareBond(input), /Enter a market-data snapshot/);
  assert.throws(() => createSnapshot({ ...descriptor, asOf: new Date(Date.now() + 7200000).toISOString().slice(0, 16) }), /future/);
});

test('CSV supports quoted identifiers, row errors and price-only statistics', () => {
  const valid = { ...example, id: 'Desk A, "Bond"' };
  const invalid = { ...example, marketYield: '' };
  const rows = readCsv(`\uFEFF${csvEncode([csvColumns, csvColumns.map(key => valid[key]), csvColumns.map(key => invalid[key])])}`);
  const results = rows.map(priceBatchRecord);
  assert.equal(results[0].id, valid.id);
  assert.match(results[1].error, /Market yield/);
  assert.equal(batchStats(results).count, 1);
  assert.ok(batchStats(results).average.eq(results[0].result.clean));
  assert.match(priceBatchRecord(readCsv(`${csvColumns.join(',')}\n,,,,,,,,`)[0]).error, /Bond ID/);
  assert.throws(() => readCsv('id\n"unclosed'), /unclosed/);
  assert.equal(safeSpreadsheetText(' =1+1'), "' =1+1");
});

test('demand fits a constant elasticity curve independently of valuation', () => {
  const result = projectDemand({ observedPrice: '100', observedQuantity: '1000', secondPrice: '200', secondQuantity: '500', scenarioPrice: '125' });
  near(result.coefficient, -1);
  near(result.arc, -1);
  near(result.projected, 800);
  near(result.change, -20);
});
