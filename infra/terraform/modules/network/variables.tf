variable "name" {
  description = "Prefix of the resource names, for example meditrack-qa."
  type        = string
}

variable "vpc_cidr" {
  description = "IPv4 range of the VPC. Subnets are /24 blocks of a /16 range."
  type        = string

  validation {
    condition     = can(cidrsubnet(var.vpc_cidr, 8, 0))
    error_message = "vpc_cidr must be a valid IPv4 range with room for the subnets."
  }
}

variable "availability_zone_count" {
  description = "Number of availability zones. A load balancer needs at least two."
  type        = number
  default     = 2

  validation {
    condition     = var.availability_zone_count >= 2 && var.availability_zone_count <= 3
    error_message = "availability_zone_count must be 2 or 3."
  }
}

variable "nat_gateway_count" {
  description = "NAT gateways. One saves money; one per zone survives the loss of a zone."
  type        = number
  default     = 1

  validation {
    condition     = var.nat_gateway_count >= 1 && var.nat_gateway_count <= var.availability_zone_count
    error_message = "nat_gateway_count must be between 1 and availability_zone_count."
  }
}
