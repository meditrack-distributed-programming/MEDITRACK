# QA environment

Terraform configuration for QA (us-east-1). State is stored in Amazon S3 under `qa/terraform.tfstate`, never in Git.

It uses the `network` (`10.10.0.0/16`), `ecr`, `app-host`, `automation-host` (n8n), `database`, `load-balancer` and `api-gateway` modules. The environment is destroyed after each demonstration, so its repositories can be removed even when they hold images and its database is deleted without a last snapshot.

Commands are described in [the Terraform README](../../README.md).
