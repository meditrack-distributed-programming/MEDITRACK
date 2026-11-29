# Terraform

Infrastructure as code of MediTrack on AWS. State is stored in Amazon S3, never in Git.

> Status: QA is applied in us-east-1 (network, container repositories, application host, database, load balancers and API Gateway). Production is validated but not applied yet.

## Layout

| Directory | Content | Region |
| --- | --- | --- |
| `bootstrap/` | Configures the bucket of the Terraform state, once | us-east-1 |
| `modules/` | Reusable modules | |
| `envs/qa/` | QA environment | us-east-1 |
| `envs/prod/` | Production environment | us-west-2 |

## Requirements

- Terraform 1.11 or later (the checks use 1.17.2).
- AWS CLI v2, only to create resources.

## Check the code without AWS

From the repository root:

```bash
terraform fmt -check -recursive infra/terraform
terraform -chdir=infra/terraform/envs/qa init -backend=false
terraform -chdir=infra/terraform/envs/qa validate
```

The same checks run for `bootstrap`, `envs/qa` and `envs/prod` on every pull request that changes this folder (`.github/workflows/terraform.yml`). They use no AWS credentials.

## Create resources

Nothing is applied without the approval of the project owner.

1. Start the lab and copy the temporary credentials into `~/.aws/credentials`. They expire with each session and are never committed. Check them with `aws sts get-caller-identity`.
2. Create the state bucket with the AWS CLI, once:

   ```bash
   BUCKET="meditrack-tfstate-$(aws sts get-caller-identity --query Account --output text)"
   aws s3api create-bucket --bucket "$BUCKET" --region us-east-1
   ```

   Then configure it with Terraform:

   ```bash
   terraform -chdir=infra/terraform/bootstrap init
   terraform -chdir=infra/terraform/bootstrap plan -out=tfplan
   terraform -chdir=infra/terraform/bootstrap apply tfplan
   ```

3. Move the state of the bootstrap into the new bucket, so that it does not stay on the laptop. Create `bootstrap/backend_override.tf` (ignored by Git):

   ```hcl
   terraform {
     backend "s3" {
       key          = "bootstrap/terraform.tfstate"
       region       = "us-east-1"
       encrypt      = true
       use_lockfile = true
     }
   }
   ```

   Then run the following command with the bucket name shown by step 2, and delete the local state files that remain:

   ```bash
   terraform -chdir=infra/terraform/bootstrap init -migrate-state -backend-config="bucket=BUCKET_NAME"
   ```

4. In the environment folder, copy `backend.hcl.example` to `backend.hcl` (ignored by Git) and write the bucket name. Then:

   ```bash
   terraform -chdir=infra/terraform/envs/qa init -backend-config=backend.hcl
   terraform -chdir=infra/terraform/envs/qa plan -out=tfplan
   terraform -chdir=infra/terraform/envs/qa apply tfplan
   ```

5. After a demonstration, remove the environment to protect the budget:

   ```bash
   terraform -chdir=infra/terraform/envs/qa destroy
   ```

   This does not touch the state bucket. Do not run `destroy` on `bootstrap`: it would remove the versioning and the access rules of that bucket.

## Learner Lab limits

- Only `us-east-1` and `us-west-2`.
- IAM roles cannot be created: resources use the existing `LabRole` and `LabInstanceProfile`.
- `LabRole` can only read from Amazon ECR; images are pushed with the user of the lab session.
- A service control policy denies reading the object lock configuration of S3 buckets, so the `aws_s3_bucket` resource fails after creating a bucket. Buckets are created with the AWS CLI and Terraform manages their settings.
- Credentials expire with each session.
- Spending more than the budget deactivates the account.

## Cost

The network, the empty repositories and the state bucket have no hourly charge; storage and traffic are billed by use.

Each environment has these hourly resources. Approximate list prices, to be checked against the AWS price list:

| Resource | USD per hour |
| --- | --- |
| EC2 `t3.large` with its public address and 30 GiB disk | 0.09 |
| RDS `db.t3.micro` with 20 GiB and its secret | 0.02 |
| Public load balancer with its two public addresses | 0.035 |
| Internal load balancer | 0.025 |

That is about USD 4 per day and per environment; API Gateway is billed by request. The lab stops the EC2 host when a session ends and starts it again with the next one, but the database and the load balancers may keep running and charging. The cost of the directory is estimated by its own tasks.

## Request path

```text
Cloudflare domain -> public load balancer -> host
API Gateway -> VPC Link -> internal load balancer -> host
```

Both load balancers answer 403 on `/internal/*`. Limits: the public load balancer serves plain HTTP and accepts any address until the domains are connected, and requests that arrive through the domains do not pass through API Gateway. Token validation in API Gateway is added after MS-01 issues tokens.

## Administer the host

There is no SSH key, and only the load balancers can reach the host. Open a shell with Session Manager, from the EC2 console (**Connect**) or from the AWS CLI with its Session Manager plugin.

## Not included

The bastion host is postponed for this delivery, so there is no bastion module. The directory is added by its own tasks. The database runs in a single availability zone to protect the budget.
