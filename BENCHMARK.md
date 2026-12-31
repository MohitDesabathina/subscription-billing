# Meter posting

The [CI workflow](.github/workflows/ci.yml) measures the following operation on a shared GitHub runner.

**Commit a usage command for one customer** · 500 samples from `target/hot.csv`.

Open a successful [workflow run](https://github.com/MohitDesabathina/subscription-billing/actions/workflows/ci.yml) to see p50, p95 and p99 in milliseconds. The summary sorts nanoseconds and takes one-based rank `ceil(n × p / 100)`. The measurement step also prints the numeric samples in its log. Timing varies with runner load. The check validates the sample count and format, without a latency threshold.

## Historical workstation results

The original raw files are unavailable in this checkout. The figures below describe a separate run and cannot be verified from the new CI timings.

Windows x64, Core i5-12500T, Temurin 21.0.13.1+2. BillingTest.load preloads 2,000 usage commands then commits 500 single-unit usage commands sequentially to the same customer in embedded PostgreSQL 14.25. Times include UUID creation, deduplication, lock acquisition and commit. Excludes HTTP and report generation. Final meter must equal 2,500.

New runs write samples to `target/hot.csv` (elapsed nanoseconds). Sorted nearest ranks for 500 samples give p50 2.4897 ms, p95 3.2222 ms and p99 4.2284 ms. Single shared workstation run, local services only.

The preload runs in one transaction. No observations are discarded from the 500 individual posts.

## Reproduce locally

After setup, run `verify.bat full` in the project root on Windows. The CSV is generated locally. The original run’s `evidence/hot.csv` is absent from this checkout, so the reported figures are historical and cannot be recomputed from the repository alone. To check a new run, sort the nanoseconds, select one-based ranks `ceil(n × p / 100)` for p = 50, 95 and 99, and divide by 1,000,000 for milliseconds.
