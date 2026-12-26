# Hisaab Kitaab

[![Download for Android](docs/download-button.svg)](https://github.com/malikabdulah/HisaabKitaab/releases/latest/download/HisaabKitaab.apk)

Android 8.0 or later.

A local-first personal finance app for Android (PKR, English). No account, no internet permission.
Working title and package name are provisional. **Not production-ready:** see "Not built yet".

## Install on a phone

1. In the phone's browser, tap **Download for Android** above.
2. Open `HisaabKitaab.apk`. Android asks once to allow installs from that browser.

If Play Protect asks to scan the app, let it. The app is not on the Play Store, so Android may say it does not recognise the developer.

Needs Android 8.0 or later. Every version is signed with the same key, so newer ones install over older ones and keep the records.
Make an encrypted backup first anyway: removing the app also removes its records.

## Build

Needs JDK 21, and Android SDK `platforms;android-36`, `build-tools;36.0.0`, `platform-tools`.
Put `sdk.dir=/path/to/sdk` in `local.properties` or set `ANDROID_HOME`.

    ./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
    ./gradlew testDebugUnitTest lintDebug
    adb install -r app/build/outputs/apk/debug/app-debug.apk

Device tests: `./gradlew connectedDebugAndroidTest`. `PerformanceTest` loads 10,000 synthetic entries and logs timings under `HKPerf`. `CoreJourneyTest` needs cleared app data
(`adb shell pm clear com.example.hisaabkitaab`). Tests must only ever run on an emulator or spare device.

To try capture without a bank, paste a fictional alert in the review inbox, for example
`Your account ****1234 was debited PKR 1,250.00. Ref TEST-001.`

## Working

- Accounts: cash, bank, wallet, credit card; rename, archive, restore; balance checks (reconciliation) with explicit adjustments.
- Transactions: expense, income, transfer with fee, card payment; edit with history kept, reverse, notes.
- Refunds linked to the original expense, or explicitly unlinked. They lower spending and are never income.
- Split bills (equal, by amount, by percent), money lent and borrowed, repayments, and bills someone paid for you, tracked per person.
- Funds: set aside your own money, spend or refund through a fund, move between funds; hold money for someone else without it counting as income or spending.
- Events that group spending for a trip or occasion, with your own spending, what you paid and what others owe.
- Monthly review: comparison with the month before, a checklist, and closing that notices later changes.
- Home screen widgets (quick add, daily budget with amounts hidden until allowed) and launcher shortcuts.
- Rules that remember a category, account, fund or title for a shop or account number. They fill in forms, alerts and blank import rows, say why, and can be applied to past transactions with a preview and undo.
- Regular bills and income: due dates, optional reminders, matching to alerts or recorded payments, skipping, and suggestions from history. Nothing is posted until confirmed.
- Insights: income and spending for six months, each category's share, and cash in and out.
- Available to spend and a per-day figure, with the full calculation shown.
- Activity: search, and filters by type, account, category, date and amount.
- Categories: add, rename, archive, subcategories. Monthly budgets. Month can start on day 1–28.
- Notion/CSV import with column choice, preview, duplicate protection and undo. CSV export. Encrypted backup and restore.
- Home: a shop scale that weighs the month's income against spending, by category, account or shop. A number pad shows what an amount would do to the month, the budget and the daily figure before it is recorded.
- Bank statements saved as CSV, money in and out together, checked against their own running balance and against what is already recorded. PDF and scanned statements are not supported.
- Balances your bank reports: start an account from one, or compare it with the records at that moment. Differences are explained before an adjustment is offered.
- Brokers: money on its way and money that arrived, dividends, charges, dated values and a monthly target, all kept apart from everyday money. "Free to invest" shows every line it takes off. The app never moves money or places orders.
- Loans one by one: due dates, installments, repayments for one loan, writing off, a statement and a reminder you send yourself.
- Receipt photos, shrunk and kept in the encrypted database. They are not part of backups.
- Insights also shows a savings rate, an estimate for the month, unusual amounts, yearly cost of regular bills and price changes, and replays the month on the scale.
- Backups are opened again after saving to prove they can be read, with a reminder when one is due.
- Bank messages and emails pasted or shared into a review inbox, matched with what is already there. Every detection needs review. Reading them automatically from the notifications of chosen apps, or of SMS senders you add, is only in builds made from source (`assembleDebug`).
- App lock, hidden amounts, light/dark theme, delete all.

## Not built yet

- Backups that make themselves. A backup needs a passphrase, and the app does not store it, so this waits for a decision on how to keep it safe.
- PDF statements. Reading them needs a new library or Android 15.
- Per-row editing in the import preview, selective export, custom ranges in Insights, tablet and foldable layouts, notification digest.
- Editing split bills, loans and refunds in place (reverse and re-add). Funds: target dates, expected allowances, splitting one payment across funds, and marking a split bill as paid from a fund.
- Regular transfers and quiet hours for reminders. Automatic confirmation by rule (needs a verified alert format), rules by event or source chosen by hand, a reminder to close the month, and a printable monthly summary.
- A full Urdu version.

## Not verified

Tested on emulators running Android 8.0 (API 26) and 16 (API 36). Not tested: physical devices, Android versions in between, TalkBack, real bank alerts, ledgers over 10,000 entries.

## Docs

[Handoff](HANDOFF.md) · [Decisions](DECISIONS.md) · [Ledger invariants](docs/ledger-invariants.md) · [Files format](docs/import-export-format.md) ·
[Privacy](PRIVACY.md) · [Security](SECURITY.md) · [Supported alerts](SUPPORT_MATRIX.md) · [Alert formats](docs/alert-formats.md)
