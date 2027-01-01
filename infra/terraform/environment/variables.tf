variable "region" {
  type    = string
  default = "ap-south-1"
}

variable "environment" {
  type = string
  validation {
    condition     = contains(["staging", "production"], var.environment)
    error_message = "staging or production"
  }
}

variable "zone" {
  description = "An existing Route 53 hosted zone, e.g. example.com"
  type        = string
}

variable "host" {
  description = "The API's address inside that zone, e.g. api.example.com"
  type        = string
}

variable "kubernetes_version" {
  type    = string
  default = "1.36"
}

variable "admin_cidrs" {
  description = "Who may reach the Kubernetes API over the internet (a sign-in is needed as well). GitHub's runners have no fixed address, so closing this also means deploying from your own runner."
  type        = list(string)
  default     = ["0.0.0.0/0"]
}

variable "web_origins" {
  description = "Web sites that upload files straight to S3, e.g. https://admin.example.com"
  type        = list(string)
  default     = []
}

variable "database" {
  type = object({ instance_class = string, multi_az = bool, backup_days = number })
}

variable "redis" {
  type = object({ node_type = string, nodes = number })
}

variable "kafka" {
  type = object({ instance_type = string, disk_gb = number })
}
