# AGENTS.md — จดกัน (JotGun)

Project context and guardrails for AI agents working on `palm-te/jotgun` (from Desktop, Android Remote Control, or Cloud Remote Agents).

## Overview

**จดกัน (JotGun)** is a lightweight Android expense & group-splitting app (Android 9+ / API 28–35, Java 17, package `th.co.harngun`, no external UI libraries) paired with Google Sheets + Google Apps Script (`backend/Code.gs`). Slip images stay on-device and are parsed offline via Tesseract4Android (`app/libs/ocr.aar` + `app/src/main/assets/tessdata/{tha,eng}.traineddata`).

## Codebase Map

- `app/src/main/java/th/co/harngun/Main.java` — Activity lifecycle, navigation, shared state and screen composition. All classes below live in the same Java package.
- Screens live in `DashboardScreen`, `SlipScreen`, `TransactionsScreen` and `SettingsScreen`. Shared views and formatting live in `MaterialComponents`, `AppTheme` and `DisplayFormats`.
- Entry review uses `TransactionEditor` and `SplitController`. See also `SlipScanner`, `CategoryManager`, `MemberManager`, `CreditCardManager`, `CreditCardScreen`, `PdfItemEditor`, `RecurringManager` and `RecurringScreen`.
- `GoogleSheetsSync` coordinates foreground sync, `LedgerRepository` merges cached and pending entries, and `BackupRecovery` handles recovery and rollover prompts.
- `app/src/main/java/th/co/harngun/I18n.java` — Thai/English localization helper (`t(th, en)`), default `"th"`, persisted in `SharedPreferences("mode")` under key `"lang"`.
- `app/src/main/java/th/co/harngun/Photos.java` — MediaStore & SAF folder slip scanning + Tesseract OCR.
- `app/src/main/java/th/co/harngun/Rules.java` — Regex parsers for Thai banks, amounts, dates, and destinations (pure Java).
- `app/src/main/java/th/co/harngun/Group.java` — Expense split, settlement, transfer math, and concurrent category merge (pure Java).
- `app/src/main/java/th/co/harngun/Sync.java` — AES-GCM Android KeyStore token encryption and HTTPS JSON sync with `backend/Code.gs`.
- `app/src/main/res/values/strings.xml` & `values-en/strings.xml` — Localized launcher app name (`จดกัน` / `JotGun`).
- `backend/Code.gs` — Standalone Google Apps Script Web App API for group sheets, invites, member renames, and shared categories.
- `HarnGun-Sample-v3.1.xlsx` — Google Sheets template (`Transactions`, `Calc`, `Summary`, `Members`).
- `signing/` — Signing setup guide (`signing/README.md`).
- `.github/workflows/android.yml` — GitHub Actions CI & automated tag-release workflow.

## Critical Guardrails

1. **Preserve Google Sheets / `Code.gs` compatibility:**
   - Never translate or alter stored values sent to Google Sheets (`payment_method`: `เงินสด`, `โอนเงิน`, `บัตรเครดิต`, `บัตรเดบิต`, `กระเป๋าเงินดิจิทัล`, `อื่น ๆ`; `bank`: `อื่น ๆ`; `type`: `expense`, `settlement`, `transfer`; `source`: `Slip`, `App`, `Sheet`).
   - Translate **display labels only** in `I18n.java` so users in the same group can use Thai or English without breaking Sheets data validation or requiring `Code.gs` redeployment.
2. **Bilingual UI (Thai default / English):**
   - Every new user-facing string in Android code must use `I18n.t(th, en)`.
   - Never match localized UI strings in control logic (e.g. compare against helper constants like `Sync.joinExpired()`, not hardcoded Thai prefixes).
3. **Keep core logic pure Java:**
   - Do not add `android.*` imports to `Group.java`, `Rules.java`, or `I18n.java` so `tests/RulesTest.java` stays runnable with plain `javac`/`java`.
4. **Slip / Entry form layout (`TransactionEditor.edit`):**
   - Keep slip image preview at `220dp` and keep high-frequency fields at the top: `Description → Amount → Destination → Category → Date → Type/Payer/Split → Payment method/Bank → Note`, so category auto-suggestion from `Destination` is immediately visible without scrolling past split checkboxes.
5. **Signing key & secrets:**
   - Never commit decrypted `.keystore`/`.jks` files or the recovery password.
   - Expected APK signing certificate SHA-256 (required to update over existing installs):
     `0ff346bddbe024b93c49197c4396f619965e7c24f922fc35e8c5b7723261ca25`.
6. **Pure-data Google Sheets, formula budget & lock hygiene (`backend/Code.gs`):**
   - Treat `Transactions` as a pure-data table; never generate or rewrite heavy per-row formulas across 5,000-row sheets (`Calc` tab is deprecated for 5,000-row Hub sheets — writing 55,000 nested formulas crashes Google Sheets with HTTP 503).
   - Never hold `LockService.getScriptLock()` during read-only actions (`list`, `folders`, `hubGroups`) or `recoverSheet` so a slow/unavailable sheet cannot block other groups or recovery.
   - Always return a structured `code` (`AUTH_FAILED`, `LOCK_TIMEOUT`, `SHEET_UNAVAILABLE`, `UPDATE_REQUIRED`, `VALIDATION_ERROR`) in `doPost` error responses and log full stacks via `console.error`.

## Tests & CI/CD (GitHub-First Workflow)

- **Automated CI (`.github/workflows/android.yml`):** Every push or PR to `main` runs `node tests/sheet.cjs`, `python3 tests/verify_template.py`, `RulesTest`, uses `SIGNING_KEYSTORE_GPG_BASE64` and `SIGNING_RECOVERY_PASSWORD` for trusted builds (both required for releases, PRs use a temporary key), runs `./gradlew assembleDebug lintDebug`, verifies the SHA-256 certificate with `apksigner`, and uploads the signed APK artifact.
- **Cutting a new release (e.g. `0.3.8`):**
  1. Increment `versionCode` and `versionName` in `app/build.gradle`.
  2. Update `README.md` with release notes.
  3. Push to `main` and push tag `v0.3.8`.
  4. GitHub Actions automatically archives `v0.3.8/` (APK, source zip, `Code.gs`, `HarnGun-Sample-v3.1.xlsx`, `README.md`, `jotgun.png`, `SHA256SUMS`) to the `downloads` branch and creates the GitHub Pre-release.
