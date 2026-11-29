# Terraform modules

Reusable Terraform modules shared by all environments.

| Module | Creates | Main outputs |
| --- | --- | --- |
| `network` | VPC, two public and two private subnets in two availability zones, internet gateway, route tables and a closed default security group | `vpc_id`, `public_subnet_ids`, `private_subnet_ids` |
| `ecr` | One container repository per microservice, with immutable tags, scan on push and a limit of stored images | `repository_urls` |
| `state-backend` | Versioning, encryption, public access block and TLS-only policy of the existing S3 bucket of the Terraform state | `bucket_name` |

There is no NAT gateway, to protect the budget: the private subnets have no route to the internet.
