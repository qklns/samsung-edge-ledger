/**
 * Optional Google Apps Script for live Google Sheets sync.
 * 1. Open Google Sheets -> Extensions -> Apps Script
 * 2. Paste this code -> Deploy -> New deployment -> Web app (Execute as: Me, Who has access: Anyone)
 * 3. Copy the Web App URL into Account Panel -> Settings -> Webhook URL
 */
function doPost(e) {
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
    dateStr,
    timeStr,
    isIncome ? 'Income' : 'Expense',
    data.category || 'Other',
    data.note || '',
    data.expression || String(amount),
    isIncome ? amount : 0,
    isIncome ? 0 : amount,
    isIncome ? amount : -amount
  ]);

  return ContentService.createTextOutput(JSON.stringify({ ok: true }))
    .setMimeType(ContentService.MimeType.JSON);
}
