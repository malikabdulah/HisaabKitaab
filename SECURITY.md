# Security

- SQLCipher database; random 256-bit key wrapped by a non-exportable Android Keystore key.
- Backups: AES-256-GCM, PBKDF2-HMAC-SHA256 with 600,000 iterations, authenticated header. Restore validates everything before replacing data in one transaction.
- App lock uses the device's biometrics or screen lock and hides the app from screenshots. It protects the screen, not the key.
- Exported components: the main activity (launcher, plain-text share) and, in debug builds only, the notification listener, which only the system can bind.
- Capture prompts never contain amounts, merchants or accounts.

Limits: no protection on a rooted or compromised device; no independent security review has been done; reference
hashes are unkeyed and rely on the database encryption.

## Attack testing (emulator, Android 8.0 and 16)

Checked with a hostile companion app and fault injection; findings fixed and covered by `AttackTest`:
- A malicious app cannot read the database, key, or preferences, bind the notification listener, query providers, or reach non-exported components.
- Malformed launch intents (unknown Parcelable/Serializable extras, oversized text) no longer crash the app.
- Task-affinity hijack (StrandHogg-style phishing) is blocked.
- Corrupting the database header, pages, or WAL does not delete records or crash; the app reports it cannot open and keeps the file.
- Tampered backups (impossible dates, megabyte text, bad currency, duplicate keys/positions) are refused.
- 3,600 random UI events (monkey) and field fuzzing produced no crashes.

Limits unchanged: no protection on a rooted or compromised device; no independent professional audit.
