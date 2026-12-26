# Changelog

## Unreleased

- Adding an entry is quicker: amount, account, date and category sit on one panel with number keys. It suggests the account you used last and puts your most used categories first. "Details" opens the full form with everything kept.
- One colour each for money in (green) and money spent (coral), in lists, categories, budgets and charts. The chart colours are darker and easier to tell apart, also with colour blindness.

## 0.4.0

- New look for the whole app: coloured islands, stones and a new font, in light and dark. Every feature is still there, and how money is recorded and calculated has not changed.
- Home: the balance, the month and your accounts sit on one island, with shortcuts to the review inbox, monthly review, split, lend and bills below it.
- New: six dark looks to choose from in Settings.
- New app icon, widget look and chart colours.
- New, in builds made from source only: notification capture can read bank SMS from senders you add. Other messages are ignored, unread messages shown together are read one at a time, and a repeated one is not added twice.

## 0.3.0

- Months: only months with transactions can be opened, plus the current one. Next month appears only if something is planned in it, and nothing later. Home looks back one year; Insights has older records.
- Home: another month now shows that month's transactions, and cards about today are hidden there.
- Dates: transactions can be dated up to one month ahead and ten years back. Trips, bills and saving plans can be up to a year ahead. Imported rows dated further ahead are reported instead of added.
- Fixed: the keyboard covered "Extra to keep back". Every form is now tested with the keyboard open.
- Closing a form with something typed in it asks first, and so does reversing a transaction.
- Warnings, which never block saving: cash or a wallet going below zero, and a date before the account's starting balance, which could count the money twice.
- Accounts, funds and events cannot share a name, and a refund cannot be dated before the purchase.
- An app left open overnight moves to the new month by itself, and search has a clear button.

## 0.2.1

- Fixed: Google Play Protect could block the download, because the app declared that it can read notifications. The download no longer has that access or the automatic capture setting that used it. Bank messages can still be pasted into the review inbox or shared to the app.

## 0.2.0

First version published for download.

- New: a six-month income and spending chart in Insights. Tap a month to see its exact figures.
- New: spending by category shows each category's share, and its bars are drawn to that share.
- Fixed: some records the app accepted could make its own backup impossible to restore (a mistyped year in an imported file, a rule learned from a very long title, or importing and undoing one file many times).
- Fixed: one bad date no longer makes a whole CSV file fail. Good rows are imported and bad ones are listed.
- Fixed: a negative amount now gets a clear explanation instead of a general error, and very long numbers are reported as too large. ".5" and "5." are accepted.
- Fixed: hidden amounts could still be read in the refund and repayment forms.
- Fixed: messages no longer wait behind an earlier one for up to ten seconds.
- Improved: overdrawn bank accounts and cards in credit can be added with a minus sign. Filters, rules and events say why a range is not valid. A future date is pointed out.
- Improved: a stronger balance header, aligned lists and figures, readable large text, a green selected tab, and no white flash when opening in dark mode.

## 0.1.1

- Security: a malicious app can no longer crash Hisaab Kitaab with a malformed launch intent.
- Security: blocked a task-hijack ("StrandHogg") phishing overlay on Android 8 and 9 by clearing the task affinity.
- Hardened backup restore: files with out-of-range dates, oversized text, bad currencies, or duplicate keys are now refused cleanly instead of reaching the database.

## 0.1.0

First working build: ledger, budgets, import, export, backup, app lock and notification capture.

- Fixed: system navigation buttons were nearly invisible when the app used the dark theme on a phone set to light.
- Fixed: widget layouts used a theme that needs Android 10.
