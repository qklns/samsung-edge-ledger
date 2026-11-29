const assert = require('assert');
const fs = require('fs');
const path = require('path');
const LedgerCore = require('./ledger-core.js');

// 1. Expression evaluator tests
assert.strictEqual(LedgerCore.evaluateExpression('15+20+32'), 67);
assert.strictEqual(LedgerCore.evaluateExpression('110÷8'), 13.75);
assert.strictEqual(LedgerCore.evaluateExpression('365×9'), 3285);
assert.strictEqual(LedgerCore.evaluateExpression('(120+80)÷4'), 50);
assert.strictEqual(LedgerCore.evaluateExpression('100/0'), null);
assert.strictEqual(LedgerCore.evaluateExpression('bad'), null);

// 2. Summary & filtering tests
const sample = [
  {
    id: '1',
    createdAt: '2026-11-29T09:15:00.000Z',
    type: 'income',
    category: 'Salary',
    note: 'Bonus กะเช้า',
    expression: '15000+500',
    amount: 15500
  },
  {
    id: '2',
    createdAt: '2026-11-29T12:30:00.000Z',
    type: 'expense',
    category: 'Food',
    note: 'ก๋วยเตี๋ยว',
    expression: '65+15',
    amount: 80
  }
];

const summary = LedgerCore.summarizeTransactions(sample);
assert.strictEqual(summary.income, 15500);
assert.strictEqual(summary.expense, 80);
assert.strictEqual(summary.balance, 15420);
assert.strictEqual(summary.count, 2);

// 3. CSV & TSV tests (UTF-8 BOM + escaping)
const csv = LedgerCore.buildCsvContent(sample);
assert.ok(csv.startsWith('\uFEFFDate,Time,Type,Category,Note,Expression,Income,Expense,Net'));
assert.ok(csv.includes('ก๋วยเตี๋ยว'));

const tsv = LedgerCore.buildTsvContent(sample);
assert.ok(tsv.includes('\tIncome\tSalary\t'));

// 4. XLSX binary ZIP generation check
const xlsxBytes = LedgerCore.buildXlsxBytes(sample, '฿');
assert.ok(xlsxBytes instanceof Uint8Array);
assert.strictEqual(xlsxBytes[0], 0x50); // 'P'
assert.strictEqual(xlsxBytes[1], 0x4b); // 'K'

const tmpOut = path.join(__dirname, 'sample-export-check.xlsx');
fs.writeFileSync(tmpOut, xlsxBytes);
fs.unlinkSync(tmpOut);
console.log('All LedgerCore Node assertions passed! Sample XLSX bytes:', xlsxBytes.length);
