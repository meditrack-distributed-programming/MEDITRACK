terraform {
  # The bucket name is passed with -backend-config=backend.hcl
  backend "s3" {
    key          = "qa/terraform.tfstate"
    region       = "us-east-1"
    encrypt      = true
    use_lockfile = true
  }
}
