provider "aws" {
  region = var.region

  default_tags {
    tags = {
      Project   = "MediTrack"
      ManagedBy = "Terraform"
    }
  }
}

# The account identifier makes the bucket name unique without writing it in Git
data "aws_caller_identity" "current" {}

module "state_backend" {
  source = "../modules/state-backend"

  bucket_name = "meditrack-tfstate-${data.aws_caller_identity.current.account_id}"
}
