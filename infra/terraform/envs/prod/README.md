# Production environment

Terraform configuration for production (us-west-2). State is stored in Amazon S3 under `prod/terraform.tfstate` in the bucket of us-east-1, never in Git.

It uses the `network` module (`10.20.0.0/16`) and the `ecr` module.

Commands are described in [the Terraform README](../../README.md).
