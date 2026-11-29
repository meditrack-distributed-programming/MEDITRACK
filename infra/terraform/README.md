# Terraform

Infrastructure as code of MediTrack on AWS. State is stored in Amazon S3, never in Git.

> Status: the state bucket exists in us-east-1. The network and the container repositories are written and validated, but not applied yet.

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

The network, the empty repositories and the state bucket have no hourly charge; storage and traffic are billed by use. Servers, load balancers and other hourly resources are added by later tasks, with their cost estimated before they are applied.

## Not included

The bastion host is postponed for this delivery, so there is no bastion module. Compute, load balancer and API Gateway resources are added by their own tasks.
