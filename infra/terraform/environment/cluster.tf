module "vpc" {
  source  = "terraform-aws-modules/vpc/aws"
  version = "~> 6.9"

  name             = local.name
  cidr             = "10.20.0.0/16"
  azs              = [for z in ["a", "b"] : "${var.region}${z}"]
  public_subnets   = ["10.20.0.0/22", "10.20.4.0/22"]
  private_subnets  = ["10.20.32.0/19", "10.20.64.0/19"]
  database_subnets = ["10.20.8.0/24", "10.20.9.0/24"]

  enable_nat_gateway = true
  single_nat_gateway = !local.production # in production a zone may fail without cutting the other off

  public_subnet_tags  = { "kubernetes.io/role/elb" = 1 }
  private_subnet_tags = { "kubernetes.io/role/internal-elb" = 1 }
}

# S3 traffic does not need to go through (and be billed by) the NAT gateway.
resource "aws_vpc_endpoint" "s3" {
  vpc_id          = module.vpc.vpc_id
  service_name    = "com.amazonaws.${var.region}.s3"
  route_table_ids = module.vpc.private_route_table_ids
}

# Auto Mode: AWS runs the nodes, their scaling, the load balancer controller, disks and pod identity.
module "eks" {
  source  = "terraform-aws-modules/eks/aws"
  version = "~> 21.31"

  name               = local.name
  kubernetes_version = var.kubernetes_version
  compute_config     = { enabled = true, node_pools = ["general-purpose", "system"] }

  vpc_id     = module.vpc.vpc_id
  subnet_ids = module.vpc.private_subnets

  endpoint_public_access       = true
  endpoint_public_access_cidrs = var.admin_cidrs
  enabled_log_types            = ["audit", "authenticator"]

  enable_cluster_creator_admin_permissions = true
  # Cluster-wide, because the chart also installs an ingress class. Production deploys wait for a person's approval at GitHub.
  access_entries = {
    github = {
      principal_arn = "arn:aws:iam::${local.account}:role/dishdash-github-deploy-${var.environment}"
      policy_associations = {
        admin = {
          policy_arn   = "arn:aws:eks::aws:cluster-access-policy/AmazonEKSClusterAdminPolicy"
          access_scope = { type = "cluster" }
        }
      }
    }
  }
}

# ── what some pods may do in AWS, each as its own role

module "media_identity" {
  source  = "terraform-aws-modules/eks-pod-identity/aws"
  version = "~> 2.12"

  name                 = "${local.name}-media"
  attach_custom_policy = true
  policy_statements = [
    { sid = "Files", actions = ["s3:GetObject", "s3:PutObject", "s3:DeleteObject"], resources = ["${aws_s3_bucket.files.arn}/*"] },
    # Without this, asking about a missing file answers "forbidden" instead of "not found".
    { sid = "List", actions = ["s3:ListBucket"], resources = [aws_s3_bucket.files.arn] },
  ]
  associations = {
    this = { cluster_name = module.eks.cluster_name, namespace = "dishdash", service_account = "media-service" }
  }
}

module "secrets_identity" {
  source  = "terraform-aws-modules/eks-pod-identity/aws"
  version = "~> 2.12"

  name                 = "${local.name}-external-secrets"
  attach_custom_policy = true
  policy_statements = [{
    sid       = "ReadOurs"
    actions   = ["secretsmanager:GetSecretValue", "secretsmanager:DescribeSecret"]
    resources = ["arn:aws:secretsmanager:${var.region}:${local.account}:secret:dishdash/${var.environment}/*"]
  }]
  associations = {
    this = { cluster_name = module.eks.cluster_name, namespace = "external-secrets", service_account = "external-secrets" }
  }
}

module "dns_identity" {
  source  = "terraform-aws-modules/eks-pod-identity/aws"
  version = "~> 2.12"

  name                          = "${local.name}-external-dns"
  attach_external_dns_policy    = true
  external_dns_hosted_zone_arns = [data.aws_route53_zone.this.arn]
  associations = {
    this = { cluster_name = module.eks.cluster_name, namespace = "external-dns", service_account = "external-dns" }
  }
}
