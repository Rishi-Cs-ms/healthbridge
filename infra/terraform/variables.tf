variable "aws_region" {
  description = "AWS region for the HealthBridge infrastructure."
  type        = string
  default     = "us-east-1"
}

variable "project_name" {
  description = "Short lowercase prefix used for resource names."
  type        = string
  default     = "healthbridge"
}

variable "vpc_cidr" {
  description = "Private address range for the isolated application VPC."
  type        = string
  default     = "10.40.0.0/16"
}

variable "db_name" {
  description = "Initial PostgreSQL database name."
  type        = string
  default     = "healthbridge"
}

variable "db_username" {
  description = "PostgreSQL administrator username; supply through a secret manager."
  type        = string
  sensitive   = true
}

variable "db_password" {
  description = "PostgreSQL administrator password; printable ASCII only, excluding space, /, @, and double quote."
  type        = string
  sensitive   = true

  validation {
    condition     = can(regex("^[!-~]+$", var.db_password)) && !can(regex("[/@\"]", var.db_password))
    error_message = "db_password must use printable ASCII characters only and must not contain spaces, '/', '@', or double quotes."
  }
}

variable "audit_bucket_name" {
  description = "Globally unique S3 bucket name for encrypted audit artifacts."
  type        = string
}

variable "trusted_role_arn" {
  description = "Deployment identity allowed to assume the application IAM role."
  type        = string
}

variable "eks_cluster_name" {
  description = "EKS control-plane name; empty uses project_name."
  type        = string
  default     = ""
}

variable "eks_kubernetes_version" {
  description = "Kubernetes version for the EKS control plane."
  type        = string
  default     = "1.34"
}

variable "eks_public_access_cidrs" {
  description = "Required CIDR allowlist for the EKS public API endpoint. Use trusted deployment networks only."
  type        = list(string)
}

variable "ecr_repository_name" {
  description = "ECR repository name; empty uses project_name."
  type        = string
  default     = ""
}

variable "audit_archiver_function_name" {
  description = "Audit archiver Lambda function name; empty uses the project-prefixed default."
  type        = string
  default     = ""
}

variable "dlq_alerter_function_name" {
  description = "DLQ alerter Lambda function name; empty uses the project-prefixed default."
  type        = string
  default     = ""
}
