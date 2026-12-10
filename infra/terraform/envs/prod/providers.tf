provider "aws" {
  region = var.region

  default_tags {
    tags = {
      Project     = "MediTrack"
      Environment = "prod"
      ManagedBy   = "Terraform"
    }
  }
}
