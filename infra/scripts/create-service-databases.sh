#!/usr/bin/env bash
# Creates, on the RDS server of the environment, one database and one user for MS-02, MS-03, MS-05,
# MS-09, MS-11 and Keycloak, and closes the databases so that each user can open only its own. MS-01 keeps
# using the administrator and its database `ms01`. Inside `ms09` the first migration of MS-09 takes
# UPDATE, DELETE and TRUNCATE on the audit trail away from its own user, so it can only add and read.
#
# It can be run again at any time: a role or a database that exists is kept, and the password of
# each user is set again from its secret in Secrets Manager. No password is printed or stored.
# It runs on the bastion through Systems Manager (infra/scripts/run-on-host.sh), because the
# bastion and the tasks are the only ones that reach the database.
#
# Usage: create-service-databases.sh <qa|prod> <region> <administrator secret arn> <database host>
# DB_SSLMODE=disable is only for a test against a local PostgreSQL; RDS always uses SSL.
set -euo pipefail

readonly ENVIRONMENT="$1" REGION="$2" MASTER_SECRET="$3" HOST="$4"
readonly SERVICES=(ms02 ms03 ms05 ms09 ms11 keycloak)
export AWS_DEFAULT_REGION="$REGION"

# The client of PostgreSQL is not part of the image of the bastion
if ! command -v psql >/dev/null; then
    dnf install -y -q postgresql17 || dnf install -y -q postgresql16 || dnf install -y -q postgresql15
fi

secret_field() { # <secret id> <field>
    aws secretsmanager get-secret-value --secret-id "$1" --query SecretString --output text |
        python3 -c 'import json, sys; print(json.load(sys.stdin)[sys.argv[1]])' "$2"
}

# Opens a database as a user. The password travels in the environment, not in the command line.
# Usage: as_user <user> <password> <database> [psql arguments]
as_user() {
    local user="$1" password="$2" database="$3"
    shift 3
    PGPASSWORD="$password" PGCONNECT_TIMEOUT=10 \
        psql "host=$HOST port=5432 dbname=$database user=$user sslmode=${DB_SSLMODE:-require}" -v ON_ERROR_STOP=1 -q "$@"
}

master_user="$(secret_field "$MASTER_SECRET" username)"
master_password="$(secret_field "$MASTER_SECRET" password)"

for service in "${SERVICES[@]}"; do
    password="$(secret_field "meditrack-$ENVIRONMENT/$service-database" password)"
    [[ -n "$password" ]] || { echo "The secret of $service has no password"; exit 1; }

    # \gexec runs each row it receives as a command, so a name or a password is always quoted
    # by format() and never joined to the SQL by hand
    SERVICE="$service" SERVICE_PASSWORD="$password" as_user "$master_user" "$master_password" postgres -At <<'SQL'
\getenv service SERVICE
\getenv password SERVICE_PASSWORD
SELECT format('CREATE ROLE %I LOGIN', :'service')
 WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = :'service') \gexec
SELECT format('ALTER ROLE %I PASSWORD %L', :'service', :'password') \gexec
SELECT format('GRANT %I TO CURRENT_USER', :'service') \gexec
SELECT format('CREATE DATABASE %I OWNER %I', :'service', :'service')
 WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = :'service') \gexec
SQL
    echo "$service: user and database ready"
done

# By default every user may open every database. Only the owner of each database keeps the right
as_user "$master_user" "$master_password" postgres -At <<'SQL'
SELECT format('REVOKE CONNECT ON DATABASE %I FROM PUBLIC', datname)
  FROM pg_database WHERE datname IN ('ms01', 'ms02', 'ms03', 'ms05', 'ms09', 'ms11', 'keycloak') \gexec
SQL
echo "Databases closed to every user except their owner"

# Proof: each service opens its own database and none can open the others
for service in "${SERVICES[@]}"; do
    password="$(secret_field "meditrack-$ENVIRONMENT/$service-database" password)"
    as_user "$service" "$password" "$service" -At -c 'SELECT 1' >/dev/null
    for other in ms01 "${SERVICES[@]}"; do
        [[ "$other" == "$service" ]] && continue
        if as_user "$service" "$password" "$other" -At -c 'SELECT 1' >/dev/null 2>&1; then
            echo "ERROR: $service can open the database $other"
            exit 1
        fi
    done
    echo "$service: opens its own database and cannot open the others"
done
