# Changelog

## 0.1.1 (unreleased)

- Security: a malicious app can no longer crash Hisaab Kitaab with a malformed launch intent.
- Security: blocked a task-hijack ("StrandHogg") phishing overlay on Android 8 and 9 by clearing the task affinity.
- Hardened backup restore: files with out-of-range dates, oversized text, bad currencies, or duplicate keys are now refused cleanly instead of reaching the database.

## 0.1.0 (unreleased)

First working build: ledger, budgets, import, export, backup, app lock and notification capture.

- Fixed: system navigation buttons were nearly invisible when the app used the dark theme on a phone set to light.
- Fixed: widget layouts used a theme that needs Android 10.
