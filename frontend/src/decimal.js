export function sanitizeDecimal(raw, { integer = 6, fraction = 2 } = {}) {
  const source = String(raw ?? '').trim();
  const allowed = source.match(/^[0-9.,\-]*/);
  let s = (allowed ? allowed[0] : '').replace(/,/g, '.');

  s = s.replace(/(?!^)-/g, '');
  const negative = s.startsWith('-');
  s = s.replace(/-/g, '');

  const dot = s.indexOf('.');
  let intPart = dot === -1 ? s : s.slice(0, dot);
  let fracPart = dot === -1 ? '' : s.slice(dot + 1).replace(/\./g, '');

  intPart = intPart.slice(0, integer);
  fracPart = fracPart.slice(0, fraction);

  let out = intPart;
  if (dot !== -1) out += '.' + fracPart;
  return (negative ? '-' : '') + out;
}

export function parseDecimal(raw) {
  const s = String(raw ?? '').replace(',', '.').trim();
  if (!/^-?\d*\.?\d+$/.test(s)) return NaN;
  const n = Number(s);
  return Number.isFinite(n) ? n : NaN;
}

export function formatDecimal(value) {
  if (value === null || value === undefined || value === '') return '';
  const n = Number(value);
  if (!Number.isFinite(n)) return '';
  const s = String(n);
  if (!/[eE]/.test(s)) return s;
  const [mantissa, expPart] = s.toLowerCase().split('e');
  const exp = Number(expPart);
  const sign = mantissa.startsWith('-') ? '-' : '';
  const [intDigits, fracDigits = ''] = mantissa.replace('-', '').split('.');
  const digits = intDigits + fracDigits;
  const point = intDigits.length + exp;
  if (point <= 0) return sign + '0.' + '0'.repeat(-point) + digits;
  if (point >= digits.length) return sign + digits + '0'.repeat(point - digits.length);
  return sign + digits.slice(0, point) + '.' + digits.slice(point);
}
