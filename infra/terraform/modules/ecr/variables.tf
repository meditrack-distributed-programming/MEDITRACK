variable "namespace" {
  description = "First part of the repository names."
  type        = string
  default     = "meditrack"
}

variable "repositories" {
  description = "One repository is created for each name."
  type        = set(string)
  default     = ["ms01-identity", "ms02-facilities", "ms03-referrals", "ms05-tracking", "ms06-notifications", "ms09-audit", "ms11-patients", "samba-ad", "keycloak", "n8n", "kafka", "rabbitmq", "opensearch"]
}

variable "images_to_keep" {
  description = "Number of images kept in each repository."
  type        = number
  default     = 10
}

variable "force_delete" {
  description = "Allow terraform destroy to remove a repository that still holds images."
  type        = bool
  default     = false
}
