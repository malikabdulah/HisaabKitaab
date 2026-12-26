# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Users
Students and young adults in Pakistan, living on an allowance or a first salary. They pay with cash, bank accounts, JazzCash or Easypaisa and sometimes a card, split bills with friends, and lend and borrow small sums. They open the app on a phone, one-handed, for a short time.

## Product Purpose
A personal money record that stays on the phone. Two things must be quickest to reach on opening: anything new waiting to be reviewed, and the monthly review. Success is a record the user trusts because they confirmed every entry themselves.

## Positioning
Nothing found in a bank message enters the record until the user approves it, and nothing leaves the phone: the app has no internet permission, account, ads or analytics.

## Operating Context
- New items reach the review inbox by pasting or sharing a bank message. Builds made from source can also read chosen notifications and bank SMS.
- A month can start on day 1 to 28. At its end a monthly review checks balances, bills and unreviewed items.
- Money is recorded across cash, bank, wallet and credit card accounts, with people, funds, events, budgets, regular bills and rules.

## Capabilities and Constraints
- Kotlin, Jetpack Compose and Material 3; Android 8.0 and later; amounts in Pakistani rupees; English text.
- Redesigns may change look and layout. Every feature stays, and how money is recorded and calculated is not touched.
- Months open only when they hold records, plus the current one. Home looks back one year at most.
- Balances come from recorded entries, not from a bank, and the app says so.
- Amounts can be hidden; hidden amounts must also be absent for screen readers.
- Undecided: the application ID is still the placeholder `com.example.hisaabkitaab`.

## Brand Commitments
Name: Hisaab Kitaab. No tagline or other brand commitment is confirmed.

## Evidence on Hand
Fictional sample records in `app/src/androidTest/kotlin/com/example/hisaabkitaab/DemoData.kt`. There are no testimonials, user numbers or verified bank formats, and none may be claimed.

## Product Principles
1. Show what needs the user's attention first, and say plainly when nothing does.
2. The user confirms; the app never guesses silently.
3. Warn about unlikely entries, never refuse them.
4. Private by default: offline, encrypted, with amounts that can be hidden.

## Accessibility & Inclusion
Works with large text, light and dark themes and screen readers. Colour is never the only signal.
