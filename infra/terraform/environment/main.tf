# ONE ENVIRONMENT (staging or production): network, Kubernetes, database, cache, Kafka, files, secrets, address.
#   terraform init -backend-config=bucket=dishdash-terraform-<account> -backend-config=key=<environment>/environment.tfstate
#   terraform apply -var-file=<environment>.tfvars
terraform {
  required_version = ">= 1.15"
  required_providers {
    aws    = { source = "hashicorp/aws", version = "~> 6.75" }
    random = { source = "hashicorp/random", version = "~> 3.9" }
    tls    = { source = "hashicorp/tls", version = "~> 4.4" }
  }
  backend "s3" {
    region       = "ap-south-1"
    use_lockfile = true
    encrypt      = true
  }
}

provider "aws" {
  region = var.region
  default_tags { tags = { project = "dishdash", environment = var.environment } }
}

data "aws_caller_identity" "me" {}

locals {
  name       = "dishdash-${var.environment}"
  account    = data.aws_caller_identity.me.account_id
  production = var.environment == "production"
  databases  = ["identity", "restaurant", "orders", "payment", "payout", "delivery", "notification", "media", "audit"]
}
