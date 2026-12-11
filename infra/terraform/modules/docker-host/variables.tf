variable "name" {
  description = "Prefix of the resource names, for example meditrack-qa."
  type        = string
}

variable "vpc_id" {
  description = "Network of the host."
  type        = string
}

variable "subnet_id" {
  description = "Private subnet of the host."
  type        = string
}

variable "instance_type" {
  description = "Size of the host. The Learner Lab allows up to large."
  type        = string
  default     = "t3.small"

  validation {
    condition     = can(regex("^t3\\.(micro|small|medium|large)$", var.instance_type))
    error_message = "instance_type must be a t3 size from micro to large."
  }
}

variable "instance_profile" {
  description = "Existing instance profile: the Learner Lab does not allow creating IAM roles."
  type        = string
  default     = "LabInstanceProfile"
}

variable "root_volume_size" {
  description = "Disk size in GiB."
  type        = number
  default     = 30

  validation {
    condition     = var.root_volume_size >= 8 && var.root_volume_size <= 100
    error_message = "root_volume_size must be between 8 and 100 GiB."
  }
}

variable "compose_version" {
  description = "Docker Compose release installed on the host."
  type        = string
  default     = "v5.8.1"
}

variable "compose_sha256" {
  description = "SHA-256 of the linux-x86_64 binary of that release."
  type        = string
  default     = "cf2713394ca63900da5d00e0be12045634cea93a504e1ab2f2ae24eed7f2d359"
}

variable "bastion_security_group_id" {
  description = "Security group of the bastion, the only source of SSH."
  type        = string
}

variable "key_name" {
  description = "Key pair of the administrator. Null leaves the host without SSH keys."
  type        = string
  default     = null
}

variable "service_port" {
  description = "Port of the service that the host runs."
  type        = number
}

variable "client_security_group_ids" {
  description = "Who may call that port, as name => security group."
  type        = map(string)
  default     = {}
}
