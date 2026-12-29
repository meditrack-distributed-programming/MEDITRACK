#!/usr/bin/env bash
# Gives every synthetic user of users.csv a password derived from SYNTHETIC_USERS_SECRET (US-55).
# Each user gets a different password, and the same secret always gives the same passwords, so
# they stay the same after a restart or a new directory. Each environment uses its own secret.
# Without the variable the random passwords of seed-directory.sh are kept. Accounts registered by
# people are never touched.
set -euo pipefail
source /opt/meditrack/lib.sh

readonly PASSWORDS_FILE="$SECRETS_DIR/synthetic-users.csv"

[[ -z "${SYNTHETIC_USERS_SECRET:-}" ]] && exit 0

# HMAC-SHA256 of the username with the secret; the prefix satisfies the complexity rules of AD
derived_password() {
    local digest
    digest="$(printf '%s' "$1" | openssl dgst -sha256 -hmac "$SYNTHETIC_USERS_SECRET" -binary \
        | base64 | tr -dc 'A-Za-z0-9')"
    printf 'Mt1!%s' "${digest:0:16}"
}

expected="$(mktemp "$SECRETS_DIR/.synthetic-users.XXXXXX")"
echo "username,password,enabled" > "$expected"
while IFS=, read -r username _ou _given _surname enabled _; do
    echo "$username,$(derived_password "$username"),$enabled" >> "$expected"
done < <(tail -n +2 "$SCRIPTS_DIR/users.csv")

# Nothing to do when every synthetic user already has its password
if cmp -s "$expected" "$PASSWORDS_FILE"; then
    rm -f "$expected"
    exit 0
fi

while IFS=, read -r -u 3 username password enabled; do
    if ! samba-tool user setpassword "$username" --newpassword="$password" > /dev/null 2>&1; then
        # A password refused by the policy must not stop the domain controller
        rm -f "$expected"
        echo "The derived password was refused for $username; the previous passwords stay" >&2
        exit 0
    fi
    # setpassword enables the account, so the users disabled for negative tests are disabled again
    if [[ "$enabled" == "false" ]]; then
        samba-tool user disable "$username" > /dev/null
    fi
done 3< <(tail -n +2 "$expected")

# mktemp already created the file readable by root only
mv "$expected" "$PASSWORDS_FILE"
echo "Synthetic users now use the passwords derived from SYNTHETIC_USERS_SECRET"
