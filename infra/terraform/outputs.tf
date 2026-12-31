output "ecr_repository_url" {
  description = "Repository URL for HealthBridge application images."
  value       = aws_ecr_repository.application.repository_url
}

output "eks_cluster_name" {
  description = "EKS control-plane cluster name."
  value       = aws_eks_cluster.healthbridge.name
}

output "eks_cluster_endpoint" {
  description = "EKS Kubernetes API endpoint."
  value       = aws_eks_cluster.healthbridge.endpoint
}

output "eks_node_group_name" {
  description = "Managed EC2 node group providing private worker capacity."
  value       = aws_eks_node_group.healthbridge.node_group_name
}

output "postgres_address" {
  description = "Private PostgreSQL endpoint."
  value       = aws_db_instance.healthbridge.address
}

output "msk_bootstrap_brokers_iam" {
  description = "Private IAM-authenticated Kafka bootstrap brokers."
  value       = aws_msk_cluster.healthbridge.bootstrap_brokers_sasl_iam
}

output "audit_bucket_name" {
  description = "Encrypted S3 audit bucket."
  value       = aws_s3_bucket.audit.bucket
}

output "dlq_alert_topic_arn" {
  description = "SNS topic used by the DLQ alerter Lambda."
  value       = aws_sns_topic.dlq_alerts.arn
}

output "audit_archiver_function_name" {
  description = "Audit archiver Lambda name."
  value       = aws_lambda_function.audit_archiver.function_name
}

output "dlq_alerter_function_name" {
  description = "DLQ alerter Lambda name."
  value       = aws_lambda_function.dlq_alerter.function_name
}
