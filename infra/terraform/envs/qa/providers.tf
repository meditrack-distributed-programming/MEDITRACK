provider "aws" {
  region = var.region

  default_tags {
    tags = {
      Project     = "MediTrack"
      Environment = "qa"
      ManagedBy   = "Terraform"
    }
  }
}
