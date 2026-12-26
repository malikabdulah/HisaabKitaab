# Handoff

Everything a new developer or AI assistant needs to carry on with this app. Written 26 December 2026.

**To start in ChatGPT:** attach this file, or connect the GitHub repository and choose the branch `arhamshakeel`. Then paste:

> Read HANDOFF.md first, then README.md, DECISIONS.md and docs/. We are working on the branch `arhamshakeel`. Follow the rules in HANDOFF.md. Before changing anything, tell me in plain words what you understood and what you suggest doing next.

## What this is

Hisaab Kitaab is an offline money tracker for Android, for everyday people in Pakistan. It records what one person earns, spends, moves, lends and sets aside. There is no account, no server and no internet permission.

- Kotlin, Jetpack Compose, Material 3. Room with SQLCipher, so the database is encrypted. Android 8.0 and later (minSdk 26, compileSdk 36).
- Money is always a whole number of paisa in a `Long`. Never use floating point for money.
- Double-entry ledger underneath, plain words on top. Entries are reversed, never erased.

## Where things stand

- Branch: `arhamshakeel`. It holds all of the work below. `main` belongs to the repository owner.
- `main` has a different redesign (version 0.4.0, "island"). It clashes with this branch in 13 files, mostly Home, theme and forms. Nobody has decided yet which look wins. Do not merge the two without asking.
- Database version 12. Versions 1 to 12 upgrade automatically and there is a test for it.

| Restore point | What it brings back |
|---|---|
| tag `home-before-gulabi` | Green Home with the shop scale |
| tag `home-before-tarazu` | Wavy blue balance card |
| tag `home-before-waves` | The original simple Home |

## Rules the owner of this branch has set

1. Push only to `arhamshakeel`. Never push to `main`, and do not make more branches.
2. Do not put the name of any AI assistant in commits, pull requests or files.
3. Upload work to GitHub, with a tag before any big change, so it is easy to go back.
4. Show a picture or sample of a design first. Build it only after a clear yes.
5. Test on the emulator with made-up data. Do not read messages on a real phone unless asked in that moment.
6. Explain things simply. The owner is not a programmer.
7. Ask before adding a permission, a library, or anything that changes how data is kept.
8. New app screens follow these 18 principles: left-align text, one icon set, real names and pictures, color comes last, one-line titles, short labels, equal spacing, fewer lines, names wrap, no gradients, one card style, same crop, status bar, keyboard-safe, group settings, human dates, pressed states, real app icon.

## Promises the app makes

These must stay true after every change.

- No internet permission, and no permission to read SMS.
- Nothing is recorded without the user confirming it.
- The text of a bank message is never stored or logged, only the few facts read from it.
- Existing records and older backups keep working. Every new database shape gets a new version number.
- Money moved between the user's own accounts is never income or spending.

## The look

- "Gulabi": rose at the top, dark plum for buttons, petrol for income, pomegranate for spending. Everything else is neutral and leans towards rose. All colours are in `core/ui/Theme.kt`.
- Font: Anek Latin, bundled in `res/font`.
- Six-sided weights (`WeightShape` in `core/ui/Shapes.kt`) for category icons and the + button.
- The scale is `domain/scale/Tarazu.kt` (rules, tested) and `Scale` in `feature/HomeUi.kt` (drawing). One weight per group, heaviest at the bottom.

## Where the code is

All under `app/src/main/kotlin/com/example/hisaabkitaab/`.

| Folder | What it holds |
|---|---|
| `domain/` | Rules without Android: ledger, alerts, budget, loans, insights, scale. Start here. |
| `data/local/` | Tables and queries |
| `data/repository/` | The only place that writes to the ledger |
| `data/importexport/` | CSV, bank statements, backups |
| `feature/` | Screens. `AppShell.kt` connects them, `HomeUi.kt` is Home, `AddBar.kt` is the bar and number pad |
| `platform/` | Notifications, widgets, reminders |

Money rules are in `domain/ledger/PostingFactory.kt` and explained in `docs/ledger-invariants.md`. Reasons for choices are in `DECISIONS.md`.

## What was built most recently

| Area | Works now |
|---|---|
| Home | Scale, spending by category, account or shop, activity by day |
| Number pad | Shows the effect on month, budget and daily figure before saving. Calculator, date, add another, favourites |
| Alerts | Reads amount, direction, fee, balance, date and kind. Ignores codes, requests and failed payments. Emails can be shared in |
| Matching | Same payment from two channels, already typed in, own transfers, cash from an ATM, refunds. Always offered, never automatic |
| Balances | Start an account from a reported balance, or compare one with the records at that time |
| Statements | CSV with money in and out, checked against its own running balance. Undo works |
| Brokers | Money on its way, arrived, dividends, charges, values, monthly target, free to invest |
| Loans | Each loan by itself, due dates, installments, write-off, statement and reminder |
| Insights | Savings rate, month estimate, unusual amounts, yearly cost of bills, month played back on the scale |
| Safety | Receipt photos, backups opened again after saving, backup reminder |

## Tests

- 124 unit tests pass.
- 126 device tests. In the last full run 124 passed. The other two looked for "December 2026" where Home now shows "December". Those tests were corrected and passed when their group of 13 was run again. The whole set has not been run again since.
- `PeopleTest.backupKeepsPeopleAndRejectsOverpaid` failed once in an earlier full run and passed by itself. It expects a fixed order for entries saved in the same instant.

Not checked: a real phone, a screen reader, very large text on the newest screens, and any real bank's messages. Every alert and statement format was tested with invented examples only.

## What is left

Suggested order:

1. Run every device test again, then try the app on a real phone.
2. Decide what to do about the two designs, this branch and `main`.
3. Check alert formats against real messages, with names, numbers and references removed first. `docs/alert-formats.md` explains how to add one.
4. Automatic backups. A backup needs a passphrase, which the app does not store. Someone has to decide whether a key protected by the phone may be kept for this.
5. PDF statements. They need a new library, or Android 15.
6. A full Urdu version.
7. Smaller items under "Not built yet" in `README.md`.

## Build and test

Needs a JDK (17 was used for this work) and the Android SDK with platform 36 and build tools 36.0.0. Set `JAVA_HOME` and `ANDROID_HOME` first.

```
./gradlew assembleDebug            # the app: app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest        # unit tests, about 15 seconds
./gradlew connectedDebugAndroidTest  # device tests, about 5 minutes
```

Device tests erase the app's data, so run them only on an emulator. The debug build can read notifications from chosen apps; the release build cannot, on purpose.

Install on a phone with USB debugging on, keeping its records:

```
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Saving work to GitHub

```
git checkout arhamshakeel
git pull
git add -A
git commit -m "Say what changed in plain words"
git push origin arhamshakeel
```

To look at an older version without losing anything: `git checkout home-before-gulabi`, and `git checkout arhamshakeel` to come back.
