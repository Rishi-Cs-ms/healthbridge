import json
import os
from datetime import datetime, timezone


def _bucket():
    return os.environ.get("AUDIT_BUCKET")


def _normalized_records(event):
    records = event.get("Records", [event])
    for record in records:
        body = record.get("body", record.get("value", record))
        if isinstance(body, str):
            try:
                body = json.loads(body)
            except json.JSONDecodeError:
                continue
        if isinstance(body, dict):
            yield body


def handler(event, context):
    bucket = _bucket()
    if not bucket:
        raise RuntimeError("AUDIT_BUCKET is required")

    import boto3

    s3 = boto3.client("s3")
    keys = []
    for envelope in _normalized_records(event):
        message_control_id = envelope.get("messageControlId")
        if not message_control_id:
            continue

        processed_at = envelope.get("processedAt")
        try:
            date = datetime.fromisoformat(processed_at.replace("Z", "+00:00")).astimezone(timezone.utc)
        except (AttributeError, TypeError, ValueError):
            date = datetime.now(timezone.utc)

        archive = {
            "messageControlId": message_control_id,
            "sendingFacility": envelope.get("sendingFacility"),
            "eventType": envelope.get("eventType"),
            "correlationId": envelope.get("correlationId"),
            "processedAt": processed_at,
            "summary": envelope.get("summary",
                                    {
                                        "patient": envelope.get("patient"),
                                        "encounter": envelope.get("encounter"),
                                        "observations": envelope.get("observations"),
                                    }),
        }
        key = f"{date:%Y/%m/%d}/{message_control_id}.json"
        s3.put_object(
            Bucket=bucket,
            Key=key,
            Body=json.dumps(archive, separators=(",", ":")).encode("utf-8"),
            ContentType="application/json",
        )
        keys.append(key)
    return {"archived": keys}


def archive_envelope(envelope, s3_client, bucket):
    message_control_id = envelope.get("messageControlId")
    if not message_control_id:
        raise ValueError("messageControlId is required")
    processed_at = envelope.get("processedAt")
    try:
        date = datetime.fromisoformat(processed_at.replace("Z", "+00:00")).astimezone(timezone.utc)
    except (AttributeError, TypeError, ValueError):
        date = datetime.now(timezone.utc)
    archive = {
        "messageControlId": message_control_id,
        "sendingFacility": envelope.get("sendingFacility"),
        "eventType": envelope.get("eventType"),
        "correlationId": envelope.get("correlationId"),
        "processedAt": processed_at,
        "summary": envelope.get("summary",
                                {
                                    "patient": envelope.get("patient"),
                                    "encounter": envelope.get("encounter"),
                                    "observations": envelope.get("observations"),
                                }),
    }
    key = f"{date:%Y/%m/%d}/{message_control_id}.json"
    s3_client.put_object(
        Bucket=bucket,
        Key=key,
        Body=json.dumps(archive, separators=(",", ":")).encode("utf-8"),
        ContentType="application/json",
    )
    return key
