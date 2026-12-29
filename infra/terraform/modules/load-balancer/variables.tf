variable "name" {
  description = "Name of the load balancer, for example meditrack-qa."
  type        = string

  validation {
    condition     = length(var.name) <= 26 && !startswith(var.name, "internal-")
    error_message = "name must have at most 26 characters and must not start with internal-."
  }
}

variable "vpc_id" {
  description = "Network of the load balancer."
  type        = string
}

variable "vpc_cidr" {
  description = "IPv4 range of that network."
  type        = string
}

variable "subnet_ids" {
  description = "Private subnets in at least two availability zones."
  type        = list(string)

  validation {
    condition     = length(var.subnet_ids) >= 2
    error_message = "An Application Load Balancer needs at least two availability zones."
  }
}

variable "services" {
  description = "Services behind the load balancer: their port, rule priority, paths (at most 5) and the path that answers 200 when a task is healthy."
  type = map(object({
    port        = number
    priority    = number
    paths       = list(string)
    health_path = string
  }))
}
