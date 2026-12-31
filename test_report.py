import io
import json
import unittest
import sys
from pathlib import Path

if __name__ == "__main__":
    sys.path.insert(0, str(Path(__file__).resolve().parent))
from report import date, reconcile, prorate, unique_fields, validate_line


def sample():
    def line(i, kind, cents, start, end, status, attempts=0, retry=None):
        return dict(id=i, kind=kind, cents=cents, starts=start, ends=end, status=status,
                    attempts=attempts, retry=retry, earned=0 if i == 5 else cents)

    documents = [
        line(5,"PLAN",3100,"2024-02-01","2024-03-01","OPEN"),
        line(4,"USAGE",65,"2024-02-01","2024-02-01","PAST_DUE",1,"2024-02-03"),
        line(3,"CREDIT",-3200,"2024-01-16","2024-02-01","CREDIT"),
        line(2,"UPGRADE",4200,"2024-01-11","2024-02-01","WRITTEN_OFF",3),
        line(1,"PLAN",3100,"2024-01-01","2024-02-01","PAID"),
    ]
    aging = [dict(label=k, count=0, cents=0) for k in ("0-29","30-59","60-89","90+")]
    aging[0].update(count=2,cents=3165)
    return dict(customer={"today":"2024-02-01","plan":"STARTER","meter":3}, documents=documents,
                billed=7265, earned=4165, deferred=3100, version=10,
                collections=dict(paid=3100,open=3100,pastDue=65,writtenOff=4200,credits=3200,exposure=3165,
                                 unbilledUsage=15,retryCount=1,nextRetry="2024-02-03",aging=aging,reconciled=True))


class Reconciliation(unittest.TestCase):
    def reject(self, data):
        output = io.StringIO()
        with self.assertRaises(ValueError):
            reconcile(data, output)
        self.assertEqual(output.getvalue(), "")

    def test_csv(self):
        data = sample()
        current = io.StringIO()
        reconcile(data, current)
        self.assertEqual(current.getvalue().splitlines()[0],"invoice,kind,amount_cents,earned_cents,deferred_cents")
        self.assertEqual(current.getvalue().splitlines()[-1],",TOTAL,7265,4165,3100")
        del data["version"], data["collections"]
        legacy = io.StringIO()
        reconcile(data, legacy)
        self.assertEqual(legacy.getvalue(), current.getvalue())

    def test_bad_last_row(self):
        for field, value in [("id",5),("id",True),("id","=1"),("kind","bogus"),("status","CREDIT"),
                             ("cents",3100.0),("retry","2024-02-01"),("earned",3000),("attempts",3),
                             ("ends","2024-01-31"),("starts","2024-02-02")]:
            with self.subTest(field=field,value=value):
                data = sample()
                data["documents"][-1][field] = value
                self.reject(data)

    def test_bad_aggregate(self):
        data = sample()
        data["deferred"] = 3099
        self.reject(data)
        for field in sample()["collections"]:
            with self.subTest(field=field):
                data = sample()
                data["collections"][field] = None
                self.reject(data)

    def test_aging_band_tamper(self):
        data = sample()
        data["collections"]["aging"][0]["count"] = 3
        self.reject(data)

    def test_half_away_and_leap(self):
        self.assertEqual(prorate(-1,1,2),-1)
        self.assertEqual(prorate(1,1,2),1)
        self.assertEqual(prorate(6200,1,29),214)

    def test_json_duplicate(self):
        with self.assertRaises(ValueError):
            json.loads('{"id":1,"id":2}',object_pairs_hook=unique_fields)

    def test_customer_plan(self):
        data = sample()
        data["customer"]["plan"] = "UNKNOWN"
        self.reject(data)
        del data["customer"]["plan"]
        self.reject(data)

    def test_retry_cannot_imply_failure_before_issue(self):
        for attempts, retry in [(1, "2024-02-02"), (2, "2024-02-03")]:
            with self.subTest(attempts=attempts, retry=retry):
                data = sample()
                data["documents"][1].update(attempts=attempts, retry=retry)
                data["collections"]["nextRetry"] = retry
                self.reject(data)

    def test_attempts_require_elapsed_retry_intervals(self):
        line = sample()["documents"][1]
        for status, attempts, retry, earliest in [
            ("PAST_DUE", 2, "2024-02-05", 3),
            ("PAID", 2, None, 3),
            ("WRITTEN_OFF", 3, None, 5),
        ]:
            with self.subTest(status=status):
                line.update(status=status, attempts=attempts, retry=retry)
                with self.assertRaises(ValueError):
                    validate_line(line, date(f"2024-02-{earliest - 1:02d}"))
                self.assertEqual(validate_line(line, date(f"2024-02-{earliest:02d}")), (65, 65, earliest - 1))


if __name__ == "__main__":
    unittest.main()

