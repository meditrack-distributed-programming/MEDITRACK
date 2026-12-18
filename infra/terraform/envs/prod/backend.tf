terraform {
  # The bucket name is passed with -backend-config=backend.hcl.
  # Production has its own AWS account, so its state bucket is not shared with QA. Like the
  # other buckets it is named with the account id and kept in us-east-1.
  backend "s3" {
    key          = "prod/terraform.tfstate"
    region       = "us-east-1"
    encrypt      = true
    use_lockfile = true
  }
}
