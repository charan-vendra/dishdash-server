environment = "production"
zone        = "example.com"     # <- yours
host        = "api.example.com" # <- yours
web_origins = []                # <- https://admin.example.com
database    = { instance_class = "db.t4g.medium", multi_az = true, backup_days = 14 }
redis       = { node_type = "cache.t4g.small", nodes = 2 }
kafka       = { instance_type = "kafka.t3.small", disk_gb = 50 }
