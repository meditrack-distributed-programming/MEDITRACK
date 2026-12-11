variable "name" {
  description = "Prefix of the resource names, for example meditrack-qa."
  type        = string
}

variable "vpc_id" {
  description = "Network of the database."
  type        = string
}

variable "subnet_ids" {
  description = "Private subnets in at least two availability zones."
  type        = list(string)

  validation {
    condition     = length(var.subnet_ids) >= 2
    error_message = "RDS needs subnets in at least two availability zones."
  }
}

variable "client_security_group_ids" {
  description = "Who may connect, as name => security group."
  type        = map(string)
}

variable "engine_version" {
  description = "Major version of PostgreSQL."
  type        = string
  default     = "17"
}

variable "instance_class" {
  description = "Size of the database. The Learner Lab allows burstable sizes up to medium."
  type        = string
  default     = "db.t3.micro"

  validation {
    condition     = can(regex("^db\\.t[34]g?\\.(micro|small|medium)$", var.instance_class))
    error_message = "instance_class must be a burstable size from micro to medium."
  }
}

variable "allocated_storage" {
  description = "Storage in GiB."
  type        = number
  default     = 20

  validation {
    condition     = var.allocated_storage >= 20 && var.allocated_storage <= 100
    error_message = "allocated_storage must be between 20 and 100 GiB."
  }
}

variable "database_name" {
  description = "Database of MS-01."
  type        = string
  default     = "ms01"
}

variable "master_username" {
  description = "Administrator of the database. Its password is managed by Secrets Manager."
  type        = string
  default     = "ms01_admin"
}

variable "multi_az" {
  description = "Keep a standby copy in a second availability zone. It doubles the cost, so only production uses it."
  type        = bool
  default     = false
}

variable "backup_retention_days" {
  description = "Days that the automatic backups are kept."
  type        = number
  default     = 1
}

variable "skip_final_snapshot" {
  description = "Delete the database without a last snapshot. Only for disposable environments."
  type        = bool
  default     = false
}

variable "deletion_protection" {
  description = "Refuse to delete the database, also through terraform destroy."
  type        = bool
  default     = false
}
