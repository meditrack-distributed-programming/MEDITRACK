variable "bucket_name" {
  description = "Globally unique name of the bucket that stores the Terraform state."
  type        = string

  validation {
    condition     = can(regex("^[a-z0-9][a-z0-9-]{1,61}[a-z0-9]$", var.bucket_name))
    error_message = "bucket_name must have 3 to 63 lowercase letters, digits or hyphens."
  }
}
