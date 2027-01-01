# Three secrets per environment. The chart gives each service only the values it is listed for (values.yaml).

locals {
  secrets = {
    database = merge(
      { admin_username = aws_db_instance.postgres.username, admin_password = random_password.database["admin"].result },
      { for d in local.databases : d => random_password.database[d].result },
    )
    app = {
      REDIS_URL = format("rediss://:%s@%s:6379",
      random_password.redis.result, aws_elasticache_replication_group.redis.primary_endpoint_address)
      CONFIG_SERVER_PASSWORD = random_password.app["CONFIG_SERVER_PASSWORD"].result
      INTERNAL_AUTH_SECRET   = random_password.app["INTERNAL_AUTH_SECRET"].result
      JWT_ACCESS_SECRET      = random_password.app["JWT_ACCESS_SECRET"].result
      JWT_PRIVATE_KEY        = tls_private_key.jwt.private_key_pem_pkcs8
      DATA_ENCRYPTION_KEY    = random_bytes.data_encryption_key.base64
    }
  }
}

resource "random_password" "app" {
  for_each = toset(["CONFIG_SERVER_PASSWORD", "INTERNAL_AUTH_SECRET", "JWT_ACCESS_SECRET"])
  length   = 64
  special  = false
}

resource "tls_private_key" "jwt" {
  algorithm = "RSA"
  rsa_bits  = 2048
}

# Losing this key loses the bank account numbers encrypted with it, so Terraform refuses to destroy it.
resource "random_bytes" "data_encryption_key" {
  length = 32
  lifecycle { prevent_destroy = true }
}

resource "aws_secretsmanager_secret" "generated" {
  for_each                = toset(["database", "app"])
  name                    = "dishdash/${var.environment}/${each.key}"
  recovery_window_in_days = local.production ? 30 : 0
}

resource "aws_secretsmanager_secret_version" "generated" {
  for_each      = aws_secretsmanager_secret.generated
  secret_id     = each.value.id
  secret_string = jsonencode(local.secrets[each.key])
}

# Accounts with other companies: Terraform only makes the empty form. The owner fills it in, in the AWS console, and
# Terraform neither sees nor overwrites what was typed.
resource "aws_secretsmanager_secret" "providers" {
  name                    = "dishdash/${var.environment}/providers"
  recovery_window_in_days = local.production ? 30 : 0
}

resource "aws_secretsmanager_secret_version" "providers" {
  secret_id = aws_secretsmanager_secret.providers.id
  secret_string = jsonencode({ for k in [
    "SEED_ADMIN_EMAIL", "SEED_ADMIN_PASSWORD", "PAYU_MERCHANT_KEY", "PAYU_MERCHANT_SALT", "PAYU_PAYOUT_CLIENT_ID",
    "PAYU_PAYOUT_CLIENT_SECRET", "PAYU_PAYOUT_MERCHANT_ID", "MSG91_AUTH_KEY", "MSG91_OTP_TEMPLATE_ID",
    "EXPO_ACCESS_TOKEN", "SMTP_USERNAME", "SMTP_PASSWORD",
  ] : k => "" })
  lifecycle { ignore_changes = [secret_string] }
}
