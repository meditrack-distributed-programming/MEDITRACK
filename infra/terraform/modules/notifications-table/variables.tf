variable "table_name" {
  description = "Name of the table; MS-06 reads it from NOTICES_TABLE."
  type        = string
}

variable "point_in_time_recovery" {
  description = "Keep continuous backups of the last 35 days."
  type        = bool
  default     = false
}

variable "deletion_protection" {
  description = "Refuse to delete the table, also through terraform destroy."
  type        = bool
  default     = false
}
