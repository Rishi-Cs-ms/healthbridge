terraform {
  required_version = ">= 1.5.0"
  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "~> 5.0"
    }
    archive = {
      source  = "hashicorp/archive"
      version = "~> 2.7"
    }
  }
}

provider "aws" {
  region = var.aws_region
}

data "aws_availability_zones" "available" {
  state = "available"
}

data "aws_caller_identity" "current" {}

data "aws_partition" "current" {}

locals {
  name                = var.project_name
  azs                 = slice(data.aws_availability_zones.available.names, 0, 2)
  eks_cluster_name    = var.eks_cluster_name != "" ? var.eks_cluster_name : var.project_name
  ecr_repository_name = var.ecr_repository_name != "" ? var.ecr_repository_name : var.project_name
  audit_archiver_name = var.audit_archiver_function_name != "" ? var.audit_archiver_function_name : "${var.project_name}-audit-archiver"
  dlq_alerter_name    = var.dlq_alerter_function_name != "" ? var.dlq_alerter_function_name : "${var.project_name}-dlq-alerter"
}

# Isolated application network. Add reviewed routing/NAT separately if required.
resource "aws_vpc" "healthbridge" {
  cidr_block           = var.vpc_cidr
  enable_dns_hostnames = true
  enable_dns_support   = true

  tags = { Name = "${local.name}-vpc" }
}

resource "aws_subnet" "private" {
  count             = 2
  vpc_id            = aws_vpc.healthbridge.id
  cidr_block        = cidrsubnet(var.vpc_cidr, 8, count.index)
  availability_zone = local.azs[count.index]

  tags = {
    Name                                              = "${local.name}-private-${count.index + 1}"
    "kubernetes.io/cluster/${local.eks_cluster_name}" = "shared"
    "kubernetes.io/role/internal-elb"                 = "1"
  }
}

resource "aws_subnet" "public" {
  vpc_id                  = aws_vpc.healthbridge.id
  cidr_block              = cidrsubnet(var.vpc_cidr, 8, 2)
  availability_zone       = local.azs[0]
  map_public_ip_on_launch = true

  tags = {
    Name                                              = "${local.name}-public-1"
    "kubernetes.io/cluster/${local.eks_cluster_name}" = "shared"
    "kubernetes.io/role/elb"                          = "1"
  }
}

resource "aws_internet_gateway" "healthbridge" {
  vpc_id = aws_vpc.healthbridge.id
  tags   = { Name = "${local.name}-igw" }
}

resource "aws_route_table" "public" {
  vpc_id = aws_vpc.healthbridge.id
  tags   = { Name = "${local.name}-public" }
}

resource "aws_route" "public_internet" {
  route_table_id         = aws_route_table.public.id
  destination_cidr_block = "0.0.0.0/0"
  gateway_id             = aws_internet_gateway.healthbridge.id
}

resource "aws_route_table_association" "public" {
  subnet_id      = aws_subnet.public.id
  route_table_id = aws_route_table.public.id
}

resource "aws_eip" "nat" {
  domain     = "vpc"
  depends_on = [aws_internet_gateway.healthbridge]
  tags       = { Name = "${local.name}-nat" }
}

resource "aws_nat_gateway" "healthbridge" {
  allocation_id = aws_eip.nat.id
  subnet_id     = aws_subnet.public.id
  depends_on    = [aws_route.public_internet]
  tags          = { Name = "${local.name}-nat" }
}

resource "aws_route_table" "private" {
  vpc_id = aws_vpc.healthbridge.id
  route {
    cidr_block     = "0.0.0.0/0"
    nat_gateway_id = aws_nat_gateway.healthbridge.id
  }
  tags = { Name = "${local.name}-private" }
}

resource "aws_route_table_association" "private" {
  count          = length(aws_subnet.private)
  subnet_id      = aws_subnet.private[count.index].id
  route_table_id = aws_route_table.private.id
}

# Restrict service ports to this VPC; apply tighter workload security groups in deployment.
resource "aws_security_group" "data_services" {
  name        = "${local.name}-data-services"
  description = "Private Kafka and PostgreSQL access from the HealthBridge VPC"
  vpc_id      = aws_vpc.healthbridge.id

  ingress {
    description = "Kafka client access from VPC"
    from_port   = 9092
    to_port     = 9098
    protocol    = "tcp"
    cidr_blocks = [var.vpc_cidr]
  }

  ingress {
    description = "PostgreSQL access from VPC"
    from_port   = 5432
    to_port     = 5432
    protocol    = "tcp"
    cidr_blocks = [var.vpc_cidr]
  }

  egress {
    from_port   = 0
    to_port     = 0
    protocol    = "-1"
    cidr_blocks = ["0.0.0.0/0"]
  }

  tags = { Name = "${local.name}-data-services" }
}

resource "aws_security_group" "eks_control_plane" {
  name        = "${local.name}-eks-control-plane"
  description = "EKS control-plane network access"
  vpc_id      = aws_vpc.healthbridge.id

  egress {
    from_port   = 0
    to_port     = 0
    protocol    = "-1"
    cidr_blocks = ["0.0.0.0/0"]
  }

  tags = { Name = "${local.name}-eks-control-plane" }
}

# Encryption key shared by the managed data resources.
resource "aws_kms_key" "healthbridge" {
  description             = "HealthBridge data encryption key"
  enable_key_rotation     = true
  deletion_window_in_days = 30

  tags = { Name = "${local.name}-data-key" }
}

resource "aws_kms_alias" "healthbridge" {
  name          = "alias/${local.name}-data"
  target_key_id = aws_kms_key.healthbridge.key_id
}

# Credentials are supplied by the deployer/secret manager and never committed.
resource "aws_db_subnet_group" "healthbridge" {
  name       = "${local.name}-db"
  subnet_ids = aws_subnet.private[*].id
  tags       = { Name = "${local.name}-db" }
}

resource "aws_db_instance" "healthbridge" {
  identifier              = "${local.name}-postgres"
  engine                  = "postgres"
  engine_version          = "16"
  instance_class          = "db.t4g.micro"
  allocated_storage       = 20
  storage_encrypted       = true
  kms_key_id              = aws_kms_key.healthbridge.arn
  db_name                 = var.db_name
  username                = var.db_username
  password                = var.db_password
  db_subnet_group_name    = aws_db_subnet_group.healthbridge.name
  vpc_security_group_ids  = [aws_security_group.data_services.id]
  publicly_accessible     = false
  multi_az                = false
  backup_retention_period = 7
  skip_final_snapshot     = true
}

# Minimal two-broker MSK skeleton; size and availability are deployment decisions.
resource "aws_msk_cluster" "healthbridge" {
  cluster_name           = "${local.name}-kafka"
  kafka_version          = "3.8.x"
  number_of_broker_nodes = 2

  broker_node_group_info {
    instance_type   = "kafka.t3.small"
    client_subnets  = aws_subnet.private[*].id
    security_groups = [aws_security_group.data_services.id]
    storage_info {
      ebs_storage_info {
        volume_size = 20
      }
    }
  }

  encryption_info {
    encryption_at_rest_kms_key_arn = aws_kms_key.healthbridge.arn
    encryption_in_transit {
      client_broker = "TLS"
      in_cluster    = true
    }
  }

  client_authentication {
    unauthenticated = false
    sasl {
      iam = true
    }
  }
}

resource "aws_s3_bucket" "audit" {
  bucket = var.audit_bucket_name
  tags   = { Name = "${local.name}-audit" }
}

resource "aws_s3_bucket_versioning" "audit" {
  bucket = aws_s3_bucket.audit.id
  versioning_configuration {
    status = "Enabled"
  }
}

resource "aws_s3_bucket_server_side_encryption_configuration" "audit" {
  bucket = aws_s3_bucket.audit.id
  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm     = "aws:kms"
      kms_master_key_id = aws_kms_key.healthbridge.arn
    }
    bucket_key_enabled = true
  }
}

resource "aws_s3_bucket_public_access_block" "audit" {
  bucket                  = aws_s3_bucket.audit.id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

# Application role is assumable by the deployer and the HealthBridge pod identity.
resource "aws_iam_role" "application" {
  name = "${local.name}-application"
  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Effect    = "Allow"
        Action    = "sts:AssumeRole"
        Principal = { AWS = var.trusted_role_arn }
      },
      {
        Effect    = "Allow"
        Action    = ["sts:AssumeRole", "sts:TagSession"]
        Principal = { Service = "pods.eks.amazonaws.com" }
      }
    ]
  })
}

# Placeholder permissions scoped to this cluster, audit bucket, and KMS key.
resource "aws_iam_role_policy" "application" {
  name = "${local.name}-application-access"
  role = aws_iam_role.application.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Effect = "Allow"
        Action = [
          "kafka:DescribeCluster",
          "kafka:DescribeClusterV2",
          "kafka-cluster:Connect",
          "kafka-cluster:DescribeCluster",
          "kafka-cluster:WriteDataIdempotently",
        ]
        Resource = [aws_msk_cluster.healthbridge.arn]
      },
      {
        Effect = "Allow"
        Action = [
          "kafka-cluster:DescribeTopic",
          "kafka-cluster:ReadData",
          "kafka-cluster:WriteData",
          "kafka-cluster:CreateTopic",
        ]
        Resource = [
          for topic in ["hl7.raw.v2", "hl7.normalized.fhir", "hl7.dlq.v2"] :
          "arn:${data.aws_partition.current.partition}:kafka:${var.aws_region}:${data.aws_caller_identity.current.account_id}:topic/${aws_msk_cluster.healthbridge.cluster_name}/*/${topic}"
        ]
      },
      {
        Effect   = "Allow"
        Action   = ["kafka-cluster:DescribeGroup", "kafka-cluster:AlterGroup"]
        Resource = ["arn:${data.aws_partition.current.partition}:kafka:${var.aws_region}:${data.aws_caller_identity.current.account_id}:group/${aws_msk_cluster.healthbridge.cluster_name}/*/healthbridge-processing"]
      },
      {
        Effect   = "Allow"
        Action   = ["s3:ListBucket"]
        Resource = [aws_s3_bucket.audit.arn]
      },
      {
        Effect   = "Allow"
        Action   = ["s3:GetObject", "s3:PutObject"]
        Resource = ["${aws_s3_bucket.audit.arn}/*"]
      },
      {
        Effect   = "Allow"
        Action   = ["kms:Decrypt", "kms:Encrypt", "kms:GenerateDataKey"]
        Resource = [aws_kms_key.healthbridge.arn]
      }
    ]
  })
}

# Immutable, scanned application image repository.
resource "aws_ecr_repository" "application" {
  name                 = local.ecr_repository_name
  image_tag_mutability = "IMMUTABLE"
  force_delete         = false

  image_scanning_configuration {
    scan_on_push = true
  }

  encryption_configuration {
    encryption_type = "KMS"
    kms_key         = aws_kms_key.healthbridge.arn
  }

  tags = { Name = "${local.name}-ecr" }
}

resource "aws_ecr_lifecycle_policy" "application" {
  repository = aws_ecr_repository.application.name
  policy = jsonencode({
    rules = [{
      rulePriority = 1
      description  = "Retain recent tagged deployment images"
      selection = {
        tagStatus   = "any"
        countType   = "imageCountMoreThan"
        countNumber = 30
      }
      action = { type = "expire" }
    }]
  })
}

# EKS control-plane stub. Worker capacity and add-ons are deployment choices.
resource "aws_iam_role" "eks_cluster" {
  name = "${local.name}-eks-cluster"
  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Action    = "sts:AssumeRole"
      Principal = { Service = "eks.amazonaws.com" }
    }]
  })
}

resource "aws_iam_role_policy_attachment" "eks_cluster" {
  role       = aws_iam_role.eks_cluster.name
  policy_arn = "arn:${data.aws_partition.current.partition}:iam::aws:policy/AmazonEKSClusterPolicy"
}

resource "aws_eks_cluster" "healthbridge" {
  name     = local.eks_cluster_name
  role_arn = aws_iam_role.eks_cluster.arn
  version  = var.eks_kubernetes_version

  vpc_config {
    subnet_ids              = aws_subnet.private[*].id
    security_group_ids      = [aws_security_group.eks_control_plane.id]
    endpoint_private_access = true
    endpoint_public_access  = true
    public_access_cidrs     = var.eks_public_access_cidrs
  }

  encryption_config {
    provider {
      key_arn = aws_kms_key.healthbridge.arn
    }
    resources = ["secrets"]
  }

  depends_on = [aws_iam_role_policy_attachment.eks_cluster]
  tags       = { Name = "${local.name}-eks" }
}

resource "aws_iam_role" "eks_node_group" {
  name = "${local.name}-eks-node-group"
  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Action    = "sts:AssumeRole"
      Principal = { Service = "ec2.amazonaws.com" }
    }]
  })
}

resource "aws_iam_role_policy_attachment" "eks_node_worker" {
  role       = aws_iam_role.eks_node_group.name
  policy_arn = "arn:${data.aws_partition.current.partition}:iam::aws:policy/AmazonEKSWorkerNodePolicy"
}

resource "aws_iam_role_policy_attachment" "eks_node_cni" {
  role       = aws_iam_role.eks_node_group.name
  policy_arn = "arn:${data.aws_partition.current.partition}:iam::aws:policy/AmazonEKS_CNI_Policy"
}

resource "aws_iam_role_policy_attachment" "eks_node_ecr" {
  role       = aws_iam_role.eks_node_group.name
  policy_arn = "arn:${data.aws_partition.current.partition}:iam::aws:policy/AmazonEC2ContainerRegistryPullOnly"
}

resource "aws_eks_node_group" "healthbridge" {
  cluster_name    = aws_eks_cluster.healthbridge.name
  node_group_name = "${local.name}-workers"
  node_role_arn   = aws_iam_role.eks_node_group.arn
  subnet_ids      = aws_subnet.private[*].id
  version         = var.eks_kubernetes_version
  instance_types  = ["t3.small"]
  capacity_type   = "ON_DEMAND"
  disk_size       = 20

  scaling_config {
    min_size     = 1
    desired_size = 2
    max_size     = 2
  }

  update_config {
    max_unavailable = 1
  }

  depends_on = [
    aws_iam_role_policy_attachment.eks_node_worker,
    aws_iam_role_policy_attachment.eks_node_cni,
    aws_iam_role_policy_attachment.eks_node_ecr,
    aws_route_table_association.private,
  ]

  tags = { Name = "${local.name}-workers" }
}

resource "aws_eks_addon" "pod_identity_agent" {
  cluster_name = aws_eks_cluster.healthbridge.name
  addon_name   = "eks-pod-identity-agent"

  depends_on = [aws_eks_node_group.healthbridge]
}

resource "aws_eks_pod_identity_association" "application" {
  cluster_name    = aws_eks_cluster.healthbridge.name
  namespace       = "default"
  service_account = "healthbridge"
  role_arn        = aws_iam_role.application.arn

  depends_on = [
    aws_eks_addon.pod_identity_agent,
    aws_iam_role_policy.application,
  ]
}

# Lambda deployment packages contain only the PHI-aware handler source.
data "archive_file" "audit_archiver" {
  type        = "zip"
  source_file = "${path.module}/../../lambdas/audit-archiver/handler.py"
  output_path = "${path.module}/.terraform/audit-archiver.zip"
}

data "archive_file" "dlq_alerter" {
  type        = "zip"
  source_file = "${path.module}/../../lambdas/dlq-alerter/handler.py"
  output_path = "${path.module}/.terraform/dlq-alerter.zip"
}

resource "aws_sns_topic" "dlq_alerts" {
  name = "${local.name}-dlq-alerts"
  tags = { Name = "${local.name}-dlq-alerts" }
}

resource "aws_iam_role" "audit_archiver" {
  name = local.audit_archiver_name
  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Action    = "sts:AssumeRole"
      Principal = { Service = "lambda.amazonaws.com" }
    }]
  })
}

resource "aws_cloudwatch_log_group" "audit_archiver" {
  name              = "/aws/lambda/${local.audit_archiver_name}"
  retention_in_days = 30
}

resource "aws_iam_role_policy" "audit_archiver" {
  name = "${local.audit_archiver_name}-s3-write"
  role = aws_iam_role.audit_archiver.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Effect   = "Allow"
        Action   = ["s3:PutObject"]
        Resource = ["${aws_s3_bucket.audit.arn}/*"]
      },
      {
        Effect   = "Allow"
        Action   = ["kms:Encrypt", "kms:GenerateDataKey"]
        Resource = [aws_kms_key.healthbridge.arn]
      },
      {
        Effect   = "Allow"
        Action   = ["logs:CreateLogStream", "logs:PutLogEvents"]
        Resource = ["${aws_cloudwatch_log_group.audit_archiver.arn}:*"]
      }
    ]
  })
}

resource "aws_lambda_function" "audit_archiver" {
  function_name    = local.audit_archiver_name
  role             = aws_iam_role.audit_archiver.arn
  runtime          = "python3.12"
  handler          = "handler.handler"
  filename         = data.archive_file.audit_archiver.output_path
  source_code_hash = data.archive_file.audit_archiver.output_base64sha256
  timeout          = 30
  memory_size      = 256

  environment {
    variables = { AUDIT_BUCKET = aws_s3_bucket.audit.bucket }
  }

  depends_on = [aws_iam_role_policy.audit_archiver]
  tags       = { Name = local.audit_archiver_name }
}

resource "aws_iam_role" "dlq_alerter" {
  name = local.dlq_alerter_name
  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Action    = "sts:AssumeRole"
      Principal = { Service = "lambda.amazonaws.com" }
    }]
  })
}

resource "aws_cloudwatch_log_group" "dlq_alerter" {
  name              = "/aws/lambda/${local.dlq_alerter_name}"
  retention_in_days = 30
}

resource "aws_iam_role_policy" "dlq_alerter" {
  name = "${local.dlq_alerter_name}-sns-publish"
  role = aws_iam_role.dlq_alerter.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Effect   = "Allow"
        Action   = ["sns:Publish"]
        Resource = [aws_sns_topic.dlq_alerts.arn]
      },
      {
        Effect   = "Allow"
        Action   = ["logs:CreateLogStream", "logs:PutLogEvents"]
        Resource = ["${aws_cloudwatch_log_group.dlq_alerter.arn}:*"]
      }
    ]
  })
}

resource "aws_lambda_function" "dlq_alerter" {
  function_name    = local.dlq_alerter_name
  role             = aws_iam_role.dlq_alerter.arn
  runtime          = "python3.12"
  handler          = "handler.handler"
  filename         = data.archive_file.dlq_alerter.output_path
  source_code_hash = data.archive_file.dlq_alerter.output_base64sha256
  timeout          = 30
  memory_size      = 256

  environment {
    variables = { DLQ_ALERT_TOPIC_ARN = aws_sns_topic.dlq_alerts.arn }
  }

  depends_on = [aws_iam_role_policy.dlq_alerter]
  tags       = { Name = local.dlq_alerter_name }
}
