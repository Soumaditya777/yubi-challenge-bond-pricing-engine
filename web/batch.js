import { D, csvColumns, prepareBond, reprice } from './engine.js';

export function readCsv(text) {
  const normalized = text.replace(/^\uFEFF/, '').replace(/\r\n?/g, '\n');
  const records = [];
  let row = [];
  let field = '';
  let state = 'start';
  for (const character of `${normalized}\n`) {
    if (state === 'quoted') {
      if (character === '"') state = 'closed';
      else field += character;
    } else if (state === 'closed' && character === '"') {
      field += character;
      state = 'quoted';
    } else if (character === ',' || character === '\n') {
      row.push(field);
      if (character === '\n') {
        if (row.length > 1 || row[0].trim()) records.push(row);
        if (records.length > 501) throw new Error('CSV must contain no more than 500 bond rows.');
        row = [];
      }
      field = '';
      state = 'start';
    } else if (state === 'start' && character === '"') {
      state = 'quoted';
    } else if (state === 'closed' || character === '"') {
      throw new Error('Invalid CSV quoting. Enclose fields containing commas or line breaks in double quotes.');
    } else {
      field += character;
      state = 'plain';
    }
  }
  if (state === 'quoted') throw new Error('The CSV contains an unclosed quoted field.');
  const [header, ...rows] = records;
  if (!header || !rows.length) throw new Error('The CSV needs a header and at least one bond row.');
  const keys = header.map(value => value.trim());
  if (new Set(keys).size !== keys.length || !csvColumns.every(column => keys.includes(column))) {
    throw new Error(`Required columns: ${csvColumns.join(', ')}.`);
  }
  return rows.map((values, index) => ({
    number: index + 1, wrongLength: values.length !== keys.length,
    input: Object.fromEntries(keys.map((key, position) => [key, values[position]?.trim() ?? '']))
  }));
}

export function priceBatchRecord(record) {
  const { number, input, wrongLength } = record;
  const id = input.id.slice(0, 80);
  try {
    if (wrongLength) throw new Error('The number of fields does not match the header.');
    if (!id || input.id.length > 80) throw new Error('Bond ID must contain 1–80 characters.');
    return { number, id, result: reprice(prepareBond({ ...input, source: 'manual' }), undefined, false) };
  } catch (error) {
    return { number, id, error: error.message };
  }
}

export function batchStats(records) {
  const prices = records.filter(record => record.result).map(record => record.result.clean);
  if (!prices.length) return { count: 0 };
  return { count: prices.length, average: D.sum(...prices).div(prices.length), min: D.min(...prices), max: D.max(...prices) };
}

export function csvEncode(rows) {
  return rows.map(row => row.map(value => `"${String(value).replaceAll('"', '""')}"`).join(',')).join('\r\n');
}

export const safeSpreadsheetText = value => /^[\s\uFEFF]*[=+\-@]|^[\t\r\n]/.test(value) ? `'${value}` : value;
