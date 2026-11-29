(function (root, factory) {
  if (typeof module === 'object' && module.exports) {
    module.exports = factory();
  } else {
    root.LedgerCore = factory();
  }
}(typeof self !== 'undefined' ? self : this, function () {
  'use strict';

  /**
   * Safely evaluate a calculator expression supporting +, -, *, /, ×, ÷, and ().
   * Returns a finite number rounded to 2 decimal places, or null if invalid.
   */
  function evaluateExpression(raw) {
    if (typeof raw !== 'string') return null;
    const cleaned = raw
      .replace(/,/g, '')
      .replace(/×/g, '*')
      .replace(/÷/g, '/')
      .replace(/\s+/g, '');

    if (!cleaned || !/^[0-9+\-*/().]+$/.test(cleaned)) {
      return null;
    }

    let pos = 0;

    function peek() {
      return cleaned[pos];
    }

    function parseExpression() {
      let value = parseTerm();
      while (peek() === '+' || peek() === '-') {
        const op = cleaned[pos++];
        const right = parseTerm();
        value = op === '+' ? value + right : value - right;
      }
      return value;
    }

    function parseTerm() {
      let value = parseFactor();
      while (peek() === '*' || peek() === '/') {
        const op = cleaned[pos++];
        const right = parseFactor();
        if (op === '/') {
          if (right === 0) throw new Error('Division by zero');
          value /= right;
        } else {
          value *= right;
        }
      }
      return value;
    }

    function parseFactor() {
      if (peek() === '+') {
        pos++;
        return parseFactor();
      }
      if (peek() === '-') {
        pos++;
        return -parseFactor();
      }
      if (peek() === '(') {
        pos++;
        const value = parseExpression();
        if (peek() !== ')') throw new Error('Unmatched parenthesis');
        pos++;
        return value;
      }
      const start = pos;
      let dotCount = 0;
      while (pos < cleaned.length && ((cleaned[pos] >= '0' && cleaned[pos] <= '9') || cleaned[pos] === '.')) {
        if (cleaned[pos] === '.') dotCount++;
        pos++;
      }
      if (pos === start || dotCount > 1) {
        throw new Error('Invalid number');
      }
      const num = Number(cleaned.slice(start, pos));
      if (!Number.isFinite(num)) throw new Error('Non-finite number');
      return num;
    }

    try {
      const result = parseExpression();
      if (pos !== cleaned.length || !Number.isFinite(result)) return null;
      return Math.round((result + Number.EPSILON) * 100) / 100;
    } catch (_) {
      return null;
    }
  }

  function formatAmount(amount, currencySymbol) {
    const symbol = currencySymbol || '฿';
    const num = Number(amount) || 0;
    const absFormatted = Math.abs(num).toLocaleString('en-US', {
      minimumFractionDigits: Number.isInteger(Math.round(num * 100) / 100) ? 0 : 2,
      maximumFractionDigits: 2
    });
    return num < 0 ? `-${symbol}${absFormatted}` : `${symbol}${absFormatted}`;
  }

  function formatLocalDate(isoString) {
    const d = new Date(isoString);
    if (Number.isNaN(d.getTime())) return '';
    const y = d.getFullYear();
    const m = String(d.getMonth() + 1).padStart(2, '0');
    const day = String(d.getDate()).padStart(2, '0');
    return `${y}-${m}-${day}`;
  }

  function formatLocalTime(isoString) {
    const d = new Date(isoString);
    if (Number.isNaN(d.getTime())) return '';
    const hh = String(d.getHours()).padStart(2, '0');
    const mm = String(d.getMinutes()).padStart(2, '0');
    return `${hh}:${mm}`;
  }

  function filterTransactions(transactions, period, referenceDate) {
    const ref = referenceDate ? new Date(referenceDate) : new Date();
    const refDate = formatLocalDate(ref.toISOString());
    const refMonth = refDate.slice(0, 7);

    return (transactions || []).filter((tx) => {
      if (!period || period === 'all') return true;
      const txDate = formatLocalDate(tx.createdAt);
      if (period === 'today') return txDate === refDate;
      if (period === 'month') return txDate.slice(0, 7) === refMonth;
      return true;
    });
  }

  function summarizeTransactions(transactions) {
    let income = 0;
    let expense = 0;
    const byCategory = new Map();

    for (const tx of transactions || []) {
      const amt = Math.max(0, Number(tx.amount) || 0);
      const isIncome = tx.type === 'income';
      if (isIncome) income += amt;
      else expense += amt;

      const key = `${tx.type}|${tx.category || 'Other'}`;
      const existing = byCategory.get(key) || { type: tx.type, category: tx.category || 'Other', total: 0, count: 0 };
      existing.total = Math.round((existing.total + amt + Number.EPSILON) * 100) / 100;
      existing.count += 1;
      byCategory.set(key, existing);
    }

    income = Math.round((income + Number.EPSILON) * 100) / 100;
    expense = Math.round((expense + Number.EPSILON) * 100) / 100;
    const balance = Math.round((income - expense + Number.EPSILON) * 100) / 100;

    return {
      income,
      expense,
      balance,
      count: (transactions || []).length,
      categories: Array.from(byCategory.values()).sort((a, b) => b.total - a.total)
    };
  }

  function escapeCsvCell(value) {
    const str = String(value ?? '');
    if (/[",\r\n]/.test(str)) {
      return `"${str.replace(/"/g, '""')}"`;
    }
    return str;
  }

  function buildTransactionRows(transactions) {
    return (transactions || []).map((tx) => {
      const amt = Math.round(((Number(tx.amount) || 0) + Number.EPSILON) * 100) / 100;
      const isIncome = tx.type === 'income';
      return [
        formatLocalDate(tx.createdAt),
        formatLocalTime(tx.createdAt),
        isIncome ? 'Income' : 'Expense',
        tx.category || 'Other',
        tx.note || '',
        tx.expression || String(amt),
        isIncome ? amt : 0,
        isIncome ? 0 : amt,
        isIncome ? amt : -amt
      ];
    });
  }

  function buildCsvContent(transactions) {
    const headers = ['Date', 'Time', 'Type', 'Category', 'Note', 'Expression', 'Income', 'Expense', 'Net'];
    const rows = buildTransactionRows(transactions);
    const lines = [headers, ...rows].map((row) => row.map(escapeCsvCell).join(','));
    // UTF-8 BOM ensures Thai and currency characters display properly in Microsoft Excel.
    return '\uFEFF' + lines.join('\r\n');
  }

  function buildTsvContent(transactions) {
    const headers = ['Date', 'Time', 'Type', 'Category', 'Note', 'Expression', 'Income', 'Expense', 'Net'];
    const rows = buildTransactionRows(transactions);
    return [headers, ...rows]
      .map((row) => row.map((cell) => String(cell ?? '').replace(/[\t\r\n]+/g, ' ')).join('\t'))
      .join('\n');
  }

  // --- Minimal zero-dependency OpenXML (.xlsx) generator ---

  function xmlEscape(str) {
    return String(str ?? '')
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;')
      .replace(/'/g, '&apos;');
  }

  function columnLetter(colIndexZeroBased) {
    let n = colIndexZeroBased + 1;
    let out = '';
    while (n > 0) {
      const rem = (n - 1) % 26;
      out = String.fromCharCode(65 + rem) + out;
      n = Math.floor((n - 1) / 26);
    }
    return out;
  }

  function buildWorksheetXml(rows, boldFirstRow) {
    const rowXml = rows.map((row, rIdx) => {
      const rNum = rIdx + 1;
      const cellsXml = row.map((val, cIdx) => {
        const ref = `${columnLetter(cIdx)}${rNum}`;
        const style = boldFirstRow && rIdx === 0 ? ' s="1"' : '';
        if (typeof val === 'number' && Number.isFinite(val)) {
          return `<c r="${ref}"${style}><v>${val}</v></c>`;
        }
        return `<c r="${ref}" t="inlineStr"${style}><is><t xml:space="preserve">${xmlEscape(val)}</t></is></c>`;
      }).join('');
      return `<row r="${rNum}">${cellsXml}</row>`;
    }).join('');

    return `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>` +
      `<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">` +
      `<sheetData>${rowXml}</sheetData>` +
      `</worksheet>`;
  }

  const CRC_TABLE = (() => {
    const table = new Uint32Array(256);
    for (let i = 0; i < 256; i++) {
      let c = i;
      for (let k = 0; k < 8; k++) {
        c = (c & 1) ? (0xedb88320 ^ (c >>> 1)) : (c >>> 1);
      }
      table[i] = c >>> 0;
    }
    return table;
  })();

  function crc32(bytes) {
    let crc = 0xffffffff;
    for (let i = 0; i < bytes.length; i++) {
      crc = CRC_TABLE[(crc ^ bytes[i]) & 0xff] ^ (crc >>> 8);
    }
    return (crc ^ 0xffffffff) >>> 0;
  }

  function encodeUtf8(str) {
    if (typeof TextEncoder !== 'undefined') {
      return new TextEncoder().encode(str);
    }
    return Uint8Array.from(Buffer.from(str, 'utf8'));
  }

  function createZipStore(entries) {
    const localParts = [];
    const centralParts = [];
    let offset = 0;

    for (const entry of entries) {
      const nameBytes = encodeUtf8(entry.name);
      const dataBytes = typeof entry.content === 'string' ? encodeUtf8(entry.content) : entry.content;
      const crc = crc32(dataBytes);

      const localHeader = new Uint8Array(30 + nameBytes.length);
      const lv = new DataView(localHeader.buffer);
      lv.setUint32(0, 0x04034b50, true);
      lv.setUint16(4, 20, true);
      lv.setUint16(6, 0x0800, true); // UTF-8 filename flag
      lv.setUint16(8, 0, true);      // Stored (no compression)
      lv.setUint16(10, 0, true);
      lv.setUint16(12, 0, true);
      lv.setUint32(14, crc, true);
      lv.setUint32(18, dataBytes.length, true);
      lv.setUint32(22, dataBytes.length, true);
      lv.setUint16(26, nameBytes.length, true);
      lv.setUint16(28, 0, true);
      localHeader.set(nameBytes, 30);

      localParts.push(localHeader, dataBytes);

      const centralHeader = new Uint8Array(46 + nameBytes.length);
      const cv = new DataView(centralHeader.buffer);
      cv.setUint32(0, 0x02014b50, true);
      cv.setUint16(4, 20, true);
      cv.setUint16(6, 20, true);
      cv.setUint16(8, 0x0800, true);
      cv.setUint16(10, 0, true);
      cv.setUint16(12, 0, true);
      cv.setUint16(14, 0, true);
      cv.setUint32(16, crc, true);
      cv.setUint32(20, dataBytes.length, true);
      cv.setUint32(24, dataBytes.length, true);
      cv.setUint16(28, nameBytes.length, true);
      cv.setUint16(30, 0, true);
      cv.setUint16(32, 0, true);
      cv.setUint16(34, 0, true);
      cv.setUint16(36, 0, true);
      cv.setUint32(38, 0, true);
      cv.setUint32(42, offset, true);
      centralHeader.set(nameBytes, 46);

      centralParts.push(centralHeader);
      offset += localHeader.length + dataBytes.length;
    }

    const centralSize = centralParts.reduce((sum, part) => sum + part.length, 0);
    const eocd = new Uint8Array(22);
    const ev = new DataView(eocd.buffer);
    ev.setUint32(0, 0x06054b50, true);
    ev.setUint16(4, 0, true);
    ev.setUint16(6, 0, true);
    ev.setUint16(8, entries.length, true);
    ev.setUint16(10, entries.length, true);
    ev.setUint32(12, centralSize, true);
    ev.setUint32(16, offset, true);
    ev.setUint16(20, 0, true);

    const totalSize = offset + centralSize + eocd.length;
    const out = new Uint8Array(totalSize);
    let cursor = 0;
    for (const part of localParts) {
      out.set(part, cursor);
      cursor += part.length;
    }
    for (const part of centralParts) {
      out.set(part, cursor);
      cursor += part.length;
    }
    out.set(eocd, cursor);
    return out;
  }

  function buildXlsxBytes(transactions, currencySymbol) {
    const txRows = [
      ['Date', 'Time', 'Type', 'Category', 'Note', 'Expression', 'Income', 'Expense', 'Net'],
      ...buildTransactionRows(transactions)
    ];

    const summary = summarizeTransactions(transactions);
    const summaryRows = [
      ['Metric', 'Value', 'Currency'],
      ['Total Income', summary.income, currencySymbol || '฿'],
      ['Total Expense', summary.expense, currencySymbol || '฿'],
      ['Net Balance', summary.balance, currencySymbol || '฿'],
      ['Entries', summary.count, 'items'],
      ['', '', ''],
      ['Category Breakdown', 'Type', 'Total'],
      ...summary.categories.map((c) => [c.category, c.type === 'income' ? 'Income' : 'Expense', c.total])
    ];

    const contentTypes =
      `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>` +
      `<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">` +
      `<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>` +
      `<Default Extension="xml" ContentType="application/xml"/>` +
      `<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>` +
      `<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>` +
      `<Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>` +
      `<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>` +
      `</Types>`;

    const rootRels =
      `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>` +
      `<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">` +
      `<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>` +
      `</Relationships>`;

    const workbookXml =
      `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>` +
      `<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">` +
      `<sheets>` +
      `<sheet name="Transactions" sheetId="1" r:id="rId1"/>` +
      `<sheet name="Summary" sheetId="2" r:id="rId2"/>` +
      `</sheets>` +
      `</workbook>`;

    const workbookRels =
      `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>` +
      `<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">` +
      `<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>` +
      `<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>` +
      `<Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>` +
      `</Relationships>`;

    const stylesXml =
      `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>` +
      `<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">` +
      `<fonts count="2"><font><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="11"/><name val="Calibri"/></font></fonts>` +
      `<fills count="2"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill></fills>` +
      `<borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>` +
      `<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>` +
      `<cellXfs count="2"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/><xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/></cellXfs>` +
      `</styleSheet>`;

    return createZipStore([
      { name: '[Content_Types].xml', content: contentTypes },
      { name: '_rels/.rels', content: rootRels },
      { name: 'xl/workbook.xml', content: workbookXml },
      { name: 'xl/_rels/workbook.xml.rels', content: workbookRels },
      { name: 'xl/styles.xml', content: stylesXml },
      { name: 'xl/worksheets/sheet1.xml', content: buildWorksheetXml(txRows, true) },
      { name: 'xl/worksheets/sheet2.xml', content: buildWorksheetXml(summaryRows, true) }
    ]);
  }

  return {
    evaluateExpression,
    formatAmount,
    formatLocalDate,
    formatLocalTime,
    filterTransactions,
    summarizeTransactions,
    buildCsvContent,
    buildTsvContent,
    buildXlsxBytes
  };
}));
