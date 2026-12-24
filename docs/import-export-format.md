# File formats

**CSV import.** First row is the header. Amount and date columns are required. Common names are detected and any column can be chosen by hand. One file is all expenses or all income. Dates that can be read two ways need a choice. Limits: 20 million characters, 100,000 rows, 200 columns. Re-importing the same rows adds nothing; identical rows within a file stay separate.

**CSV export.** One row per effective transaction; reversed ones are omitted. `amount` is always positive. `income`, `personal_spending` and `liquid_change` are signed and can be summed. Text starting with `=`, `+`, `-` or `@` gets a leading apostrophe. `people` lists anyone the transaction involves; `fund` and `event` name its fund and event.

**Backup (`.hkbk`).** `HKBK`, version (1), iterations (4, big-endian), salt (16), nonce (12), then AES-GCM ciphertext and tag. The plaintext is JSON, schema 8 (schemas 2 to 7 can still be restored). Unreviewed capture drafts are not included.
