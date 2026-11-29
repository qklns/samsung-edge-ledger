# S22U Account Panel

A Samsung Galaxy S22 Ultra Edge-Panel style **Income & Expenditure Account Book** with built-in calculator keypad, offline Excel (`.xlsx` / `.csv`) export, and live Google Sheets sync.

## Features
- **Two-Column Edge Panel UI:** Dark ledger history & Today/Month/All totals on the left, One UI keypad card on the right.
- **Built-in Math Keypad:** Supports `+`, `-`, `×`, `÷`, `(`, `)` expressions (auto-evaluates on `SAVE`).
- **Up to 6 1-Tap Categories:** Separate customizable Expense & Income categories + currency symbol + Dark/Light keypad theme.
- **Native Samsung Edge Panel + Floating Edge Handle:** Includes both a `SemCocktailBarManager` Edge Panel provider (`edge_single_plus`) and a `SYSTEM_ALERT_WINDOW` floating edge swipe handle.
- **Excel & Google Sheets:**
  - Offline 2-sheet `.xlsx` generator (`Transactions` + `Summary`)
  - UTF-8 BOM `.csv` export and tab-separated clipboard copy
  - Automatic Google Sheets upload via Apps Script (`google-apps-script.gs`)

## Project Structure
- `index.html`, `styles.css`, `app.js`, `ledger-core.js` — Core Account Panel UI, calculator parser, and offline `.xlsx`/`.csv` exporter
- `google-apps-script.gs` — Google Apps Script webhook for live Google Sheets sync
- `verify.test.js` — Node.js unit checks for math & export output (`node verify.test.js`)
- `android-app/` — Android Gradle/Kotlin app wrapping the UI with `EdgeOverlayService`, `SamsungEdgeProvider`, and `AccountBridge`
