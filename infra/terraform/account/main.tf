# ONCE PER AWS ACCOUNT: where Terraform keeps its state, where images live, and what GitHub Actions may do.
# The state of this folder starts on your machine (the bucket does not exist yet); docs/DEPLOY_AWS.md says how to move it.
terraform {
  required_version = ">= 1.15"
  required_providers {
    aws = { source = "hashicorp/aws", version = "~> 6.75" }
  }
}

provider "aws" {
  region = var.region
  default_tags { tags = { project = "dishdash", terraform = "account" } }
}

variable "region" {
  type    = string
  default = "ap-south-1"
}

variable "github_repository" {
  description = "owner/name of the server's repository: only its workflows may use the roles below"
  type        = string
}

data "aws_caller_identity" "me" {}

locals {
  account = data.aws_caller_identity.me.account_id
  services = toset([
    "config-server", "gateway-server", "identity-service", "restaurant-service", "order-service", "payment-service",
    "payout-service", "delivery-service", "notification-service", "media-service", "audit-service", "realtime-service",
  ])
}

# ── Terraform state (it contains generated passwords, so: private, encrypted, versioned)

resource "aws_s3_bucket" "state" {
  bucket = "dishdash-terraform-${local.account}"
  lifecycle { prevent_destroy = true }
}

resource "aws_s3_bucket_versioning" "state" {
  bucket = aws_s3_bucket.state.id
  versioning_configuration { status = "Enabled" }
}

resource "aws_s3_bucket_public_access_block" "state" {
  bucket                  = aws_s3_bucket.state.id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

# ── Images

resource "aws_ecr_repository" "service" {
  for_each             = local.services
  name                 = "dishdash/${each.key}"
  image_tag_mutability = "IMMUTABLE" # a tag is a commit; it never changes meaning
  image_scanning_configuration { scan_on_push = true }
}

resource "aws_ecr_lifecycle_policy" "service" {
  for_each   = local.services
  repository = aws_ecr_repository.service[each.key].name
  policy = jsonencode({
    rules = [{
      rulePriority = 1
      description  = "keep the last 50"
      selection    = { tagStatus = "any", countType = "imageCountMoreThan", countNumber = 50 }
      action       = { type = "expire" }
    }]
  })
}

# ── GitHub Actions signs in with a short-lived token of its own; no AWS keys are stored at GitHub

resource "aws_iam_openid_connect_provider" "github" {
  url            = "https://token.actions.githubusercontent.com"
  client_id_list = ["sts.amazonaws.com"]
}

data "aws_iam_policy_document" "github" {
  for_each = {
    images     = "repo:${var.github_repository}:ref:refs/heads/main"
    staging    = "repo:${var.github_repository}:environment:staging"
    production = "repo:${var.github_repository}:environment:production"
  }
  statement {
    actions = ["sts:AssumeRoleWithWebIdentity"]
    principals {
      type        = "Federated"
      identifiers = [aws_iam_openid_connect_provider.github.arn]
    }
    condition {
      test     = "StringEquals"
      variable = "token.actions.githubusercontent.com:aud"
      values   = ["sts.amazonaws.com"]
    }
    condition {
      test     = "StringEquals"
      variable = "token.actions.githubusercontent.com:sub"
      values   = [each.value]
    }
  }
}

resource "aws_iam_role" "images" {
  name               = "dishdash-github-images"
  assume_role_policy = data.aws_iam_policy_document.github["images"].json
}

resource "aws_iam_role_policy" "images" {
  role = aws_iam_role.images.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = "ecr:GetAuthorizationToken", Resource = "*" },
      {
        Effect = "Allow"
        Action = [
          "ecr:BatchCheckLayerAvailability", "ecr:BatchGetImage", "ecr:GetDownloadUrlForLayer", "ecr:DescribeImages",
          "ecr:InitiateLayerUpload", "ecr:UploadLayerPart", "ecr:CompleteLayerUpload", "ecr:PutImage",
          "ecr:DescribeImageScanFindings",
        ]
        Resource = [for r in aws_ecr_repository.service : r.arn]
      },
    ]
  })
}

# What these may do inside a cluster is decided by that cluster (environment/cluster.tf).
resource "aws_iam_role" "deploy" {
  for_each           = toset(["staging", "production"])
  name               = "dishdash-github-deploy-${each.key}"
  assume_role_policy = data.aws_iam_policy_document.github[each.key].json
}

resource "aws_iam_role_policy" "deploy" {
  for_each = aws_iam_role.deploy
  role     = each.value.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Effect   = "Allow"
        Action   = "eks:DescribeCluster"
        Resource = "arn:aws:eks:${var.region}:${local.account}:cluster/dishdash-${each.key}"
      },
      {
        Effect   = "Allow"
        Action   = "ssm:GetParameter"
        Resource = "arn:aws:ssm:${var.region}:${local.account}:parameter/dishdash/${each.key}/helm-values"
      },
    ]
  })
}

output "state_bucket" { value = aws_s3_bucket.state.id }
output "account_id" { value = local.account }
