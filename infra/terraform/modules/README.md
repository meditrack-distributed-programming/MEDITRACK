# Terraform modules

Reusable Terraform modules shared by all environments.

| Module | Creates | Main outputs |
| --- | --- | --- |
| `network` | VPC, two public and two private subnets in two availability zones, internet gateway, route tables and a closed default security group | `vpc_id`, `public_subnet_ids`, `private_subnet_ids` |
| `app-host` | EC2 host with Docker and Docker Compose, no inbound rule, administered with Session Manager | `instance_id`, `security_group_id` |
| `automation-host` | Separate EC2 host for n8n (reuses `app-host`) and the security group rules between it and the application host | `instance_id`, `private_ip` |
| `database` | Private PostgreSQL on Amazon RDS, password managed by Secrets Manager, daily backup, optional standby in a second zone (`multi_az`) | `address`, `master_secret_arn` |
| `load-balancer` | Application Load Balancer, public or internal, with health checks, 403 on `/internal/*` and the only inbound rule of the host | `dns_name`, `listener_arn` |
| `api-gateway` | HTTP API with throttling that reaches the internal load balancer through a VPC Link | `endpoint` |
| `notifications-table` | DynamoDB table of MS-06 with on-demand capacity and encryption; backups and deletion protection are optional | `table_name`, `table_arn` |
| `ecr` | One container repository per microservice, with immutable tags, scan on push and a limit of stored images | `repository_urls` |
| `state-backend` | Versioning, encryption, public access block and TLS-only policy of the existing S3 bucket of the Terraform state | `bucket_name` |

There is no NAT gateway, to protect the budget: the private subnets have no route to the internet. For that reason the application host is in a public subnet, and only the load balancers can reach it.
