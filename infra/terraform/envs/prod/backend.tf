terraform {
  # The bucket name is passed with -backend-config=backend.hcl.
  # One bucket in us-east-1 holds the state of every environment.
  backend "s3" {
    key          = "prod/terraform.tfstate"
    region       = "us-east-1"
    encrypt      = true
    use_lockfile = true
  }
}
