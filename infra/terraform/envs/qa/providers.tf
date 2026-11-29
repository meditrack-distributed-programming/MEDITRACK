provider "aws" {
  region = var.region

  default_tags {
    tags = {
      Project     = "MediTrack"
      Environment = local.environment
      ManagedBy   = "Terraform"
    }
  }
}
