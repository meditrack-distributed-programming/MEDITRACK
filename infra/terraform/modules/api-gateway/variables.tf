variable "name" {
  description = "Prefix of the resource names, for example meditrack-qa."
  type        = string
}

variable "vpc_id" {
  description = "Network of the VPC Link."
  type        = string
}

variable "subnet_ids" {
  description = "Private subnets where the VPC Link places its network interfaces."
  type        = list(string)
}

variable "listener_arn" {
  description = "Listener of the internal load balancer."
  type        = string
}

variable "load_balancer_security_group_id" {
  description = "Security group of the internal load balancer."
  type        = string
}

variable "throttling_rate_limit" {
  description = "Requests per second accepted by the API."
  type        = number
  default     = 100
}

variable "throttling_burst_limit" {
  description = "Requests accepted in a burst."
  type        = number
  default     = 50
}

variable "integration_timeout_ms" {
  description = "Longest time that the API waits for the load balancer."
  type        = number
  default     = 10000

  validation {
    condition     = var.integration_timeout_ms >= 50 && var.integration_timeout_ms <= 30000
    error_message = "integration_timeout_ms must be between 50 and 30000."
  }
}

variable "routes" {
  description = "Route keys published to the internet."
  type        = set(string)
}

variable "log_retention_days" {
  description = "Days that the access logs are kept."
  type        = number
  default     = 7
}
