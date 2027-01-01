data "aws_route53_zone" "this" { name = var.zone }

resource "aws_acm_certificate" "api" {
  domain_name       = var.host
  validation_method = "DNS"
  lifecycle { create_before_destroy = true }
}

resource "aws_route53_record" "proof" {
  for_each = {
    for o in aws_acm_certificate.api.domain_validation_options : o.domain_name => o
  }
  zone_id = data.aws_route53_zone.this.zone_id
  name    = each.value.resource_record_name
  type    = each.value.resource_record_type
  records = [each.value.resource_record_value]
  ttl     = 300
}

resource "aws_acm_certificate_validation" "api" {
  certificate_arn         = aws_acm_certificate.api.arn
  validation_record_fqdns = [for r in aws_route53_record.proof : r.fqdn]
}

# What the deploy workflow must know about this environment. No secrets.
resource "aws_ssm_parameter" "helm_values" {
  name = "/dishdash/${var.environment}/helm-values"
  type = "String"
  value = yamlencode({
    host           = var.host
    certificateArn = aws_acm_certificate_validation.api.certificate_arn
    image          = { registry = "${local.account}.dkr.ecr.${var.region}.amazonaws.com/dishdash" }
    aws = {
      secretsPrefix  = "dishdash/${var.environment}"
      databaseHost   = aws_db_instance.postgres.address
      kafkaBrokers   = aws_msk_cluster.kafka.bootstrap_brokers_tls
      filesBucket    = aws_s3_bucket.files.id
      filesPublicUrl = "https://${aws_cloudfront_distribution.files.domain_name}"
    }
  })
}

output "cluster_name" { value = module.eks.cluster_name }
output "api" { value = "https://${var.host}" }
output "files" { value = aws_cloudfront_distribution.files.domain_name }
