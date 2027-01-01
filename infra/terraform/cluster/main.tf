# WHAT RUNS IN THE CLUSTER BESIDES DISHDASH: secrets, DNS and monitoring. Apply after ../environment.
#   terraform init -backend-config=bucket=dishdash-terraform-<account> -backend-config=key=<environment>/cluster.tfstate
#   terraform apply -var environment=<environment>
terraform {
  required_version = ">= 1.15"
  required_providers {
    aws        = { source = "hashicorp/aws", version = "~> 6.75" }
    helm       = { source = "hashicorp/helm", version = "~> 3.3" }
    kubernetes = { source = "hashicorp/kubernetes", version = "~> 3.6" }
  }
  backend "s3" {
    region       = "ap-south-1"
    use_lockfile = true
    encrypt      = true
  }
}

variable "environment" { type = string }

variable "region" {
  type    = string
  default = "ap-south-1"
}

variable "zone" {
  description = "The Route 53 zone external-dns may write to, e.g. example.com"
  type        = string
}

provider "aws" {
  region = var.region
  default_tags { tags = { project = "dishdash", environment = var.environment } }
}

data "aws_eks_cluster" "this" { name = "dishdash-${var.environment}" }

locals {
  observability = "${path.module}/../../observability"
  login = {
    api_version = "client.authentication.k8s.io/v1"
    command     = "aws"
    args        = ["eks", "get-token", "--cluster-name", data.aws_eks_cluster.this.name, "--region", var.region]
  }
}

provider "kubernetes" {
  host                   = data.aws_eks_cluster.this.endpoint
  cluster_ca_certificate = base64decode(data.aws_eks_cluster.this.certificate_authority[0].data)
  exec {
    api_version = local.login.api_version
    command     = local.login.command
    args        = local.login.args
  }
}

provider "helm" {
  kubernetes = {
    host                   = data.aws_eks_cluster.this.endpoint
    cluster_ca_certificate = base64decode(data.aws_eks_cluster.this.certificate_authority[0].data)
    exec                   = local.login
  }
}

# ── things EKS Auto Mode leaves to us

resource "kubernetes_storage_class_v1" "disk" {
  metadata {
    name        = "disk"
    annotations = { "storageclass.kubernetes.io/is-default-class" = "true" }
  }
  storage_provisioner = "ebs.csi.eks.amazonaws.com"
  volume_binding_mode = "WaitForFirstConsumer"
  parameters          = { type = "gp3", encrypted = "true" }
}

# Without this, Auto Mode accepts NetworkPolicies but does not enforce them.
resource "kubernetes_config_map_v1" "network_policies" {
  metadata {
    name      = "amazon-vpc-cni"
    namespace = "kube-system"
  }
  data = { "enable-network-policy-controller" = "true" }
}

# ── AWS Secrets Manager -> Kubernetes Secrets

resource "helm_release" "external_secrets" {
  name             = "external-secrets"
  namespace        = "external-secrets"
  create_namespace = true
  repository       = "https://charts.external-secrets.io"
  chart            = "external-secrets"
  version          = "3.0.0"
  values           = [yamlencode({ serviceAccount = { name = "external-secrets" } })]
}

resource "helm_release" "secret_store" {
  name       = "secret-store"
  namespace  = "external-secrets"
  chart      = "${path.module}/store"
  values     = [yamlencode({ region = var.region })]
  depends_on = [helm_release.external_secrets]
}

# ── points the API's name at the load balancer

resource "helm_release" "external_dns" {
  name             = "external-dns"
  namespace        = "external-dns"
  create_namespace = true
  repository       = "https://kubernetes-sigs.github.io/external-dns"
  chart            = "external-dns"
  version          = "1.24.0"
  values = [yamlencode({
    provider       = { name = "aws" }
    env            = [{ name = "AWS_DEFAULT_REGION", value = var.region }]
    serviceAccount = { name = "external-dns" }
    sources        = ["ingress"]
    domainFilters  = [var.zone]
    policy         = "sync"
    txtOwnerId     = data.aws_eks_cluster.this.name
  })]
}
