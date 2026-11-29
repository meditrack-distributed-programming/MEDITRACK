variable "name" {
  description = "Name of the load balancer and its target group, for example meditrack-qa-public."
  type        = string

  validation {
    condition     = length(var.name) <= 32 && !startswith(var.name, "internal-")
    error_message = "name must have at most 32 characters and must not start with internal-."
  }
}

variable "internal" {
  description = "Reachable only from inside the network."
  type        = bool
}

variable "vpc_id" {
  description = "Network of the load balancer."
  type        = string
}

variable "subnet_ids" {
  description = "Subnets in at least two availability zones."
  type        = list(string)

  validation {
    condition     = length(var.subnet_ids) >= 2
    error_message = "An Application Load Balancer needs at least two availability zones."
  }
}

variable "ingress_cidr_blocks" {
  description = "Addresses allowed to reach the listener. Empty when another module adds its own rule."
  type        = list(string)
  default     = []
}

variable "target_instance_id" {
  description = "Host that receives the requests."
  type        = string
}

variable "target_security_group_id" {
  description = "Security group of the host, which receives an inbound rule for this load balancer."
  type        = string
}

variable "target_port" {
  description = "Port of the reverse proxy on the host."
  type        = number
  default     = 80
}

variable "health_check_path" {
  description = "Path that answers 200 when the host can receive requests."
  type        = string
  default     = "/health"
}

variable "blocked_paths" {
  description = "Paths that are never served through this load balancer."
  type        = list(string)
  default     = ["/internal", "/internal/*"]
}
