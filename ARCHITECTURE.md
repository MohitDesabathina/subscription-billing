# Subscription Billing
Serialize this single-customer simulator using a PostgreSQL row lock. Record every accepted command under its UUID within the same transaction. Advance the simulated clock directly to the requested date, processing each intervening UTC month boundary. Close a calendar month before opening the next one. Group prepaid plan fees and adjustments separately from metered usage. Recompute earned amounts from immutable signed line periods instead of posting rounded daily amounts. Python reads a JSON snapshot and checks the Java result with integer arithmetic.

## Payment retries and the CSV check

A failed payment on January 1 schedules a retry for January 3. Advancing the clock to January 3 moves the next retry to January 5. The third failure writes off the invoice. A payment before that write-off clears the retry date. The simulator keeps recognizing revenue over the service period in either case.

The Python verifier checks the earliest possible date of each attempt. The first failure can happen after the invoice opens, so a fixed offset from the opening date would reject valid late payments. Matching the summary alone would allow a forged detail and a forged summary to agree.

## Reproduce the handoff

From the repository root with JDK 21, Maven and Python 3.10 or later, run the following as a non-root user on Linux. The test starts an isolated PostgreSQL instance. The Python tests import the report module directly. The standalone reporting CLI has its own pinned interpreter.

```sh
mvn -B -ntp -Dtest=CollectionTest test
python3 -m unittest -v test_report check_snapshots
```

[CollectionTest](src/test/java/billing/CollectionTest.java) writes three snapshots to `target/retry-snapshots.json`. [The Python check](check_snapshots.py) verifies the CSV totals, then moves the first retry to January 2 in both the invoice and the summary. The verifier must reject the change before writing any CSV bytes.
