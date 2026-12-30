variable "name" {
  description = "Name of the service, for example meditrack-qa-ms01."
  type        = string
}

variable "region" {
  description = "Region of the logs."
  type        = string
}

variable "subnet_ids" {
  description = "Private subnets of the tasks."
  type        = list(string)
}

variable "cluster_arn" {
  description = "ECS cluster."
  type        = string
}

variable "cluster_name" {
  description = "Name of that cluster."
  type        = string
}

variable "role_arn" {
  description = "Existing role of the task and of its execution (LabRole)."
  type        = string
}

variable "container_name" {
  description = "Name of the container inside the task."
  type        = string
}

variable "image" {
  description = "Image in Amazon ECR, with its tag."
  type        = string
}

variable "port" {
  description = "Port of the service."
  type        = number
}

variable "cpu" {
  description = "CPU units of one task (1024 is one vCPU)."
  type        = number
}

variable "memory" {
  description = "Memory of one task in MiB."
  type        = number
}

variable "min_count" {
  description = "Fewest tasks."
  type        = number
}

variable "max_count" {
  description = "Most tasks."
  type        = number
}

variable "cpu_target_percent" {
  description = "Average CPU that auto scaling tries to keep."
  type        = number
  default     = 60
}

variable "requests_per_task" {
  description = "Requests per minute and task that auto scaling tries to keep."
  type        = number
}

variable "request_metric_label" {
  description = "Load balancer and target group, as the request metric names them."
  type        = string
}

variable "target_group_arn" {
  description = "Target group of the service."
  type        = string
}

variable "environment" {
  description = "Plain settings of the container."
  type        = map(string)
}

variable "secrets" {
  description = "Settings read from Secrets Manager, as variable => ARN (with the JSON key if needed)."
  type        = map(string)
  default     = {}
}

variable "entry_point" {
  description = "Replaces the entry point of the image. Null keeps it."
  type        = list(string)
  default     = null
}

variable "health_check_grace_period_seconds" {
  description = "Seconds a new task has to start before the health checks of the load balancer count. Keycloak needs more on its first start, while it creates its database tables."
  type        = number
  default     = 120
}

variable "log_retention_days" {
  description = "Days that the logs are kept."
  type        = number
  default     = 7
}

variable "security_group_id" {
  description = "Security group of the tasks."
  type        = string
}
