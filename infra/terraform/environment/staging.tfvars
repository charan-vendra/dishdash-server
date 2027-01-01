# The smallest that works. Simulated SMS and payments; see infra/helm/dishdash/values-staging.yaml.
environment = "staging"
zone        = "example.com"             # <- yours
host        = "api-staging.example.com" # <- yours
database    = { instance_class = "db.t4g.small", multi_az = false, backup_days = 1 }
redis       = { node_type = "cache.t4g.micro", nodes = 1 }
kafka       = { instance_type = "kafka.t3.small", disk_gb = 10 }
