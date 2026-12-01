# Production environment

Terraform configuration for production (us-west-2). State is stored in Amazon S3 under `prod/terraform.tfstate` in the bucket of us-east-1, never in Git.

It uses the `network` (`10.20.0.0/16`), `ecr`, `app-host`, `automation-host` (n8n), `database`, `load-balancer` and `api-gateway` modules. A last snapshot of the database is kept if the environment is destroyed.

Commands are described in [the Terraform README](../../README.md).
