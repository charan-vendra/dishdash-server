# Metrics (Prometheus), logs (Loki), traces (Tempo), one Grafana. The same dashboard, alerts and data sources as on a
# developer's machine (infra/observability). Nothing here is on the internet:
#   kubectl -n monitoring port-forward svc/monitoring-grafana 3001:80

resource "helm_release" "monitoring" {
  name             = "monitoring"
  namespace        = "monitoring"
  create_namespace = true
  repository       = "https://prometheus-community.github.io/helm-charts"
  chart            = "kube-prometheus-stack"
  version          = "97.3.1"
  timeout          = 900
  values = [yamlencode({
    # AWS runs these and does not let anyone measure them.
    kubeControllerManager = { enabled = false }
    kubeScheduler         = { enabled = false }
    kubeEtcd              = { enabled = false }
    kubeProxy             = { enabled = false }
    prometheus = {
      prometheusSpec = {
        podMonitorSelectorNilUsesHelmValues = false # also those of the dishdash chart
        ruleSelectorNilUsesHelmValues       = false
        retention                           = "15d"
        retentionSize                       = "18GB"
        resources                           = { requests = { cpu = "200m", memory = "1Gi" }, limits = { memory = "2Gi" } }
        storageSpec = {
          volumeClaimTemplate = { spec = { storageClassName = "disk", resources = { requests = { storage = "20Gi" } } } }
        }
      }
    }
    grafana = {
      additionalDataSources = [
        for d in yamldecode(file("${local.observability}/datasources.yml")).datasources : d if d.name != "Prometheus"
      ]
    }
  })]
  depends_on = [kubernetes_storage_class_v1.disk]
}

resource "kubernetes_config_map_v1" "dashboard" {
  metadata {
    name      = "dishdash-dashboard"
    namespace = helm_release.monitoring.namespace
    labels    = { grafana_dashboard = "1" }
  }
  data = { "dishdash.json" = file("${local.observability}/dashboards/services.json") }
}

resource "helm_release" "loki" {
  name       = "loki"
  namespace  = helm_release.monitoring.namespace
  repository = "https://grafana-community.github.io/helm-charts"
  chart      = "loki"
  version    = "22.8.3"
  values = [yamlencode({
    deploymentMode = "Monolithic"
    loki = {
      auth_enabled = false
      commonConfig = { replication_factor = 1 }
      storage      = { type = "filesystem" }
      schemaConfig = {
        configs = [{
          from  = "2026-01-01", store = "tsdb", object_store = "filesystem", schema = "v13"
          index = { prefix = "loki_index_", period = "24h" }
        }]
      }
      limits_config = { retention_period = "336h" }
      compactor     = { retention_enabled = true, delete_request_store = "filesystem" }
    }
    singleBinary = {
      replicas    = 1
      persistence = { enabled = true, storageClass = "disk", size = "20Gi" }
      resources   = { requests = { cpu = "100m", memory = "512Mi" }, limits = { memory = "1Gi" } }
    }
    backend      = { replicas = 0 }
    read         = { replicas = 0 }
    write        = { replicas = 0 }
    gateway      = { enabled = false }
    chunksCache  = { enabled = false }
    resultsCache = { enabled = false }
    lokiCanary   = { enabled = false }
    test         = { enabled = false }
  })]
  depends_on = [kubernetes_storage_class_v1.disk]
}

resource "helm_release" "tempo" {
  name       = "tempo"
  namespace  = helm_release.monitoring.namespace
  repository = "https://grafana-community.github.io/helm-charts"
  chart      = "tempo"
  version    = "3.2.2"
  values = [yamlencode({
    tempo = {
      retention        = "72h"
      reportingEnabled = false
      resources        = { requests = { cpu = "100m", memory = "512Mi" }, limits = { memory = "1Gi" } }
    }
    persistence = { enabled = true, storageClassName = "disk", size = "10Gi" }
  })]
  depends_on = [kubernetes_storage_class_v1.disk]
}

# Reads the log of every DishDash pod and sends it to Loki.
resource "helm_release" "alloy" {
  name       = "alloy"
  namespace  = helm_release.monitoring.namespace
  repository = "https://grafana.github.io/helm-charts"
  chart      = "alloy"
  version    = "1.17.0"
  values = [yamlencode({
    controller = { type = "deployment", replicas = 1 }
    alloy = {
      enableReporting = false
      configMap       = { content = file("${path.module}/logs.alloy") }
      resources       = { requests = { cpu = "50m", memory = "128Mi" }, limits = { memory = "256Mi" } }
    }
  })]
}
