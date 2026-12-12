#!/usr/bin/env bash
# Stops the job unless the AWS session belongs to the account declared for the environment.
# QA and production run in different Learner Lab accounts. The account of each one is the
# variable AWS_ACCOUNT_ID of its GitHub environment, so it is never written in the repository
# and a session of the wrong lab cannot create or destroy anything in the other environment.
#
# Usage: assert-account.sh <qa|prod> <expected account id>
# Run it right after the AWS credentials are configured. Account ids are never printed.
set -euo pipefail

readonly ENVIRONMENT="$1" EXPECTED="${2:-}"

if [[ ! "$EXPECTED" =~ ^[0-9]{12}$ ]]; then
    echo "::error::Set the variable AWS_ACCOUNT_ID (12 digits) in the GitHub environment of $ENVIRONMENT."
    exit 1
fi

actual="$(aws sts get-caller-identity --query Account --output text)"
if [[ "$actual" != "$EXPECTED" ]]; then
    echo "::error::The AWS credentials of the $ENVIRONMENT environment are not from the account in its AWS_ACCOUNT_ID variable. Copy the AWS Details of the right Learner Lab."
    exit 1
fi

echo "The AWS account of $ENVIRONMENT is the expected one"
