# QA environment

Terraform configuration for QA (us-east-1). State is stored in Amazon S3 under `qa/terraform.tfstate`, never in Git.

It uses the `network` module (`10.10.0.0/16`) and the `ecr` module. The environment is destroyed after each demonstration, so its repositories can be removed even when they hold images.

Commands are described in [the Terraform README](../../README.md).
