# DLQ alerter Lambda

Python 3.12 side-job for DLQ event envelopes. It publishes only the PHI-free fields `errorCode`, `correlationId`, `messageControlId`, and `failedAt` to SNS.

Set `DLQ_ALERT_TOPIC_ARN` to the destination SNS topic ARN. Grant `sns:Publish` only for that topic. Raw DLQ payloads and reason text are not included in alerts.

Run the unit test:

```sh
cd lambdas/dlq-alerter
python3 -m unittest test_handler.py
```
