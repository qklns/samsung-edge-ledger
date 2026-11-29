# EdgePanelLedger (S22U Account Panel)

A Samsung Galaxy S22 Ultra Edge-Panel style **Income & Expenditure Account Book** with a built-in calculator keypad, offline Excel (`.xlsx` / `.csv`) export, and automatic Google Sheets upload.

---

## Screenshots

| Samsung Edge Panel | Full App & Excel/Sheets Export |
| :---: | :---: |
| <img src="./docs/screenshots/samsung-edge-panel.png" width="260" alt="Samsung Edge Panel" /> | <img src="./docs/screenshots/samsung-account-panel.png" width="260" alt="Account Panel Full App" /> |

---

## Download APK (Direct Phone Install — No PC Needed)

Users can download and install the APK directly on their phone:

- **[Download EdgePanelLedger.apk (Latest Release)](https://github.com/qklns/edgePanelLedger/releases/latest/download/EdgePanelLedger.apk)**

1. Open the link above on your **Samsung Galaxy S22 Ultra** (or any Android phone).
2. Tap the downloaded **`EdgePanelLedger.apk`** file in your browser downloads or **My Files**.
3. If Android asks, allow **Install unknown apps** for your browser / My Files, then tap **Install**.
4. Open **Account Panel**, then enable it in **Settings → Display → Edge panels → Panels** (or tap **`Edge OFF`** inside the app for the floating edge handle).

---

## Features

- **Calculator-Style Two-Column Edge Panel:**
  - **Left Panel:** Live `Today` Income / Expense / Net summary, recent transactions with 1-tap copy (`⧉`) for Google Sheets, and `⚙` Settings shortcut.
  - **Right Keypad Card:** `- Out` / `+ In` toggle, up to 6 customizable 1-tap category pills, dark/light theme support, and a full math keypad (`0–9`, `00`, `.`, `+`, `-`, `×`, `÷`, `(`, `)`, `C`, `⌫`, `=`, `SAVE`). Pressing `SAVE` automatically evaluates expressions (e.g. `45+20` → `65`) and logs the entry.
- **Native Samsung Edge Panel + Floating Edge Handle:**
  - Registers with Samsung One UI (`SemCocktailBarManager`, `edge_single_plus` mode) so it runs directly inside Samsung's native **Edge Panels** when supported.
  - Also includes an **Appear on top** floating edge swipe handle (`EdgeOverlayService`) inside the app that works on any Android / One UI version.
- **Excel & Google Sheets:**
  - **Offline `.xlsx` export** (2-sheet Excel workbook: `Transactions` + `Summary`, zero external dependencies).
  - **UTF-8 BOM `.csv` export** (Thai & special characters open cleanly in Microsoft Excel).
  - **Automatic Google Sheets upload** on every `SAVE` (both from the Edge Panel and inside the app) via Google Apps Script.

---

## How to Install on Samsung Galaxy S22 Ultra (Android APK)

### Prerequisites
- Windows / macOS / Linux with **JDK 17+** (or JDK 24 with Gradle 9.1+)
- **Android SDK** (`platform-tools` / `adb`, `platforms;android-36`, `build-tools;36.0.0`) or Android Studio

### 1. Build & Install via USB (`adb`)
1. On your S22 Ultra, enable **Developer options** (**Settings → About phone → Software information → tap Build number 7 times**).
2. Enable **Settings → Developer options → USB debugging**.
3. Connect your phone to your PC via USB and tap **Allow** on the *"Allow USB debugging?"* prompt.
4. Build and install the debug APK:
   ```powershell
   cd android-app
   .\gradlew.bat assembleDebug
   adb install -r .\app\build\outputs\apk\debug\app-debug.apk
   adb shell am start -n com.s22u.accountpanel/.MainActivity
   ```
   *(On macOS/Linux, use `./gradlew assembleDebug`.)*

### 2. Enable in Samsung Edge Panels (or Floating Edge Handle)
- **Samsung Native Edge Panel:** Open **Settings → Display → Edge panels → Panels** and enable **Account Panel**. Swipe the Edge handle from the side of your screen to use the keypad directly inside Samsung's Edge Panel.
- **Floating Edge Handle (works on all One UI versions):** Open **Account Panel**, tap **`Edge OFF`** in the top-right header, and allow **Appear on top** permission. Drag the right-edge pill vertically to position it, and tap or swipe left to open the full 2-column panel over any app.

---

## How to Set Up Google Sheets Auto-Upload

1. Create or open a Google Sheet with a `Transactions` tab (optional header row: `Date | Time | Type | Category | Note | Expression | Income | Expense | Net`).
2. In **Account Panel** on your phone, tap **`⚙` (Settings)** → **`Copy Apps Script`** (or copy [`google-apps-script.gs`](./google-apps-script.gs)).
3. In Google Sheets, go to **Extensions → Apps Script**, paste the script, and save (**Ctrl+S**).
4. Click **Deploy → New deployment → Select type: Web app**:
   - **Execute as:** `Me`
   - **Who has access:** `Anyone`
5. Authorize the script when prompted, copy the generated **`https://script.google.com/macros/s/.../exec`** URL, and paste it into **Account Panel → `⚙` Settings → Google Sheets Auto-Upload**.
6. Tap **`Test Upload`** to confirm a test row appears in your Sheet, then tap **`Save`**.

---

## How to Run as a Web App (PWA) Without Building an APK

1. Start the built-in static server:
   ```powershell
   node server.js
   ```
   This serves the app on port `8765` (`http://<YOUR_PC_IP>:8765`).
2. Open it in **Samsung Internet** or **Chrome** on your phone and tap **Add to Home screen**.
3. Pin the shortcut to your S22 Ultra's **Apps Edge Panel** and open it in **Pop-up view** for a floating mini window.

---

## Development & Tests

Run the unit checks for expression parsing, summaries, CSV/TSV formatting, and `.xlsx` ZIP/XML generation:
```powershell
node verify.test.js
```

### Project Files
- `index.html`, `styles.css`, `app.js`, `ledger-core.js` — Core UI, math parser, and offline `.xlsx`/`.csv` exporter
- `manifest.webmanifest`, `sw.js`, `icon.svg`, `server.js` — Offline PWA files & local server
- `google-apps-script.gs` — Google Apps Script `doPost` webhook handler
- `verify.test.js` — Node.js verification test suite
- `android-app/` — Native Android wrapper (`MainActivity`, `EdgeOverlayService`, `SamsungEdgeProvider`, `AccountBridge`, `AccountStore`, `SheetUploader`)
