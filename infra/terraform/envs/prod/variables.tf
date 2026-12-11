variable "region" {
  description = "Region of prod."
  type        = string
  default     = "us-west-2"

  validation {
    condition     = contains(["us-east-1", "us-west-2"], var.region)
    error_message = "The Learner Lab only allows us-east-1 and us-west-2."
  }
}

variable "web_bucket_name" {
  description = "Bucket of the website (infra/scripts/ensure-buckets.sh creates it)."
  type        = string
}

variable "web_domain" {
  description = "Domain assigned by the instructor, or empty."
  type        = string
  default     = ""
}

variable "admin_cidr_blocks" {
  description = "Addresses allowed to open SSH to the bastion, for example [\"203.0.113.7/32\"]."
  type        = list(string)
  default     = []
}

variable "ssh_public_key" {
  description = "Public SSH key of the administrator."
  type        = string
  default     = ""
}

variable "image_tags" {
  description = "Image tag of each microservice."
  type        = map(string)
  default     = {}
}

variable "deploy_services" {
  description = "False only in the first deployment of the environment."
  type        = bool
  default     = true
}

variable "bastion_instance_count" {
  description = "Bastion instances (1 or 2)."
  type        = number
  default     = 1
}

variable "protect_data" {
  description = "Set to false and apply before destroying production."
  type        = bool
  default     = true
}
