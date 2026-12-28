import unittest
from handler import phi_free_summary, publish_envelope


class FakeSNS:
    def __init__(self):
        self.calls = []

    def publish(self, **kwargs):
        self.calls.append(kwargs)
        return {"MessageId": "sns-message-1"}


class DlqAlerterTest(unittest.TestCase):
    def test_publishes_only_phi_free_summary(self):
        sns = FakeSNS()
        envelope = {
            "messageControlId": "BAD-MSG-1",
            "errorCode": "HL7_UNMAPPABLE",
            "reason": "HL7 message could not be parsed or mapped",
            "correlationId": "corr-malformed",
            "failedAt": "2026-12-27T12:00:00Z",
            "rawPayload": "MSH|...|PATIENT-NAME",
        }

        message_id = publish_envelope(
            envelope,
            sns,
            "arn:aws:sns:us-east-1:123456789012:healthbridge-dlq",
        )

        self.assertEqual("sns-message-1", message_id)
        sent = sns.calls[0]["Message"]
        self.assertIn('"errorCode":"HL7_UNMAPPABLE"', sent)
        self.assertIn('"correlationId":"corr-malformed"', sent)
        self.assertNotIn("rawPayload", sent)
        self.assertNotIn("PATIENT-NAME", sent)
        self.assertEqual({
            "errorCode": "HL7_UNMAPPABLE",
            "correlationId": "corr-malformed",
            "messageControlId": "BAD-MSG-1",
            "failedAt": "2026-12-27T12:00:00Z",
        }, phi_free_summary(envelope))


if __name__ == "__main__":
    unittest.main()
