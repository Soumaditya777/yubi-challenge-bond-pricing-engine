import { D, conventions, createSnapshot, csvColumns, decimal, example, frequencies, prepareBond, projectDemand, reprice, snapshotStatus, solveYield } from './engine.js';
import { batchStats, csvEncode, priceBatchRecord, readCsv, safeSpreadsheetText } from './batch.js';

const icons = {
  brand: '<path d="M4 17l5-5 4 3 7-9M15 6h5v5M4 8v12h16"/>',
  valuation: '<rect x="5" y="3" width="14" height="18" rx="2"/><path d="M8 7h8M8 11h1m3 0h1m3 0h.1M8 15h1m3 0h1m3 0h.1M8 18h1m3 0h1m3 0h.1"/>',
  cashflows: '<rect x="3" y="5" width="18" height="16" rx="2"/><path d="M7 3v4m10-4v4M3 10h18m-14 4h2m4 0h3m-9 3h2m4 0h3"/>',
  risk: '<path d="M3 19h18M4 17V6m3 9 4-5 4 2 5-7m-4 0h4v4"/>',
  batch: '<rect x="3" y="5" width="18" height="15" rx="2"/><path d="M3 10h18m-12 0v10m6-10v10M3 15h18"/>',
  market: '<path d="M3 12h4l3-7 4 14 3-7h4"/>',
  demand: '<path d="M4 4v16h16M7 7l4 5 4 2 5 1"/><circle cx="8" cy="8" r="1"/><circle cx="16" cy="14" r="1"/>',
  shield: '<path d="M12 22s7-3 7-10V6l-7-3-7 3v6c0 7 7 10 7 10Z"/><path d="m9 12 2 2 4-4"/>',
  chevron: '<path d="m9 18 6-6-6-6"/>',
  reset: '<path d="M4 12a8 8 0 1 0 3-6L4 9m0-5v5h5"/>',
  layers: '<path d="m12 3 9 5-9 5-9-5 9-5Zm-9 9 9 5 9-5M3 16l9 5 9-5"/>',
  clock: '<circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/>',
  sliders: '<path d="M4 7h16M4 12h16M4 17h16"/><path d="M8 5v4m8 1v4m-6 1v4" stroke-width="3"/>',
  arrow: '<path d="M4 12h15m-6-6 6 6-6 6"/>',
  download: '<path d="M12 3v12m-4-4 4 4 4-4M4 16v4h16v-4"/>'
};

const element = id => document.getElementById(id);
const text = (id, content) => { element(id).textContent = content; };
const formData = form => Object.fromEntries(new FormData(form));
const make = (tag, value, className) => {
  const node = document.createElement(tag);
  if (value !== undefined) node.textContent = value;
  if (className) node.className = className;
  return node;
};
const format = (value, scale = 2) => value.toFixed(scale).replace(/\B(?=(\d{3})+(?!\d)\.)/g, ',');
const shortDate = date => date.toISOString().slice(0, 10);
const percent = value => `${format(value.mul(100))}%`;
const signed = value => `${value.gt(0) ? '+' : ''}${format(value)}`;
const tone = value => value.lt(0) ? 'negative' : value.gt(0) ? 'positive' : '';
const viewNames = { valuation: 'Bond valuation', cashflows: 'Cash-flow schedule', risk: 'Risk & scenarios', batch: 'Batch pricing', market: 'Market data', demand: 'Demand elasticity' };
const initialShocks = [50, 100, -100];
let shocks = [...initialShocks];
let valuation;
let snapshot;
let batch = [];

document.querySelectorAll('[data-icon]').forEach(node => {
  node.innerHTML = `<svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.65" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${icons[node.dataset.icon]}</svg>`;
});

function navigate(focus = false) {
  const hash = location.hash.slice(1);
  if (hash === 'workspace') return;
  const current = Object.hasOwn(viewNames, hash) ? hash : 'valuation';
  document.querySelectorAll('.view').forEach(view => { view.hidden = view.id !== current; });
  document.querySelectorAll('[data-view]').forEach(link => {
    if (link.dataset.view === current) link.setAttribute('aria-current', 'page');
    else link.removeAttribute('aria-current');
  });
  text('breadcrumb', viewNames[current]);
  if (current === 'market') renderSnapshot();
  if (focus) {
    const heading = element(current).querySelector('h1');
    heading.tabIndex = -1;
    heading.focus({ preventScroll: true });
    window.scrollTo(0, 0);
  }
}

function message(id, content = '', isError = false) {
  element(id).classList.toggle('error', isError);
  text(id, content);
}

function fillSelect(select, entries) {
  for (const [value, label] of Object.entries(entries)) select.add(new Option(label, value));
}

function tableRows(id, rows, columnCount, empty) {
  const body = element(id);
  if (!rows.length) {
    const row = make('tr');
    const cell = make('td', empty, 'empty');
    cell.colSpan = columnCount;
    row.append(cell);
    body.replaceChildren(row);
    return;
  }
  body.replaceChildren(...rows.map(values => {
    const row = make('tr');
    row.append(...values.map(value => Array.isArray(value) ? make('td', ...value) : make('td', value)));
    return row;
  }));
}

function metadata(id, entries) {
  element(id).replaceChildren(...entries.map(([term, value]) => {
    const row = make('div');
    row.append(make('dt', term), make('dd', value));
    return row;
  }));
}

function download(name, rows) {
  const url = URL.createObjectURL(new Blob([csvEncode(rows)], { type: 'text/csv;charset=utf-8' }));
  const link = make('a');
  link.href = url;
  link.download = name;
  link.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

const bondForm = element('bond-form');
const marketYieldInput = bondForm.elements.marketYield;
fillSelect(bondForm.elements.frequency, { ANNUAL: 'Annual', SEMIANNUAL: 'Semiannual', QUARTERLY: 'Quarterly', MONTHLY: 'Monthly', ZERO_COUPON: 'Zero coupon' });
fillSelect(bondForm.elements.dayCount, conventions);

function syncYieldInput() {
  marketYieldInput.disabled = bondForm.elements.source.value === 'snapshot';
}

function calculate(announce = true) {
  try {
    const input = formData(bondForm);
    const bond = prepareBond(input, snapshot);
    valuation = { bond, pricing: reprice(bond), input, snapshot: input.source === 'snapshot' ? snapshot : undefined };
    const source = input.source === 'snapshot' ? `${snapshot.source} · ${snapshot.version}` : 'Manual yield · not independently verified';
    message('bond-message', announce ? `Valuation updated. ${source}.` : 'Example valuation · manual yield.');
  } catch (error) {
    valuation = undefined;
    message('bond-message', error.message, true);
  }
  renderValuation();
}

function loadExample(announce) {
  for (const [name, value] of Object.entries(example)) if (bondForm.elements[name]) bondForm.elements[name].value = value;
  shocks = [...initialShocks];
  syncYieldInput();
  calculate(announce);
}

function renderValuation() {
  const pricing = valuation?.pricing;
  for (const [id, key] of Object.entries({ 'clean-price': 'clean', 'dirty-price': 'dirty', 'accrued-interest': 'accrued', macaulay: 'macaulay', modified: 'modified', convexity: 'convexity', dv01: 'dv01' })) {
    text(id, pricing ? format(pricing[key], key === 'dv01' ? 4 : 2) : '—');
  }
  const flowRows = pricing?.flows.map(flow => [shortDate(flow.date), format(flow.coupon, 4), format(flow.principal, 4), format(flow.total, 4), format(flow.pv, 4)]) ?? [];
  tableRows('flow-rows', flowRows, 5, 'No valid valuation. Enter bond terms to generate a schedule.');
  text('flow-summary', pricing ? `${flowRows.length} future payments · Settlement ${valuation.input.settlementDate} · Dirty price ${format(pricing.dirty, 4)}` : 'Calculate a valuation to see the schedule.');
  element('export-flows').disabled = !pricing;
  element('ytm-form').elements.targetClean.value = pricing?.clean.toFixed(8) ?? '';
  message('ytm-result');
  message('scenario-message');
  drawCurve();
  renderScenarios();
}

function drawCurve() {
  const curve = element('curve');
  if (!valuation) {
    curve.replaceChildren(make('p', 'Calculate a valuation to display the price–yield curve.', 'empty'));
    text('chart-badge', 'No valuation');
    return;
  }
  const { bond } = valuation;
  const points = Array.from({ length: 17 }, (_, index) => {
    const yieldRate = bond.marketYield.plus(new D(index - 8).div(400));
    return { yieldRate, price: reprice(bond, yieldRate, false).clean };
  });
  const prices = points.map(point => point.price);
  const padding = D.max(D.max(...prices).minus(D.min(...prices)).mul('.08'), '.00000001');
  const min = D.min(...prices).minus(padding);
  const max = D.max(...prices).plus(padding);
  const startX = 87, endX = 522, startY = 15, endY = 169;
  const x = index => startX + (endX - startX) * index / 16;
  const y = price => startY + max.minus(price).div(max.minus(min)).toNumber() * (endY - startY);
  const axes = Array.from({ length: 5 }, (_, index) => {
    const axisY = startY + (endY - startY) * index / 4;
    const axisX = x(index * 4);
    const tick = max.minus(max.minus(min).mul(index).div(4));
    const tickText = tick.abs().gte(1000000) ? tick.toExponential(2) : format(tick, max.minus(min).lt('.1') ? 4 : 2);
    return `<line class="grid-line" x1="${startX}" x2="${endX}" y1="${axisY}" y2="${axisY}"/><text x="${startX - 10}" y="${axisY + 4}" text-anchor="end">${tickText}</text><text x="${axisX}" y="194" text-anchor="middle">${points[index * 4].yieldRate.mul(100).toFixed(2)}</text>`;
  }).join('');
  const line = points.map((point, index) => `${index ? 'L' : 'M'}${x(index)},${y(point.price)}`).join(' ');
  const midY = y(points[8].price);
  curve.innerHTML = `<svg viewBox="0 0 552 203" role="img" aria-label="Clean price against market yield from ${percent(points[0].yieldRate)} to ${percent(points[16].yieldRate)}. Base price ${format(points[8].price)} at ${percent(bond.marketYield)}."><defs><linearGradient id="curve-fill" x2="0" y2="1"><stop stop-color="#b6e4d7" stop-opacity=".8"/><stop offset="1" stop-color="#e9f7f3" stop-opacity=".3"/></linearGradient></defs>${axes}<path d="${line} L${endX},${endY} L${startX},${endY} Z" fill="url(#curve-fill)"/><path d="M${x(8)} ${startY}V${endY}" class="base-line"/><path d="${line}" class="trace"/><circle cx="${x(8)}" cy="${midY}" r="5" fill="#fff" stroke="#08715f" stroke-width="2.5"/></svg>`;
  text('chart-badge', `Base yield · ${percent(bond.marketYield)}`);
}

function renderScenarios() {
  const preview = element('quick-scenarios');
  preview.replaceChildren();
  const rows = [];
  if (valuation) for (const shock of shocks) {
    const { bond, pricing } = valuation;
    const yieldRate = bond.marketYield.plus(new D(shock).div(10000));
    const shockText = `${shock > 0 ? '+' : ''}${shock} bps`;
    if (yieldRate.lte('-.9') || new D(1).plus(yieldRate.div(bond.frequency)).lte(0)) {
      rows.push([shockText, percent(yieldRate), '—', '—', ['Invalid yield', 'negative']]);
      continue;
    }
    const { clean } = reprice(bond, yieldRate, false);
    const delta = clean.minus(pricing.clean);
    const change = pricing.clean.gt(0) ? `${signed(delta.div(pricing.clean).mul(100))}%` : '—';
    rows.push([shockText, percent(yieldRate), format(clean), [signed(delta), tone(delta)], [change, tone(delta)]]);
    if (preview.childElementCount < 3) {
      const card = make('div', undefined, 'shock');
      card.append(make('small', shockText), make('strong', change, tone(delta)));
      preview.append(card);
    }
  }
  if (!preview.childElementCount) preview.append(make('p', 'No valuation yet.', 'empty'));
  tableRows('scenario-rows', rows, 5, 'No valid valuation. Price a bond before running scenarios.');
}

function checkValuation() {
  if (!valuation) throw new Error('Calculate a valid bond valuation first.');
  if (valuation.snapshot) {
    const status = snapshotStatus(valuation.snapshot);
    if (status.label !== 'Fresh') throw new Error(status.message);
  }
  return valuation;
}

function renderSnapshot() {
  const status = snapshotStatus(snapshot);
  text('snapshot-badge', status.label);
  element('snapshot-badge').classList.toggle('warm', status.label !== 'Fresh');
  metadata('snapshot-metadata', snapshot ? [
    ['Source', snapshot.source], ['Version', snapshot.version], ['As of (UTC)', snapshot.asOf],
    ['Origin', snapshot.origin === 'SIMULATED' ? 'Simulated' : 'User-supplied · unverified'], ['Market yield', percent(snapshot.yield)],
    ['Age', `${Math.floor(status.age)} min`]
  ] : [['Source', '—'], ['Version', '—'], ['As of (UTC)', '—'], ['Market yield', '—']]);
  text('freshness', status.message);
  element('use-snapshot').hidden = status.label !== 'Fresh';
}

function submit(id, handler) {
  element(id).addEventListener('submit', event => {
    event.preventDefault();
    handler(event.currentTarget);
  });
}

submit('bond-form', () => calculate());
bondForm.addEventListener('input', () => {
  syncYieldInput();
  message('bond-message', 'Inputs changed. Calculate again to update the results.');
});
bondForm.elements.frequency.addEventListener('change', () => {
  if (!frequencies[bondForm.elements.frequency.value]) bondForm.elements.couponRate.value = '0';
});
element('load-example').addEventListener('click', () => loadExample(true));

submit('ytm-form', form => {
  try {
    const { bond } = checkValuation();
    const target = decimal(formData(form).targetClean, 'Target clean price', '-1000000000000000', '1000000000000000');
    message('ytm-result', `Implied yield: ${format(solveYield(bond, target).mul(100), 6)}%`);
  } catch (error) { message('ytm-result', error.message, true); }
});

submit('scenario-form', form => {
  try {
    const { bond } = checkValuation();
    const shock = decimal(formData(form).shock, 'Shock (bps)', -10000, 10000);
    if (!shock.isInteger() || shock.isZero()) throw new Error('Enter a nonzero whole number of basis points.');
    if (shocks.includes(shock.toNumber())) throw new Error('This shock is already in the comparison.');
    if (shocks.length >= 15) throw new Error('The comparison supports up to 15 scenarios. Load the example to reset.');
    if (bond.marketYield.plus(shock.div(10000)).lte('-.9')) throw new Error('The shocked yield must be greater than −90%.');
    shocks.push(shock.toNumber());
    renderScenarios();
    form.reset();
    message('scenario-message', 'Scenario added.');
  } catch (error) { message('scenario-message', error.message, true); }
});

element('export-flows').addEventListener('click', () => {
  if (!valuation) return;
  download('bond-cash-flows.csv', [['paymentDate', 'coupon', 'principal', 'total', 'presentValue'], ...valuation.pricing.flows.map(flow => [shortDate(flow.date), flow.coupon.toFixed(8), flow.principal.toFixed(8), flow.total.toFixed(8), flow.pv.toFixed(8)])]);
});

element('csv-template').addEventListener('click', () => download('bond-batch-template.csv', [csvColumns, csvColumns.map(column => example[column])]));

function renderBatch() {
  const stats = batchStats(batch);
  text('batch-summary', batch.length
    ? `${stats.count} priced · ${batch.length - stats.count} rejected${stats.count ? ` · Clean price min ${format(stats.min)}, mean ${format(stats.average)}, max ${format(stats.max)}` : ''}`
    : 'No batch priced yet.');
  tableRows('batch-rows', batch.map(({ number, id, error, result }) => [number, id || '—', result ? format(result.clean) : '—', result ? format(result.dirty) : '—', result ? format(result.accrued) : '—', error ? [error, 'negative'] : ['Priced', 'positive']]), 6, 'Upload a valid CSV to see row results.');
  element('export-batch').disabled = !batch.length;
}

submit('batch-form', async form => {
  const button = form.querySelector('button');
  const file = element('csv-file').files[0];
  button.disabled = true;
  element('csv-file').disabled = true;
  batch = [];
  renderBatch();
  try {
    if (!file || !/\.csv$/i.test(file.name)) throw new Error('Select a .csv file.');
    if (file.size > 1_000_000) throw new Error('The CSV exceeds the 1 MB limit.');
    message('batch-message', 'Reading CSV…');
    const records = readCsv(await file.text());
    const results = [];
    for (let index = 0; index < records.length; index++) {
      if (index % 10 === 0) {
        message('batch-message', `Pricing ${index} of ${records.length} records…`);
        await new Promise(resolve => setTimeout(resolve, 0));
      }
      results.push(priceBatchRecord(records[index]));
    }
    batch = results;
    message('batch-message', `Finished reviewing ${batch.length} records.`);
  } catch (error) { message('batch-message', error.message, true); }
  finally {
    renderBatch();
    button.disabled = false;
    element('csv-file').disabled = false;
  }
});

element('export-batch').addEventListener('click', () => {
  download('bond-batch-results.csv', [['record', 'id', 'cleanPrice', 'dirtyPrice', 'accruedInterest', 'status'], ...batch.map(({ number, id, result, error }) => [number, safeSpreadsheetText(id), result?.clean.toFixed(8) ?? '', result?.dirty.toFixed(8) ?? '', result?.accrued.toFixed(8) ?? '', error ?? 'Priced'])]);
});

submit('snapshot-form', form => {
  try {
    snapshot = createSnapshot(formData(form));
    const status = snapshotStatus(snapshot);
    message('snapshot-message', status.label === 'Fresh' ? 'Snapshot loaded for this session.' : status.message, status.label !== 'Fresh');
  } catch (error) {
    snapshot = undefined;
    message('snapshot-message', error.message, true);
  }
  renderSnapshot();
});

element('use-snapshot').addEventListener('click', () => {
  bondForm.elements.source.value = 'snapshot';
  syncYieldInput();
  calculate();
});

submit('demand-form', form => {
  try {
    const result = projectDemand(formData(form));
    metadata('demand-output', [['Isoelastic coefficient', format(result.coefficient, 4)], ['Midpoint arc elasticity', format(result.arc, 4)], ['Projected quantity', format(result.projected)], ['Change from observation 1', `${signed(result.change)}%`]]);
    message('demand-message', 'Projection updated.');
  } catch (error) {
    resetDemand();
    message('demand-message', error.message, true);
  }
});

function resetDemand() {
  metadata('demand-output', [['Isoelastic coefficient', '—'], ['Midpoint arc elasticity', '—'], ['Projected quantity', '—'], ['Change from observation 1', '—']]);
}

window.addEventListener('hashchange', () => navigate(true));
setInterval(() => { if (!element('market').hidden) renderSnapshot(); }, 15000);
resetDemand();
renderSnapshot();
loadExample(false);
navigate();
