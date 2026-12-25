# Alert support

| Source | Status |
|---|---|
| Any bank or wallet, including Meezan, JazzCash and Easypaisa | **Unverified.** A generic parser may recognise alerts; every result needs review. |
| Pasted or shared text | Generic parser, always reviewed. |
| SMS inbox | Not supported. No SMS permission. |
| SMS notifications | Builds made from source only. Reads messages from senders the user adds; the default SMS app cannot be selected as a whole. Generic parser, always reviewed. On Android 15 and later, the system hides a whole conversation from the app while its notification contains a one-time code, so alerts after a code can be missed until it is cleared. |

Tests use fictional messages only. A format becomes "verified" after testing redacted, consented samples on a real device.
