/**
 * AZ's Mobile Cafe: repair requests → Google Sheet
 *
 * Paste this whole file into the sheet's Apps Script editor (Extensions → Apps Script),
 * run setup() once, then deploy it as a web app. Full steps: deploy/google-sheet/README.md
 *
 * The backend sends one row per tracking ID. A new tracking ID adds a row; a known one
 * updates its row in place (status, completed date, rating, review).
 */

const SHEET_NAME = 'Repair Requests';

// Column order in the sheet, and the field the backend sends for each column.
const COLUMNS = [
  ['Tracking ID', 'trackingId'],
  ['Submitted', 'submitted'],
  ['Customer Name', 'name'],
  ['Phone', 'phone'],
  ['Email', 'email'],
  ['Address', 'address'],
  ['Brand', 'brand'],
  ['Model', 'model'],
  ['Problem', 'problem'],
  ['Customer Notes', 'notes'],
  ['Status', 'status'],
  ['Progress %', 'progress'],
  ['Last Updated', 'lastUpdated'],
  ['Completed On', 'completedOn'],
  ['Rating', 'rating'],
  ['Review', 'review'],
];
const PHONE_COL = 4;
const STATUS_COL = 11;

/**
 * Run from the editor: builds the sheet (headings, filters, status colours) and prints the
 * secret for the server. Safe to run again: it keeps the existing secret and data.
 */
function setup() {
  const sheet = getSheet_();
  const props = PropertiesService.getScriptProperties();
  let secret = props.getProperty('SECRET');
  if (!secret) {
    secret = Utilities.getUuid().replace(/-/g, '') + Utilities.getUuid().replace(/-/g, '');
    props.setProperty('SECRET', secret);
  }
  addStatusColours_(sheet);
  addFilters_(sheet);
  sheet.getRange(1, STATUS_COL).setNote('This sheet is a copy. Change the status in the staff portal: it updates this sheet and notifies the customer.');
  Logger.log('Sheet ready: "' + SHEET_NAME + '"');
  Logger.log('GOOGLE_SHEET_SECRET=' + secret);
}

/** Opening the web app URL in a browser shows this, so you can check the link works. */
function doGet() {
  return ContentService.createTextOutput("AZ's Mobile Cafe sheet sync is running.");
}

function doPost(e) {
  let body;
  try {
    body = JSON.parse(e.postData.contents);
  } catch (err) {
    return reply_({ ok: false, error: 'bad-json' });
  }
  const secret = PropertiesService.getScriptProperties().getProperty('SECRET');
  if (!secret || body.secret !== secret) return reply_({ ok: false, error: 'unauthorized' });
  if (body.action !== 'upsert' || !Array.isArray(body.rows)) return reply_({ ok: false, error: 'bad-request' });

  const lock = LockService.getScriptLock();
  if (!lock.tryLock(25000)) return reply_({ ok: false, error: 'busy' });
  try {
    return reply_({ ok: true, count: upsert_(body.rows) });
  } finally {
    lock.releaseLock();
  }
}

function upsert_(rows) {
  const sheet = getSheet_();
  const width = COLUMNS.length;
  const last = sheet.getLastRow();

  // Tracking ID → sheet row number
  const index = {};
  if (last > 1) {
    sheet.getRange(2, 1, last - 1, 1).getValues().forEach(function (r, i) {
      if (r[0]) index[String(r[0]).trim()] = i + 2;
    });
  }

  const toAppend = [];
  const pending = {}; // Tracking ID → position in toAppend (same ID twice in one batch: the later one wins)
  let count = 0;
  rows.forEach(function (row) {
    const id = String(row.trackingId || '').trim();
    if (!id) return;
    const values = COLUMNS.map(function (c) { return clean_(row[c[1]]); });
    if (index[id]) {
      sheet.getRange(index[id], 1, 1, width).setValues([values]);
    } else if (pending[id] !== undefined) {
      toAppend[pending[id]] = values;
    } else {
      pending[id] = toAppend.length;
      toAppend.push(values);
    }
    count++;
  });

  if (toAppend.length) {
    const start = sheet.getLastRow() + 1;
    ensureRows_(sheet, start + toAppend.length - 1);
    sheet.getRange(start, PHONE_COL, toAppend.length, 1).setNumberFormat('@');
    sheet.getRange(start, 1, toAppend.length, width).setValues(toAppend);
  }
  return count;
}

// Grows the sheet before writing past its last row. Rows go in above the bottom row, so the
// filter and the status colours stretch to cover them.
function ensureRows_(sheet, lastNeeded) {
  const max = sheet.getMaxRows();
  if (lastNeeded >= max) sheet.insertRowsBefore(max, lastNeeded - max + 500);
}

// Filter arrows on every heading (for example, show only Pending or only Completed).
function addFilters_(sheet) {
  if (!sheet.getFilter()) sheet.getRange(1, 1, sheet.getMaxRows(), COLUMNS.length).createFilter();
}

function getSheet_() {
  const ss = SpreadsheetApp.getActiveSpreadsheet();
  let sheet = ss.getSheetByName(SHEET_NAME);
  if (!sheet) sheet = ss.insertSheet(SHEET_NAME);
  if (sheet.getLastRow() === 0) {
    const header = COLUMNS.map(function (c) { return c[0]; });
    sheet.getRange(1, 1, 1, header.length).setValues([header])
      .setFontWeight('bold').setBackground('#0B0B0D').setFontColor('#E9C46A');
    sheet.setFrozenRows(1);
    sheet.getRange(1, PHONE_COL, sheet.getMaxRows(), 1).setNumberFormat('@');
    sheet.autoResizeColumns(1, header.length);
  }
  return sheet;
}

function addStatusColours_(sheet) {
  const range = sheet.getRange(2, STATUS_COL, sheet.getMaxRows() - 1, 1);
  const colours = { 'Pending': '#FFF4CC', 'In Progress': '#DCEBFB', 'In Journey': '#EDE3FB', 'Completed': '#DFF3E2' };
  const rules = Object.keys(colours).map(function (s) {
    return SpreadsheetApp.newConditionalFormatRule().whenTextEqualTo(s)
      .setBackground(colours[s]).setRanges([range]).build();
  });
  sheet.setConditionalFormatRules(rules);
}

// Customer text starting with = + - @ would run as a formula in Sheets; store it as plain text.
function clean_(v) {
  if (v === null || v === undefined) return '';
  if (typeof v === 'number') return v;
  const s = String(v);
  return /^[=+\-@]/.test(s) ? "'" + s : s;
}

function reply_(obj) {
  return ContentService.createTextOutput(JSON.stringify(obj)).setMimeType(ContentService.MimeType.JSON);
}
