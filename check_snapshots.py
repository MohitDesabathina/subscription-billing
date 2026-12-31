"""Reconcile snapshots produced by CollectionTest against the independent CSV writer."""
import io
import json
import unittest
from pathlib import Path

from report import reconcile, unique_fields


class RetrySnapshots(unittest.TestCase):
    def test_java_retry_lifecycle(self):
        path = Path("target/retry-snapshots.json")
        snapshots = json.loads(path.read_text(encoding="utf-8"), object_pairs_hook=unique_fields)
        self.assertEqual(len(snapshots), 3)
        for snapshot, earned in zip(snapshots, (0, 200, 400), strict=True):
            with self.subTest(day=snapshot["customer"]["today"]):
                output = io.StringIO()
                reconcile(snapshot, output)
                self.assertEqual(output.getvalue().splitlines()[-1],
                                 f",TOTAL,3100,{earned},{3100 - earned}")

        # Keep both fields consistent to isolate the invoice timing rule.
        first = snapshots[0]
        first["documents"][0]["retry"] = "2024-01-02"
        first["collections"]["nextRetry"] = "2024-01-02"
        output = io.StringIO()
        with self.assertRaisesRegex(ValueError, "First failure predates invoice"):
            reconcile(first, output)
        self.assertEqual(output.getvalue(), "")
