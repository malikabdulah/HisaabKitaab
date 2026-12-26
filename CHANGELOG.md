# Changelog

## Unreleased

- Home: a shop scale weighs this month's income against your spending. It moves when you add, change or reverse something, and a sentence under the balance says how far ahead or overspent you are. Hidden amounts leave it level and empty.
- Each pan holds one weight per category, account or shop, whichever you choose, with the heaviest at the bottom. A new entry lands on top, then joins its group.
- Tap Income or Personal spending, or a pan, to see what is on it, heaviest first, with each group's share. A shared bill counts only your share. Tap an entry to change its amount, reverse it or see its details.
- Both sides show the difference from the month before, and recent activity is grouped by day.
- The + in the navigation bar opens into a menu. Expense and Income turn it into a number pad, and the scale shows the result while you type. Nothing is recorded until you tap Add, and Undo takes it back. "More details" opens the full form.
- New rose colours in the whole app, with one colour for income and one for spending, and the Anek Latin typeface, which is bundled so the app still needs no internet.
- Alerts: a payment is no longer missed because the message ends with "never share your OTP" or "your complaint will be reviewed". Real codes, payment requests, failed and unfinished payments are still thrown away.
- Alerts now also give the fee, the date and time, what kind of payment it was and the balance your bank reported. Bank emails can be shared to the app; they are read on the phone and not kept.
- The review inbox offers likely matches: the same payment from another channel, something you already typed in, the other half of a transfer between your own accounts, cash from an ATM, or the purchase a refund belongs to. Nothing is joined or recorded until you say so, and links can be undone.
- Balances: start an account from a balance your bank reported, or compare one with your records at that moment. A difference shows what could explain it before offering an adjustment, which never counts as income or spending.
- Bank statements saved as CSV can be imported whole, money in and money out together. The app finds the table, checks that every balance follows from the one before, skips what you already have, and can make the closing balance match without touching income or spending. Importing the same file twice adds nothing, and an import can be undone. PDF statements are not supported.
- Number pad: see what an amount does to your budget and daily figure before you record it. There is a calculator, a quick date, clear, add another, and favourites (hold a category).
- Buttons and keys answer with a light touch, if touch vibration is on in your phone's settings.
- Brokers: send money, confirm that it arrived, record dividends, charges and dated values, and set a monthly target. Money there is kept out of what you can spend. "Free to invest" shows how it is worked out.
- Loans: each one shows what is left, with a due date or installments, and can be repaid, written off or reminded about by itself. A person's whole statement can be shared.
- Insights: savings rate, an estimate for the month, unusual amounts, the yearly cost of regular bills with price changes, and the month played back on the scale.
- Receipt photos on transactions. Backups are checked after saving, and the app reminds you when one is due.
- Recent transactions say "Today" and "Yesterday".
- New, in builds made from source only: notification capture can read bank SMS from senders you add. Other messages are ignored.
- SMS apps that list several unread messages together are read one message at a time, and a message shown again is not added twice.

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
