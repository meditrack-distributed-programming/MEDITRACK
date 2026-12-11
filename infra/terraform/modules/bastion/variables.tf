variable "name" {
  description = "Prefix of the resource names, for example meditrack-qa."
  type        = string
}

variable "vpc_id" {
  description = "Network of the bastion."
  type        = string
}

variable "public_subnet_ids" {
  description = "Public subnets where the bastion can start."
  type        = list(string)
}

variable "admin_cidr_blocks" {
  description = "Addresses allowed to open SSH, normally the administrator's own address with /32. Empty closes SSH."
  type        = list(string)
  default     = []

  validation {
    condition     = !contains(var.admin_cidr_blocks, "0.0.0.0/0")
    error_message = "SSH must never be open to the whole internet."
  }
}

variable "ssh_public_key" {
  description = "Public SSH key of the administrator. Empty leaves the instances without a key."
  type        = string
  default     = ""
}

variable "elastic_ip" {
  description = "Give the bastion a fixed address."
  type        = bool
  default     = false
}

variable "instance_count" {
  description = "Bastion instances (1 or 2)."
  type        = number
  default     = 1
}

variable "instance_type" {
  description = "Size of the bastion."
  type        = string
  default     = "t3.micro"
}

variable "instance_profile" {
  description = "Existing instance profile: the Learner Lab does not allow creating IAM roles."
  type        = string
  default     = "LabInstanceProfile"
}
