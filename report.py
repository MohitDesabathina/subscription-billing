"""Verify a complete local billing snapshot before writing a single CSV byte."""
import calendar
import csv
import datetime as dt
import io
import json
import sys
from typing import Any, TextIO


def require(valid: bool, message: str) -> None:
    if not valid:
        raise ValueError(message)


def integer(value: Any) -> int:
    require(type(value) is int and -(2**63) <= value < 2**63, "Expected signed 64-bit integer")
    return value


def date(value: Any) -> dt.date:
    require(isinstance(value, str), "Expected date")
    day = dt.date.fromisoformat(value)
    require(day.isoformat() == value, "Expected YYYY-MM-DD")
    return day


def prorate(amount: int, elapsed: int, duration: int) -> int:
    """Round ties away from zero with integer arithmetic."""
    require(0 <= elapsed <= duration and duration > 0, "Invalid recognition period")
    value = (2 * abs(amount) * elapsed + duration) // (2 * duration)
    return -value if amount < 0 else value


def validate_line(line: dict, day: dt.date) -> tuple[int, int, int]:
    start, end = date(line["starts"]), date(line["ends"])
    amount = integer(line["cents"])
    kind = line["kind"]
    require(start <= day and start <= end, "Invalid service dates")
    if kind == "USAGE":
        require(start == end and start.day == 1 and amount > 0 and amount % 5 == 0,
                "Invalid usage")
        earned = amount
    else:
        month_days = calendar.monthrange(start.year, start.month)[1]
        duration = (end - start).days
        require(duration == month_days - start.day + 1, "Expected end of service month")
        if kind == "PLAN":
            require(start.day == 1 and amount in (3100, 9300), "Invalid subscription")
        else:
            require(kind in ("UPGRADE", "CREDIT"), "Unknown document")
            delta = 6200 if kind == "UPGRADE" else -6200
            require(amount == prorate(delta, duration, month_days), "Invalid adjustment")
        earned = prorate(amount, min((day - start).days, duration), duration)
    require(integer(line["earned"]) == earned, "Recognition mismatch")
    status = line["status"]
    attempts = integer(line["attempts"])
    age = (day - start).days
    require(status in ("PAID", "OPEN", "PAST_DUE", "WRITTEN_OFF", "CREDIT"), "Unknown status")
    require((status == "CREDIT") == (kind == "CREDIT"), "Credit status mismatch")
    if status == "PAST_DUE":
        retry = date(line["retry"])
        remaining = (retry - day).days
        require(attempts in (1, 2) and 1 <= remaining <= 2, "Invalid pending retry")
        # Billing.apply schedules each retry two days after the preceding failure.
        require((retry - start).days >= 2 * attempts, "First failure predates invoice")
    else:
        require(line["retry"] is None, "Unexpected retry")
        valid = {"CREDIT": (0,), "PAID": (0, 1, 2), "OPEN": (0,), "WRITTEN_OFF": (3,)}
        require(attempts in valid[status], "Invalid attempt count")
        if attempts > 1:
            require(age >= 2 * (attempts - 1), "Too many attempts for invoice age")
    return amount, earned, age


def reconcile(data: dict, output: TextIO) -> None:
    try:
        report = build(data)
    except (KeyError, TypeError, OverflowError) as error:
        raise ValueError("Missing or invalid snapshot field") from error
    output.write(report)


def build(data: dict) -> str:
    day = date(data["customer"]["today"])
    require(data["customer"]["plan"] in ("STARTER", "TEAM"), "Unknown customer plan")
    meter = integer(data["customer"]["meter"])
    require(meter >= 0, "Invalid meter")
    lines = data["documents"]
    require(isinstance(lines, list) and len(lines) > 0, "Missing documents")
    buffer = io.StringIO()
    writer = csv.writer(buffer, lineterminator="\n")
    writer.writerow(["invoice", "kind", "amount_cents", "earned_cents", "deferred_cents"])
    billed = earned = 0
    ids = set()
    retries = []
    aging = [[0, 0] for _ in range(4)]
    totals = dict.fromkeys(("PAID", "OPEN", "PAST_DUE", "WRITTEN_OFF", "CREDIT"), 0)
    for line in lines:
        key = integer(line["id"])
        require(0 < key <= 2**31 - 1 and key not in ids, "Invalid or duplicate invoice ID")
        ids.add(key)
        amount, value, age = validate_line(line, day)
        status = line["status"]
        billed += amount
        earned += value
        totals[status] += amount
        if status == "PAST_DUE":
            retries.append(line["retry"])
        if status in ("OPEN", "PAST_DUE"):
            bucket = aging[min(age // 30, 3)]
            bucket[0] += 1
            bucket[1] += amount
        writer.writerow([key, line["kind"], amount, value, amount - value])
    for field, expected in (("billed", billed), ("earned", earned), ("deferred", billed - earned)):
        require(integer(data[field]) == expected, "Summary mismatch")

    # Legacy exports predate the revision and collections fields.
    if "version" in data or "collections" in data:
        require(integer(data["version"]) >= 0, "Invalid revision")
        payments = data["collections"]
        expected = dict(paid=totals["PAID"], open=totals["OPEN"], pastDue=totals["PAST_DUE"],
                        writtenOff=totals["WRITTEN_OFF"], credits=-totals["CREDIT"],
                        exposure=totals["OPEN"] + totals["PAST_DUE"],
                        unbilledUsage=meter * 5, retryCount=len(retries))
        for key, value in expected.items():
            require(integer(payments[key]) == value, "Collections mismatch")
        require(payments["reconciled"] is True and payments["nextRetry"] == min(retries, default=None),
                "Retry or reconciliation mismatch")
        require(isinstance(payments["aging"], list) and len(payments["aging"]) == 4, "Missing aging bands")
        labels = ["0-29", "30-59", "60-89", "90+"]
        for label, bucket, (count, amount) in zip(labels, payments["aging"], aging, strict=True):
            require(bucket["label"] == label, "Aging band mismatch")
            require(integer(bucket["count"]) == count and integer(bucket["cents"]) == amount, "Aging mismatch")
    writer.writerow(["", "TOTAL", billed, earned, billed-earned])
    return buffer.getvalue()


def unique_fields(pairs: list[tuple[str, Any]]) -> dict:
    data = {}
    for key, value in pairs:
        require(key not in data, "Duplicate JSON field")
        data[key] = value
    return data


if __name__ == "__main__":
    if sys.version_info[:3] != (3, 14, 11):
        raise SystemExit("Use Python 3.14.11")
    try:
        reconcile(json.load(sys.stdin, object_pairs_hook=unique_fields), sys.stdout)
    except (ValueError, RecursionError):
        raise SystemExit("Invalid snapshot. No report generated.") from None

