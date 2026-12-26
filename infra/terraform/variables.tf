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
  description = "PostgreSQL administrator password; supply through a secret manager."
  type        = string
  sensitive   = true
}

variable "audit_bucket_name" {
  description = "Globally unique S3 bucket name for encrypted audit artifacts."
  type        = string
}

variable "trusted_role_arn" {
  description = "Deployment identity allowed to assume the application IAM role."
  type        = string
}
