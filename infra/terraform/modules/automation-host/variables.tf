variable "name" {
  description = "Prefix of the resource names, for example meditrack-qa-n8n."
  type        = string
}

variable "environment" {
  description = "Environment shown on the placeholder page."
  type        = string
}

variable "vpc_id" {
  description = "Network of the host."
  type        = string
}

variable "subnet_id" {
  description = "Public subnet of the host, which reaches the internet without a NAT gateway."
  type        = string
}

variable "app_security_group_id" {
  description = "Security group of the application host that runs MS-01 and MS-06."
  type        = string
}

variable "instance_type" {
  description = "Size of the host. n8n needs about 1 GiB of memory."
  type        = string
  default     = "t3.medium"
}

variable "instance_profile" {
  description = "Existing instance profile: the Learner Lab does not allow creating IAM roles."
  type        = string
  default     = "LabInstanceProfile"
}

variable "n8n_port" {
  description = "Port of n8n."
  type        = number
  default     = 5678
}

variable "ms01_port" {
  description = "Port of MS-01 on the application host."
  type        = number
  default     = 8081
}

variable "ms06_port" {
  description = "Port of MS-06 on the application host."
  type        = number
  default     = 8086
}
