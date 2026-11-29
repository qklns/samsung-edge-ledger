(function () {
  'use strict';

  const STORAGE_TX_KEY = 's22u_edge_ledger_tx_v1';
  const STORAGE_SETTINGS_KEY = 's22u_edge_ledger_settings_v1';

  const DEFAULT_SETTINGS = {
    currency: '฿',
    darkKeypad: false,
    webhookUrl: '',
    expenseCategories: ['Food', 'Transport', 'Shopping', 'Bills', 'Health', 'Other'],
    incomeCategories: ['Salary', 'Freelance', 'Sales', 'Bonus', 'Other']
  };

  let settings = loadSettings();
  let transactions = loadTransactions();
  let entryType = 'expense';
  let selectedCategory = settings.expenseCategories[0] || 'Other';
  let period = 'today';
  let expression = '';

  const els = {
    historyList: document.getElementById('historyList'),
    sumIncome: document.getElementById('sumIncome'),
    sumExpense: document.getElementById('sumExpense'),
    sumNet: document.getElementById('sumNet'),
    periodTabs: document.querySelectorAll('.period-tab'),
    typeExpenseBtn: document.getElementById('typeExpenseBtn'),
    typeIncomeBtn: document.getElementById('typeIncomeBtn'),
    categoryStrip: document.getElementById('categoryStrip'),
    noteInput: document.getElementById('noteInput'),
    exprDisplay: document.getElementById('exprDisplay'),
    previewDisplay: document.getElementById('previewDisplay'),
    clearKeyBtn: document.getElementById('clearKeyBtn'),
    backspaceBtn: document.getElementById('backspaceBtn'),
    keypadGrid: document.getElementById('keypadGrid'),
    evalBtn: document.getElementById('evalBtn'),
    saveBtn: document.getElementById('saveBtn'),
    exportXlsxBtn: document.getElementById('exportXlsxBtn'),
    exportCsvBtn: document.getElementById('exportCsvBtn'),
    copySheetsBtn: document.getElementById('copySheetsBtn'),
    clearBtn: document.getElementById('clearBtn'),
    settingsBtn: document.getElementById('settingsBtn'),
    settingsModal: document.getElementById('settingsModal'),
    closeSettingsBtn: document.getElementById('closeSettingsBtn'),
    currencyInput: document.getElementById('currencyInput'),
    expenseCatsInput: document.getElementById('expenseCatsInput'),
    incomeCatsInput: document.getElementById('incomeCatsInput'),
    webhookInput: document.getElementById('webhookInput'),
    copyScriptBtn: document.getElementById('copyScriptBtn'),
    testWebhookBtn: document.getElementById('testWebhookBtn'),
    darkKeypadToggle: document.getElementById('darkKeypadToggle'),
    resetSettingsBtn: document.getElementById('resetSettingsBtn'),
    saveSettingsBtn: document.getElementById('saveSettingsBtn'),
    helpBtn: document.getElementById('helpBtn'),
    helpModal: document.getElementById('helpModal'),
    closeHelpBtn: document.getElementById('closeHelpBtn'),
    okHelpBtn: document.getElementById('okHelpBtn'),
    edgeHandleBtn: document.getElementById('edgeHandleBtn'),
    collapseOverlayBtn: document.getElementById('collapseOverlayBtn'),
    toast: document.getElementById('toast')
  };

  function hasBridge() {
    return typeof window.AndroidBridge !== 'undefined';
  }

  function loadSettings() {
    try {
      const raw = hasBridge()
        ? (window.AndroidBridge.loadSettings() || localStorage.getItem(STORAGE_SETTINGS_KEY))
        : localStorage.getItem(STORAGE_SETTINGS_KEY);
      if (!raw) return { ...DEFAULT_SETTINGS };
      const parsed = JSON.parse(raw);
      return {
        ...DEFAULT_SETTINGS,
        ...parsed,
        expenseCategories: Array.isArray(parsed.expenseCategories) && parsed.expenseCategories.length
          ? parsed.expenseCategories.slice(0, 6)
          : DEFAULT_SETTINGS.expenseCategories,
        incomeCategories: Array.isArray(parsed.incomeCategories) && parsed.incomeCategories.length
          ? parsed.incomeCategories.slice(0, 6)
          : DEFAULT_SETTINGS.incomeCategories
      };
    } catch (_) {
      return { ...DEFAULT_SETTINGS };
    }
  }

  function saveSettingsToStorage() {
    const json = JSON.stringify(settings);
    localStorage.setItem(STORAGE_SETTINGS_KEY, json);
    if (hasBridge()) {
      window.AndroidBridge.saveSettings(json);
    }
  }

  function loadTransactions() {
    try {
      const raw = hasBridge()
        ? (window.AndroidBridge.loadTransactions() || localStorage.getItem(STORAGE_TX_KEY))
        : localStorage.getItem(STORAGE_TX_KEY);
      const parsed = raw ? JSON.parse(raw) : [];
      return Array.isArray(parsed) ? parsed : [];
    } catch (_) {
      return [];
    }
  }

  function saveTransactionsToStorage() {
    const json = JSON.stringify(transactions);
    localStorage.setItem(STORAGE_TX_KEY, json);
    if (hasBridge()) {
      window.AndroidBridge.saveTransactions(json);
    }
  }

  let toastTimer = null;
  function showToast(msg) {
    els.toast.textContent = msg;
    els.toast.classList.add('show');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => els.toast.classList.remove('show'), 2200);
  }

  function applyTheme() {
    document.body.classList.toggle('dark-keypad', Boolean(settings.darkKeypad));
  }

  function getActiveCategories() {
    return entryType === 'income' ? settings.incomeCategories : settings.expenseCategories;
  }

  function renderCategories() {
    const cats = getActiveCategories();
    if (!cats.includes(selectedCategory)) {
      selectedCategory = cats[0] || 'Other';
    }
    els.categoryStrip.innerHTML = '';
    for (const cat of cats) {
      const btn = document.createElement('button');
      btn.type = 'button';
      btn.className = 'cat-chip' + (cat === selectedCategory ? ' active' : '');
      btn.textContent = cat;
      btn.addEventListener('click', () => {
        selectedCategory = cat;
        renderCategories();
      });
      els.categoryStrip.appendChild(btn);
    }
  }

  function renderDisplay() {
    els.exprDisplay.textContent = expression || '0';
    if (!expression) {
      els.previewDisplay.textContent = '';
      return;
    }
    const evaluated = LedgerCore.evaluateExpression(expression);
    if (evaluated !== null) {
      const hasOperator = /[+\-×÷()]/.test(expression.slice(1));
      els.previewDisplay.textContent = hasOperator
        ? `= ${LedgerCore.formatAmount(evaluated, settings.currency)}`
        : LedgerCore.formatAmount(evaluated, settings.currency);
    } else {
      els.previewDisplay.textContent = '...';
    }
  }

  function getVisibleTransactions() {
    return LedgerCore.filterTransactions(transactions, period);
  }

  function renderLedger() {
    const visible = getVisibleTransactions();
    const summary = LedgerCore.summarizeTransactions(visible);

    const inStr = LedgerCore.formatAmount(summary.income, settings.currency);
    const outStr = LedgerCore.formatAmount(summary.expense, settings.currency);
    const netStr = LedgerCore.formatAmount(summary.balance, settings.currency);

    els.sumIncome.textContent = inStr;
    els.sumExpense.textContent = outStr;
    els.sumNet.textContent = netStr;

    if (hasBridge() && period === 'today') {
      window.AndroidBridge.updateSummary(inStr, outStr, netStr);
    }

    els.historyList.innerHTML = '';
    if (visible.length === 0) {
      const empty = document.createElement('div');
      empty.className = 'empty-state';
      empty.textContent = 'No entries yet. Tap an amount on the keypad and press SAVE.';
      els.historyList.appendChild(empty);
      return;
    }

    for (const tx of visible) {
      const row = document.createElement('div');
      row.className = 'tx-row';

      const copyBtn = document.createElement('button');
      copyBtn.type = 'button';
      copyBtn.className = 'tx-copy';
      copyBtn.title = 'Copy entry';
      copyBtn.innerHTML =
        '<svg viewBox="0 0 24 24" width="17" height="17" fill="none" stroke="currentColor" stroke-width="2">' +
        '<rect x="9" y="9" width="11" height="11" rx="2"></rect>' +
        '<path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"></path>' +
        '</svg>';
      copyBtn.addEventListener('click', () => {
        const line = `${LedgerCore.formatLocalDate(tx.createdAt)}\t${tx.type}\t${tx.category}\t${tx.note || ''}\t${tx.amount}`;
        copyText(line, 'Entry copied');
      });

      const info = document.createElement('div');
      info.className = 'tx-info';

      const meta = document.createElement('div');
      meta.className = 'tx-meta';
      const timeStr = LedgerCore.formatLocalTime(tx.createdAt);
      const dateStr = LedgerCore.formatLocalDate(tx.createdAt).slice(5);
      const stamp = period === 'today' ? timeStr : `${dateStr} ${timeStr}`;
      const notePart = tx.note ? ` · ${tx.note}` : '';
      meta.textContent = `${tx.category}${notePart} (${stamp})`;

      const amt = document.createElement('div');
      amt.className = `tx-amount ${tx.type}`;
      const sign = tx.type === 'income' ? '+' : '-';
      amt.textContent = `${sign}${LedgerCore.formatAmount(tx.amount, settings.currency)}`;

      info.appendChild(meta);
      info.appendChild(amt);

      const delBtn = document.createElement('button');
      delBtn.type = 'button';
      delBtn.className = 'tx-del';
      delBtn.title = 'Delete entry';
      delBtn.textContent = '✕';
      delBtn.addEventListener('click', () => {
        transactions = transactions.filter((item) => item.id !== tx.id);
        saveTransactionsToStorage();
        renderLedger();
      });

      row.appendChild(copyBtn);
      row.appendChild(info);
      row.appendChild(delBtn);
      els.historyList.appendChild(row);
    }
  }

  function setEntryType(type) {
    entryType = type;
    els.typeExpenseBtn.classList.toggle('active', type === 'expense');
    els.typeIncomeBtn.classList.toggle('active', type === 'income');
    renderCategories();
  }

  function appendKey(key) {
    const operators = ['+', '-', '×', '÷'];
    if (operators.includes(key)) {
      if (!expression) {
        if (key === '-') expression = '-';
        renderDisplay();
        return;
      }
      const last = expression[expression.length - 1];
      if (operators.includes(last)) {
        expression = expression.slice(0, -1) + key;
        renderDisplay();
        return;
      }
    }
    if (expression.length >= 28) return;
    expression += key;
    renderDisplay();
  }

  function evaluateCurrent() {
    if (!expression) return null;
    const val = LedgerCore.evaluateExpression(expression);
    if (val === null) {
      showToast('Check math expression');
      return null;
    }
    expression = String(val);
    renderDisplay();
    return val;
  }

  const APPS_SCRIPT_CODE = `function doPost(e) {
  var sheet = SpreadsheetApp.getActiveSpreadsheet().getSheets()[0];
  if (sheet.getLastRow() === 0) {
    sheet.appendRow(['Date', 'Time', 'Type', 'Category', 'Note', 'Expression', 'Income', 'Expense', 'Net']);
  }
  var data = JSON.parse(e.postData.contents);
  var dt = new Date(data.createdAt || new Date());
  var tz = Session.getScriptTimeZone();
  var dateStr = Utilities.formatDate(dt, tz, 'yyyy-MM-dd');
  var timeStr = Utilities.formatDate(dt, tz, 'HH:mm');
  var amount = Number(data.amount) || 0;
  var isIncome = data.type === 'income';
  sheet.appendRow([
    dateStr, timeStr, isIncome ? 'Income' : 'Expense',
    data.category || 'Other', data.note || '', data.expression || String(amount),
    isIncome ? amount : 0, isIncome ? 0 : amount, isIncome ? amount : -amount
  ]);
  return ContentService.createTextOutput(JSON.stringify({ ok: true }))
    .setMimeType(ContentService.MimeType.JSON);
}`;

  async function syncWebhookIfConfigured(tx) {
    if (!settings.webhookUrl) return;
    if (hasBridge()) {
      window.AndroidBridge.uploadToSheet(settings.webhookUrl, JSON.stringify(tx), false);
      return;
    }
    try {
      await fetch(settings.webhookUrl, {
        method: 'POST',
        mode: 'no-cors',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(tx)
      });
    } catch (_) {
      // Local save still succeeds offline.
    }
  }

  function saveCurrentEntry() {
    const val = LedgerCore.evaluateExpression(expression);
    if (val === null || val <= 0) {
      showToast('Enter an amount > 0');
      return;
    }
    const tx = {
      id: `${Date.now()}-${Math.random().toString(36).slice(2, 7)}`,
      createdAt: new Date().toISOString(),
      type: entryType,
      category: selectedCategory,
      note: els.noteInput.value.trim(),
      expression: expression,
      amount: val
    };
    transactions.unshift(tx);
    saveTransactionsToStorage();
    syncWebhookIfConfigured(tx);

    expression = '';
    els.noteInput.value = '';
    renderDisplay();
    renderLedger();
    showToast(`Saved ${tx.type === 'income' ? '+' : '-'}${LedgerCore.formatAmount(val, settings.currency)}`);
  }

  function uint8ToBase64(bytes) {
    let binary = '';
    const chunkSize = 0x8000;
    for (let i = 0; i < bytes.length; i += chunkSize) {
      binary += String.fromCharCode.apply(null, bytes.subarray(i, i + chunkSize));
    }
    return btoa(binary);
  }

  function downloadBytes(bytes, filename, mimeType) {
    if (hasBridge()) {
      window.AndroidBridge.exportFile(uint8ToBase64(bytes), filename, mimeType);
      return;
    }
    const blob = new Blob([bytes], { type: mimeType });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = filename;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  }

  async function copyText(text, successMessage) {
    if (hasBridge()) {
      window.AndroidBridge.copyText(text);
      showToast(successMessage);
      return;
    }
    try {
      await navigator.clipboard.writeText(text);
      showToast(successMessage);
    } catch (_) {
      showToast('Clipboard unavailable');
    }
  }

  // Event wiring
  els.periodTabs.forEach((tab) => {
    tab.addEventListener('click', () => {
      period = tab.dataset.period;
      els.periodTabs.forEach((t) => t.classList.toggle('active', t === tab));
      renderLedger();
    });
  });

  els.typeExpenseBtn.addEventListener('click', () => setEntryType('expense'));
  els.typeIncomeBtn.addEventListener('click', () => setEntryType('income'));

  els.keypadGrid.addEventListener('click', (e) => {
    const btn = e.target.closest('button[data-key]');
    if (!btn) return;
    appendKey(btn.dataset.key);
  });

  els.clearKeyBtn.addEventListener('click', () => {
    expression = '';
    renderDisplay();
  });

  els.backspaceBtn.addEventListener('click', () => {
    expression = expression.slice(0, -1);
    renderDisplay();
  });

  els.evalBtn.addEventListener('click', evaluateCurrent);
  els.saveBtn.addEventListener('click', saveCurrentEntry);

  els.exportXlsxBtn.addEventListener('click', () => {
    const list = getVisibleTransactions();
    if (!list.length) {
      showToast('No entries to export');
      return;
    }
    const bytes = LedgerCore.buildXlsxBytes(list, settings.currency);
    const stamp = LedgerCore.formatLocalDate(new Date().toISOString());
    downloadBytes(
      bytes,
      `account-book-${period}-${stamp}.xlsx`,
      'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'
    );
    if (!hasBridge()) showToast('Exported Excel (.xlsx)');
  });

  els.exportCsvBtn.addEventListener('click', () => {
    const list = getVisibleTransactions();
    if (!list.length) {
      showToast('No entries to export');
      return;
    }
    const csv = LedgerCore.buildCsvContent(list);
    const stamp = LedgerCore.formatLocalDate(new Date().toISOString());
    const bytes = new TextEncoder().encode(csv);
    downloadBytes(bytes, `account-book-${period}-${stamp}.csv`, 'text/csv;charset=utf-8');
    if (!hasBridge()) showToast('Exported CSV');
  });

  els.copySheetsBtn.addEventListener('click', () => {
    const list = getVisibleTransactions();
    if (!list.length) {
      showToast('No entries to copy');
      return;
    }
    copyText(LedgerCore.buildTsvContent(list), 'Copied for Google Sheets!');
  });

  els.clearBtn.addEventListener('click', () => {
    if (!transactions.length) return;
    if (confirm('Clear all saved entries in this period (' + period + ')?')) {
      if (period === 'all') {
        transactions = [];
      } else {
        const visibleIds = new Set(getVisibleTransactions().map((t) => t.id));
        transactions = transactions.filter((t) => !visibleIds.has(t.id));
      }
      saveTransactionsToStorage();
      renderLedger();
      showToast('Cleared');
    }
  });

  // Settings modal
  els.settingsBtn.addEventListener('click', () => {
    els.currencyInput.value = settings.currency;
    els.expenseCatsInput.value = settings.expenseCategories.join(', ');
    els.incomeCatsInput.value = settings.incomeCategories.join(', ');
    els.webhookInput.value = settings.webhookUrl || '';
    els.darkKeypadToggle.checked = Boolean(settings.darkKeypad);
    els.settingsModal.classList.remove('hidden');
  });

  els.closeSettingsBtn.addEventListener('click', () => els.settingsModal.classList.add('hidden'));

  els.resetSettingsBtn.addEventListener('click', () => {
    settings = { ...DEFAULT_SETTINGS };
    saveSettingsToStorage();
    applyTheme();
    renderCategories();
    renderDisplay();
    renderLedger();
    els.settingsModal.classList.add('hidden');
    showToast('Settings reset');
  });

  els.copyScriptBtn.addEventListener('click', () => {
    copyText(APPS_SCRIPT_CODE, 'Apps Script copied!');
  });

  els.testWebhookBtn.addEventListener('click', async () => {
    const url = els.webhookInput.value.trim();
    if (!url) {
      showToast('Paste your Apps Script URL first');
      return;
    }
    if (url.includes('docs.google.com/spreadsheets')) {
      showToast('Use script.google.com/.../exec URL, not docs.google.com');
      return;
    }
    const testTx = {
      id: 'test-' + Date.now(),
      createdAt: new Date().toISOString(),
      type: 'expense',
      category: 'Test',
      note: 'Account Panel Test',
      expression: '1',
      amount: 1
    };
    if (hasBridge()) {
      window.AndroidBridge.uploadToSheet(url, JSON.stringify(testTx), true);
    } else {
      try {
        await fetch(url, {
          method: 'POST',
          mode: 'no-cors',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify(testTx)
        });
        showToast('Test sent! Check your Google Sheet');
      } catch (_) {
        showToast('Test failed');
      }
    }
  });

  els.saveSettingsBtn.addEventListener('click', () => {
    const parseList = (str, fallback) => {
      const items = str.split(',').map((s) => s.trim()).filter(Boolean).slice(0, 6);
      return items.length ? items : fallback;
    };
    const webhook = els.webhookInput.value.trim();
    if (webhook && webhook.includes('docs.google.com/spreadsheets')) {
      showToast('Use Apps Script /exec URL (see instructions below)');
      return;
    }
    settings = {
      currency: els.currencyInput.value.trim() || '฿',
      expenseCategories: parseList(els.expenseCatsInput.value, DEFAULT_SETTINGS.expenseCategories),
      incomeCategories: parseList(els.incomeCatsInput.value, DEFAULT_SETTINGS.incomeCategories),
      webhookUrl: webhook,
      darkKeypad: els.darkKeypadToggle.checked
    };
    saveSettingsToStorage();
    applyTheme();
    renderCategories();
    renderDisplay();
    renderLedger();
    els.settingsModal.classList.add('hidden');
    showToast('Settings saved');
  });

  // Help modal
  els.helpBtn.addEventListener('click', () => els.helpModal.classList.remove('hidden'));
  els.closeHelpBtn.addEventListener('click', () => els.helpModal.classList.add('hidden'));
  els.okHelpBtn.addEventListener('click', () => els.helpModal.classList.add('hidden'));

  // Register offline service worker only on http(s)
  if ('serviceWorker' in navigator && location.protocol.startsWith('http')) {
    navigator.serviceWorker.register('./sw.js').catch(() => {});
  }

  window.onEdgeHandleStateChanged = function (active) {
    if (!els.edgeHandleBtn) return;
    els.edgeHandleBtn.textContent = active ? 'Edge ON' : 'Edge OFF';
    els.edgeHandleBtn.classList.toggle('active', Boolean(active));
  };

  window.reloadFromAndroid = function () {
    settings = loadSettings();
    transactions = loadTransactions();
    applyTheme();
    renderCategories();
    renderDisplay();
    renderLedger();
  };

  if (hasBridge()) {
    const isOverlay = window.AndroidBridge.isOverlayMode();
    if (isOverlay && els.collapseOverlayBtn) {
      els.collapseOverlayBtn.classList.remove('hidden');
      els.collapseOverlayBtn.addEventListener('click', () => window.AndroidBridge.closePanel());
    } else if (!isOverlay && els.edgeHandleBtn) {
      els.edgeHandleBtn.classList.remove('hidden');
      els.edgeHandleBtn.addEventListener('click', () => window.AndroidBridge.toggleEdgeHandle());
      window.onEdgeHandleStateChanged(window.AndroidBridge.isEdgeHandleRunning());
    }
  }

  applyTheme();
  renderCategories();
  renderDisplay();
  renderLedger();
})();
