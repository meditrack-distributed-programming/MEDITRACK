variable "region" {
  description = "Region of the QA environment."
  type        = string
  default     = "us-east-1"

  validation {
    condition     = contains(["us-east-1", "us-west-2"], var.region)
    error_message = "The Learner Lab only allows us-east-1 and us-west-2."
  }
}

variable "vpc_cidr" {
  description = "IPv4 range of the QA network."
  type        = string
  default     = "10.10.0.0/16"
}
