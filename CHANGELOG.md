# Changelog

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
