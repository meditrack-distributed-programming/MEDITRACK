variable "name" {
  description = "Prefix of the resource names, for example meditrack-qa."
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

variable "instance_type" {
  description = "Size of the host. The Learner Lab allows up to large."
  type        = string
  default     = "t3.large"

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

variable "placeholder_image" {
  description = "Web server that answers on port 80 until the services are deployed."
  type        = string
  default     = "public.ecr.aws/nginx/nginx:1.28-alpine"
}
