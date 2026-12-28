# Audit archiver Lambda

Python 3.12 side-job for normalized HealthBridge event envelopes. It reads normalized events from the Lambda event payload or `Records[].body`, and writes the allowed summary fields to:

```text
s3://<AUDIT_BUCKET>/YYYY/MM/DD/{messageControlId}.json
```

Set `AUDIT_BUCKET` to the audit bucket name. Grant `s3:PutObject` only on `arn:aws:s3:::<AUDIT_BUCKET>/*`. The object contains no raw HL7 payload.

Run the unit test:

```sh
cd lambdas/audit-archiver
python3 -m unittest test_handler.py
```
