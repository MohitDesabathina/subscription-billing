# Development notes

GitHub records December 30, 2026 (UTC) as the creation date of this repository. Earlier commit dates include reconstructed milestones and cannot establish the original development timeline.

Earlier work logs refer to “Agent 2.” The [documentation change](https://github.com/MohitDesabathina/subscription-billing/commit/00795323772cc9d2d1b3366f063740dcfdea47bc) preserves the original wording in its diff. That label does not identify the author of individual code changes.

OpenAI Codex assisted with documentation, CI configuration, report validation and regression tests. See the [workflow](.github/workflows/ci.yml) for the checks it runs and [GitHub Actions](https://github.com/MohitDesabathina/subscription-billing/actions/workflows/ci.yml) for results by commit. The [benchmark notes](BENCHMARK.md) describe the available measurements.

## Historical log

The entries below retain the original build notes. Pending tasks, local paths and packaging results reflect those runs. Some referenced files are outside this repository. Follow the [README](README.md) for current instructions.

# IMPLEMENTING | New app. Approval row inspected. Next verify core workflow.
Bootstrap package -DskipTests passed 4.884s evidence/bootstrap.log. Implemented subscription clock, metering, adjustments, dunning and recognition. Next run PostgreSQL tests.
Maven -B -ntp -Dfull=true verify exit 0 33.212s 6/6 evidence/full.log. OSV 159 JARs 3 cache flags. Next run Python reconciliation across launcher restarts.
probe.ps1 failed exit 1 first run after 30.140s. Python date.fromisoformat received timestamp 2024-02-01T07:00:00.000Z. Correction 1 serialize SQL calendar dates to explicit LocalDate ISO strings at API boundary. Next repackage and rerun probe.
setup.bat isolated online .runtime/online-ff51a/online.log exit 0 49.061s 496 checksums before date fix. Corrected probe.ps1 -Capture target exit 0 22.593 and 12.250s. Python reconciled billed 7265 earned 4165 deferred 3100 on both launches. Normalized Windows CSV line endings. cache-test.ps1 rejected missing and modified artifacts. setup.bat offline exit 0. Both themes visually inspected. node ../../.tools-reverse/keyboard27.cjs exit 0 evidence/key.log. Next clean release.
 
## VERIFYING | independent audit pending
Fast 5 passed in 59.403s including database initialization. Full 6 passed. Both native launches reconciled 5 documents using Python 3.14.11. Compared ZIP contents with source manifest.
Windows Lite via pwsh -NoProfile -File release.ps1 in .release/8abf2f5/Test é. Live STATUS updated after packaging. See FAANG-REVIEW-DRAFT.md for limitations.
setup .\setup.bat offline exit=0 seconds=26.784875
fast .\verify.bat fast exit=0 seconds=59.4028212
full .\verify.bat full exit=0 seconds=38.1222603
launcher powershell -NoProfile -ExecutionPolicy Bypass -File probe.ps1 -Capture target exit=0 seconds=53.7177156
Both ZIPs SHA-256 21C937230393B2F11D3EEED2C60AC2BA3671A1A8F971C9AD34F304FE25152BD1
Unchanged source manifest SHA-256 86578503DB429C4AC85C08809532B1B98C5B8DE78169686A954CFCDBDDA8E96F
The original ZIPs and TRANSFER.sha256 predate these changes.
