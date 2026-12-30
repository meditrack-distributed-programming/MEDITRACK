#!/usr/bin/env bash
# Creates, with the AWS CLI, the three buckets of an environment when they do not exist yet:
# Terraform state, website and client artifacts (web build, desktop installer, Android APK).
# Terraform cannot create them: the state must exist before the first init, and the Learner Lab
# denies a call that Terraform needs to manage a bucket.
#
# Usage: ensure-buckets.sh <qa|prod> <region> [web domain]
# Prints NAME=value lines; in GitHub Actions they are also added to the environment.
set -euo pipefail

readonly ENVIRONMENT="$1" REGION="$2" WEB_DOMAIN="${3:-}"
account="$(aws sts get-caller-identity --query Account --output text)"

state_bucket="meditrack-tfstate-$ENVIRONMENT-$account"
artifacts_bucket="meditrack-artifacts-$ENVIRONMENT-$account"
# A Cloudflare record can only point to a website bucket that is named like the domain
web_bucket="${WEB_DOMAIN:-meditrack-web-$ENVIRONMENT-$account}"

ensure() {
    local bucket="$1" region="$2"
    if aws s3api head-bucket --bucket "$bucket" 2>/dev/null; then
        echo "Bucket $bucket already exists" >&2
        return
    fi
    echo "Creating bucket $bucket in $region" >&2
    if [[ "$region" == us-east-1 ]]; then
        aws s3api create-bucket --bucket "$bucket" --region "$region" >/dev/null
    else
        aws s3api create-bucket --bucket "$bucket" --region "$region" \
            --create-bucket-configuration "LocationConstraint=$region" >/dev/null
    fi
}

# Each environment runs in its own AWS account, so the buckets of QA and production never meet.
# The state bucket is always in us-east-1, the region written in backend.tf
ensure "$state_bucket" us-east-1
ensure "$artifacts_bucket" "$REGION"
ensure "$web_bucket" "$REGION"

# State and artifacts are private; every version of the state is kept
for bucket in "$state_bucket" "$artifacts_bucket"; do
    aws s3api put-public-access-block --bucket "$bucket" --public-access-block-configuration \
        BlockPublicAcls=true,IgnorePublicAcls=true,BlockPublicPolicy=true,RestrictPublicBuckets=true
done
# The website is public through its bucket policy (infra/terraform/modules/static-web). A new
# bucket blocks public policies, and S3 applies a change of that block a few seconds late: when
# Terraform lifted it and wrote the policy in the same second, the policy was refused (403). The
# final values are set here, minutes before Terraform writes the policy; Terraform keeps them.
aws s3api put-public-access-block --bucket "$web_bucket" --public-access-block-configuration \
    BlockPublicAcls=true,IgnorePublicAcls=true,BlockPublicPolicy=false,RestrictPublicBuckets=false
aws s3api put-bucket-versioning --bucket "$state_bucket" \
    --versioning-configuration Status=Enabled

printf 'STATE_BUCKET=%s\nWEB_BUCKET=%s\nARTIFACTS_BUCKET=%s\n' \
    "$state_bucket" "$web_bucket" "$artifacts_bucket" | tee -a "${GITHUB_ENV:-/dev/null}"
