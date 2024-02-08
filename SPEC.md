# Subscription Billing
1. Simulate synthetic monthly subscriptions, plan changes, prorated credits and charges, usage and invoices. Use UTC calendar days and integer minor units.
2. Support a forward-only clock, credit notes, invoice retry and write-off, and idempotent gateway notifications. Keep all posting effects atomic.
3. Calculate recognized and deferred revenue per invoice line. Independently reconcile through Python.
4. Test concurrency, retries, locked database, malformed input, persistence, UI and populated billing performance. Package hashes and release evidence.
