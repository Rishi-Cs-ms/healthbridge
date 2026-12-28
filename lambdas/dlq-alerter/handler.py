import json
import os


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
    topic_arn = os.environ.get("DLQ_ALERT_TOPIC_ARN")
    if not topic_arn:
        raise RuntimeError("DLQ_ALERT_TOPIC_ARN is required")

    import boto3

    sns = boto3.client("sns")
    published = []
    for envelope in _normalized_records(event):
        summary = phi_free_summary(envelope)
        response = sns.publish(
            TopicArn=topic_arn,
            Subject="HealthBridge DLQ alert",
            Message=json.dumps(summary, separators=(",", ":")),
        )
        published.append(response.get("MessageId"))
    return {"published": published}


def publish_envelope(envelope, sns_client, topic_arn):
    response = sns_client.publish(
        TopicArn=topic_arn,
        Subject="HealthBridge DLQ alert",
        Message=json.dumps(phi_free_summary(envelope), separators=(",", ":")),
    )
    return response.get("MessageId")


def phi_free_summary(envelope):
    return {
        "errorCode": envelope.get("errorCode"),
        "correlationId": envelope.get("correlationId"),
        "messageControlId": envelope.get("messageControlId"),
        "failedAt": envelope.get("failedAt"),
    }
