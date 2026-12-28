import unittest
from handler import archive_envelope


class FakeS3:
    def __init__(self):
        self.calls = []

    def put_object(self, **kwargs):
        self.calls.append(kwargs)


class AuditArchiverTest(unittest.TestCase):
    def test_archives_partitioned_phi_limited_summary(self):
        s3 = FakeS3()
        envelope = {
            "messageControlId": "MSG000001",
            "sendingFacility": "TEST",
            "eventType": "ADT^A01",
            "correlationId": "corr-1",
            "processedAt": "2026-12-27T12:00:00Z",
            "summary": {
                "patient": {"identifier": "MRN000001"},
                "encounter": {"classCode": "I"},
            },
        }

        key = archive_envelope(envelope, s3, "healthbridge-audit")

        self.assertEqual("2026/12/27/MSG000001.json", key)
        self.assertEqual("healthbridge-audit", s3.calls[0]["Bucket"])
        body = s3.calls[0]["Body"].decode("utf-8")
        self.assertIn('"messageControlId":"MSG000001"', body)
        self.assertIn('"correlationId":"corr-1"', body)
        self.assertNotIn("rawHl7", body)
        self.assertNotIn("MSH|", body)


if __name__ == "__main__":
    unittest.main()
