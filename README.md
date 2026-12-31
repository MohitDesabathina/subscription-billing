# Cycle · Subscription Billing

Simulate a subscription through plan changes, usage charges and month-end close. Java calculates earned revenue from signed billing periods. A separate Python report checks the result using integer arithmetic.

[Implementation](src/main/java/billing/Billing.java) · [Tests](test_report.py) · [Architecture](ARCHITECTURE.md) · [Benchmark](BENCHMARK.md) · [CI runs](https://github.com/MohitDesabathina/subscription-billing/actions/workflows/ci.yml)

[Regression test](https://github.com/MohitDesabathina/subscription-billing/blob/8ff45246b1a4b8acaff844f81d951bd0c7cd5e53/test_report.py#L69) · Change an aging band in the input and check that the independent report detects the discrepancy.

> **Project history.** Published on GitHub in December 2026. The commit history includes reconstructed milestones. [Development notes](STATUS.md) explain the dates and the scope of the tests.

Synthetic data for a trusted local workstation. Keep the database and API private. No user authentication.

## Local workflow
Use Temurin 21.0.13.1+2 via JAVA_HOME or .runtime/jdk. On Windows run setup.bat, verify.bat fast, verify.bat full, then run.bat. Open the loopback port printed by Tomcat. Stop with Ctrl+C. The first setup fetches Maven 3.9.11 and locked dependencies from Maven Central. Supply offline to setup with the verified .runtime/m.zip and .runtime/repo caches. The Maven wrapper always works offline. For a failed checksum, preserve the suspect cache and build from a fresh copy.
On macOS use sh setup.sh, sh verify.sh fast, sh verify.sh full and sh run.sh. macOS not runtime-verified. Native platform coverage depends on the locked database binaries. Windows Lite is the target platform. Docker support is unverified.

The embedded server uses .runtime/data. Back up the directory after shutdown. Preserve the original if startup fails. Check for another instance and restore a known good copy separately. Never force a lock open. Test databases are separate. Reproduce Windows packaging with pwsh -NoProfile -File release.ps1 from a Git working tree with JAVA_HOME set, Git, Edge and PowerShell 7 available. The source archives omit runtime and private logs.

## Test account
The clock starts on January 1, 2024 UTC. A Starter month costs $31. Team costs $93. Each unit costs five cents, billed in arrears at the start of the next calendar month. Record usage, advance 10 days, switch to Team and simulate a failed payment. The retry schedule adds two days per attempt, writing off after the third failure. Pay during the retry window to stop retries. A downgrade produces a separate credit document. Credits reduce net billing and do not automatically settle invoices.

POST /api/command with X-Lab set to local, JSON content type and a body like {"id":"fe55b4fa-893f-489a-b6b3-0e43739d9683","action":"ADVANCE","value":5}. USAGE accepts 1–1,000,000 units, ADVANCE 1–366 days and CHANGE 0 for Starter or 1 for Team. POST /api/webhook with the same structure accepts PAID or FAILED and an invoice number. These are synthetic callbacks without external payment processing. Identical retries return applied false. Reject incompatible requests with 409 and invalid values with 400.

## Reporting
GET /api/state returns the full snapshot. Pipe its JSON into Python 3.14.11 with -IB report.py to produce CSV. BILLING_PYTHON points to this interpreter for probe.ps1. No Python packages are required. Only the reporting workflow uses Python. Each document earns its signed total over its own half-open service dates, rounded half away from zero. Immediate usage documents are fully earned at issue. This is a simplified accrual simulation. Bad debt does not change earned revenue. No tax or real accounting decisions.
For optional Docker PostgreSQL, set BILLING_PG_PASSWORD, use docker compose up -d, then set BILLING_PG_PORT to the published port from docker compose port postgres 5432. Untested image tag. Full verification uses embedded PostgreSQL.

## Plan change previews
Preview the plan change before confirming it. GET /api/preview?value=0 or 1 models the current day and unchanged usage. Submit expectedVersion to reject stale commands. The collection queue ages unpaid documents from issue and reports credits separately. CSV uses signed cents. Run python -IB test_report.py for independent reconciliation checks.
