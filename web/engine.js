import Decimal from 'decimal.js';

export const D = Decimal.clone({ precision: 34, rounding: Decimal.ROUND_HALF_EVEN });
export const frequencies = { ANNUAL: 1, SEMIANNUAL: 2, QUARTERLY: 4, MONTHLY: 12, ZERO_COUPON: 0 };
export const conventions = { ACT_ACT_ICMA: 'ACT/ACT ICMA', ACT_360: 'ACT/360', ACT_365_FIXED: 'ACT/365 Fixed', THIRTY_360_US: '30/360 US' };
export const example = {
  id: 'DEMO-2032', faceValue: '1000', couponRate: '5.25', issueDate: '2024-06-15',
  maturityDate: '2032-06-15', frequency: 'SEMIANNUAL', settlementDate: '2026-09-15',
  marketYield: '4.80', dayCount: 'ACT_ACT_ICMA', source: 'manual'
};
export const csvColumns = ['id', 'faceValue', 'couponRate', 'issueDate', 'maturityDate', 'frequency', 'settlementDate', 'marketYield', 'dayCount'];
export const maxAgeMinutes = 60;

const dayMillis = 86400000;
const priceRound = value => value.toDecimalPlaces(8);
const days = (start, end) => (end - start) / dayMillis;
const monthEnd = date => new Date(Date.UTC(date.getUTCFullYear(), date.getUTCMonth() + 1, 0)).getUTCDate();

export function decimal(value, label, min, max) {
  const text = String(value ?? '').trim();
  if (!/^[+-]?(?:\d+(?:\.\d*)?|\.\d+)$/.test(text) || text.length > 40) {
    throw new Error(`${label} must be a decimal number.`);
  }
  const result = new D(text);
  if (result.lt(min) || result.gt(max)) throw new Error(`${label} must be between ${min} and ${max}.`);
  return result;
}

function dateFrom(value, label) {
  const date = new Date(`${value}T00:00:00Z`);
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value ?? '') || !Number.isFinite(+date) ||
    date.toISOString().slice(0, 10) !== value || date.getUTCFullYear() < 1900) {
    throw new Error(`${label} must be a valid date (YYYY-MM-DD, 1900 or later).`);
  }
  return date;
}

function stepMonths(anchor, months, endOfMonth) {
  const date = new Date(Date.UTC(anchor.getUTCFullYear(), anchor.getUTCMonth() + months, 1));
  date.setUTCDate(endOfMonth ? monthEnd(date) : Math.min(anchor.getUTCDate(), monthEnd(date)));
  return date;
}

function yearFraction(start, end, convention, frequency, refStart, refEnd) {
  if (+start === +end) return new D(0);
  if (convention === 'ACT_ACT_ICMA') return new D(days(start, end)).div(days(refStart, refEnd) * frequency);
  if (convention !== 'THIRTY_360_US') return new D(days(start, end)).div(convention === 'ACT_360' ? 360 : 365);
  let startDay = start.getUTCDate();
  let endDay = end.getUTCDate();
  const startFebEnd = start.getUTCMonth() === 1 && startDay === monthEnd(start);
  const endFebEnd = end.getUTCMonth() === 1 && endDay === monthEnd(end);
  if (startFebEnd && endFebEnd) endDay = 30;
  if (startFebEnd || startDay === 31) startDay = 30;
  if (endDay === 31 && startDay >= 30) endDay = 30;
  return new D((end.getUTCFullYear() - start.getUTCFullYear()) * 360 +
    (end.getUTCMonth() - start.getUTCMonth()) * 30 + endDay - startDay).div(360);
}

export function snapshotStatus(snapshot, now = Date.now()) {
  if (!snapshot) return { label: 'Missing', message: 'Enter a market-data snapshot before pricing.' };
  const time = Date.parse(snapshot.asOf);
  const age = (now - time) / 60000;
  if (!Number.isFinite(age) || age < 0) return { label: 'Invalid', message: 'The snapshot timestamp must not be in the future.' };
  if (age > maxAgeMinutes) return { label: 'Stale', message: 'The snapshot is older than 60 minutes. Update it before pricing.', age };
  return { label: 'Fresh', message: 'The supplied snapshot is within the 60-minute freshness limit.', age };
}

export function createSnapshot(input) {
  const source = String(input.provider ?? '').trim();
  const version = String(input.version ?? '').trim();
  if (!source || !version || !['SUPPLIED', 'SIMULATED'].includes(input.origin)) {
    throw new Error('Provide a source, version and origin.');
  }
  const [date, time, extra] = String(input.asOf ?? '').split('T');
  dateFrom(date, 'Snapshot date');
  if (extra !== undefined || !/^(?:[01]\d|2[0-3]):[0-5]\d$/.test(time ?? '')) throw new Error('Enter a valid UTC timestamp.');
  const asOf = `${date}T${time}:00Z`;
  if (Date.parse(asOf) > Date.now()) throw new Error('The snapshot timestamp must not be in the future.');
  return { source, version, asOf, origin: input.origin, yield: decimal(input.snapshotYield, 'Snapshot yield (%)', -50, 1000).div(100) };
}

export function prepareBond(input, snapshot) {
  const face = decimal(input.faceValue, 'Face value', '0.00000001', '1000000000000');
  const couponRate = decimal(input.couponRate, 'Coupon rate (%)', 0, 100).div(100);
  const issue = dateFrom(input.issueDate, 'Issue date');
  const maturity = dateFrom(input.maturityDate, 'Maturity date');
  const settlement = dateFrom(input.settlementDate, 'Settlement date');
  if (issue >= maturity || settlement < issue || settlement >= maturity) {
    throw new Error('Issue date must be on or before settlement, and settlement must be before maturity.');
  }
  if (maturity > stepMonths(issue, 1200, false)) throw new Error('The maximum bond term is 100 years.');
  if (!Object.hasOwn(frequencies, input.frequency)) throw new Error('Choose a supported payment frequency.');
  if (!Object.hasOwn(conventions, input.dayCount)) throw new Error('Choose a supported day-count convention.');
  const frequency = frequencies[input.frequency];
  if (!frequency && !couponRate.isZero()) throw new Error('A zero-coupon bond must have a 0% coupon rate.');
  let marketYield;
  if (input.source === 'snapshot') {
    const status = snapshotStatus(snapshot);
    if (status.label !== 'Fresh') throw new Error(status.message);
    marketYield = snapshot.yield;
  } else {
    marketYield = decimal(input.marketYield, 'Market yield (%)', -50, 1000).div(100);
  }

  if (!frequency) {
    const convention = input.dayCount === 'ACT_ACT_ICMA' ? 'ACT_365_FIXED' : input.dayCount;
    const exponent = yearFraction(settlement, maturity, convention);
    return { face, marketYield, frequency: 1, accrued: new D(0),
      flows: [{ date: maturity, coupon: new D(0), principal: face, total: face, exponent }] };
  }

  const months = 12 / frequency;
  const endOfMonth = maturity.getUTCDate() === monthEnd(maturity);
  const flows = [];
  let accrued = new D(0);
  let firstExponent;
  for (let index = 0; ; index++) {
    const end = index === 0 ? maturity : stepMonths(maturity, -index * months, endOfMonth);
    if (end <= settlement) break;
    const previous = stepMonths(maturity, -(index + 1) * months, endOfMonth);
    const start = previous < issue ? issue : previous;
    const refStart = previous < issue ? stepMonths(end, -months, endOfMonth) : start;
    const fraction = (from, to) => yearFraction(from, to, input.dayCount, frequency, refStart, end);
    const period = fraction(start, end);
    const coupon = face.mul(couponRate).mul(period);
    const principal = index === 0 ? face : new D(0);
    flows.push({ date: end, coupon, principal, total: coupon.plus(principal) });
    if (start <= settlement) {
      accrued = face.mul(couponRate).mul(fraction(start, settlement));
      firstExponent = +start === +settlement || period.isZero() ? new D(1) : input.dayCount === 'ACT_ACT_ICMA'
        ? new D(days(settlement, end)).div(days(start, end)) : fraction(settlement, end).div(period);
      break;
    }
  }
  flows.reverse().forEach((flow, index) => { flow.exponent = firstExponent.plus(index); });
  return { face, marketYield, frequency, accrued: priceRound(accrued), flows };
}

export function reprice(bond, yieldRate = bond.marketYield, details = true) {
  const base = new D(1).plus(yieldRate.div(bond.frequency));
  if (base.lte(0)) throw new Error('This yield is too low for the selected compounding frequency.');
  let factor = base.pow(bond.flows[0].exponent.neg());
  let raw = new D(0);
  let weighted = new D(0);
  let second = new D(0);
  const flows = [];
  for (const flow of bond.flows) {
    const pv = flow.total.mul(factor);
    raw = raw.plus(pv);
    if (details) {
      weighted = weighted.plus(pv.mul(flow.exponent));
      second = second.plus(pv.mul(flow.exponent).mul(flow.exponent.plus(1)));
      flows.push({ ...flow, pv });
    }
    factor = factor.div(base);
  }
  const dirty = priceRound(raw);
  const result = { raw, dirty, clean: dirty.minus(bond.accrued), accrued: bond.accrued };
  if (!details) return result;
  const macaulay = weighted.div(raw).div(bond.frequency);
  const modified = macaulay.div(base);
  return { ...result, flows, macaulay, modified,
    convexity: second.div(raw).div(base.mul(bond.frequency).pow(2)), dv01: modified.mul(raw).div(10000) };
}

export function solveYield(bond, targetClean) {
  const target = targetClean.plus(bond.accrued);
  if (target.lte(0)) throw new Error('The implied dirty price must be positive.');
  if (bond.flows.at(-1).exponent.isZero()) throw new Error('Yield cannot be inferred when every cash flow has zero discount time.');
  let low = new D(bond.frequency).neg().plus('0.000001');
  let high = new D(100);
  if (reprice(bond, low, false).raw.lt(target) || reprice(bond, high, false).raw.gt(target)) {
    throw new Error('The target price falls outside the supported yield bracket.');
  }
  while (high.minus(low).gt('0.000000000001')) {
    const mid = low.plus(high).div(2);
    if (reprice(bond, mid, false).raw.gt(target)) low = mid;
    else high = mid;
  }
  return low.plus(high).div(2);
}

export function projectDemand(input) {
  const price = decimal(input.observedPrice, 'Observed price 1', '0.00000001', '1000000000000');
  const quantity = decimal(input.observedQuantity, 'Observed quantity 1', '0.00000001', '1000000000000');
  const nextPrice = decimal(input.secondPrice, 'Observed price 2', '0.00000001', '1000000000000');
  const nextQuantity = decimal(input.secondQuantity, 'Observed quantity 2', '0.00000001', '1000000000000');
  const scenario = decimal(input.scenarioPrice, 'Scenario price', '0.00000001', '1000000000000');
  if (price.eq(nextPrice)) throw new Error('The two observed prices must be different.');
  const coefficient = nextQuantity.div(quantity).ln().div(nextPrice.div(price).ln());
  const arc = nextQuantity.minus(quantity).div(nextQuantity.plus(quantity)).div(nextPrice.minus(price).div(nextPrice.plus(price)));
  const logFactor = scenario.div(price).ln().mul(coefficient);
  if (logFactor.abs().gt(30)) throw new Error('This scenario is too far outside the supplied observations.');
  const projected = quantity.mul(logFactor.exp());
  return { coefficient, arc, projected, change: projected.div(quantity).minus(1).mul(100) };
}
