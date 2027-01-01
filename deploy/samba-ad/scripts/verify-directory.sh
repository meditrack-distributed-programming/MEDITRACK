#!/usr/bin/env bash
# Checks the directory behaviour that MS-01 relies on. Passwords are never printed.
set -euo pipefail
source /opt/meditrack/lib.sh

readonly PASSWORDS_FILE="$SECRETS_DIR/synthetic-users.csv"
readonly KEYCLOAK_PASSWORD_FILE="$SECRETS_DIR/keycloak-reader-password"
readonly BASE_DN="OU=MediTrack,DC=${DNS_DOMAIN//./,DC=}"
readonly GROUPS_DN="OU=Groups,$BASE_DN"
failures=0

password_of() {
    awk -F, -v user="$1" '$1 == user { print $2 }' "$PASSWORDS_FILE"
}

# LDAP filter that matches only the synthetic users of users.csv. Patients who registered
# themselves through MS-01 also live under the MediTrack unit and must not change the counts.
synthetic_users_filter() {
    local username filter=""
    while IFS=, read -r username _; do
        filter+="(sAMAccountName=$username)"
    done < <(tail -n +2 "$SCRIPTS_DIR/users.csv")
    printf '(|%s)' "$filter"
}

SYNTHETIC_USERS="$(synthetic_users_filter)"
readonly SYNTHETIC_USERS

# change_description <bind user> <password>: tries to change the description of physician01
change_description() {
    local dn
    dn="$(ldaps ldapsearch -LLL -D "$1" -w "$2" -b "$BASE_DN" "(sAMAccountName=physician01)" dn \
        | sed -n 's/^dn: //p')"
    printf 'dn: %s\nchangetype: modify\nreplace: description\ndescription: changed\n' "$dn" \
        | ldaps ldapmodify -D "$1" -w "$2"
}

# check <expected: accepted|rejected> <description> <command...>
check() {
    local expected="$1" description="$2" actual=rejected
    shift 2
    if "$@" > /dev/null 2>&1; then
        actual=accepted
    fi
    if [[ "$actual" == "$expected" ]]; then
        echo "PASS  $description: $actual"
    else
        echo "FAIL  $description: $actual, expected $expected"
        failures=$((failures + 1))
    fi
}

# count <expected> <description> <LDAP filter>
count() {
    local expected="$1" description="$2" actual
    actual="$(ldaps ldapsearch -LLL -D "physician01@$DNS_DOMAIN" -w "$(password_of physician01)" \
        -b "$BASE_DN" "$3" dn | grep -c '^dn:' || true)"
    if [[ "$actual" == "$expected" ]]; then
        echo "PASS  $description: $actual"
    else
        echo "FAIL  $description: $actual, expected $expected"
        failures=$((failures + 1))
    fi
}

check accepted "Valid user over LDAPS" \
    ldaps ldapwhoami -D "physician01@$DNS_DOMAIN" -w "$(password_of physician01)"
check rejected "Wrong password" \
    ldaps ldapwhoami -D "physician01@$DNS_DOMAIN" -w "wrong-password"
check rejected "Disabled account" \
    ldaps ldapwhoami -D "physician04@$DNS_DOMAIN" -w "$(password_of physician04)"
check rejected "Password sent without TLS" \
    ldapwhoami -x -o nettimeout=3 -H ldap://localhost:389 \
    -D "physician01@$DNS_DOMAIN" -w "$(password_of physician01)"

count 7 "Role organizational units" \
    "(&(objectClass=organizationalUnit)(!(ou=MediTrack))(!(ou=Groups)))"
count 28 "Synthetic users" "(&(objectClass=user)$SYNTHETIC_USERS)"
count 3 "Disabled synthetic users" \
    "(&(objectClass=user)(userAccountControl:1.2.840.113556.1.4.803:=2)$SYNTHETIC_USERS)"

# The directory is the only source of the people (US-55)
count 7 "Role groups" "(objectClass=group)"
count 1 "Physician in its role group with its facility" \
    "(&(sAMAccountName=physician01)(department=center-a)(memberOf=CN=ORIGINATING_PHYSICIAN,$GROUPS_DN))"
count 1 "Auditor in its role group" \
    "(&(sAMAccountName=auditor01)(memberOf=CN=AUDITOR,$GROUPS_DN))"
count 1 "Patient in its role group with its patient id" \
    "(&(sAMAccountName=patient01)(employeeNumber=PAT-SYN-0001)(memberOf=CN=PATIENT,$GROUPS_DN))"
count 27 "Synthetic users with a role" "(&(objectClass=user)(memberOf=*)$SYNTHETIC_USERS)"

# The account of Keycloak reads the directory and cannot change it
check accepted "Keycloak account reads the directory" \
    ldaps ldapsearch -LLL -D "svc-keycloak@$DNS_DOMAIN" -w "$(cat "$KEYCLOAK_PASSWORD_FILE")" \
    -b "$BASE_DN" "(sAMAccountName=physician01)" dn
check rejected "Keycloak account changes a user" \
    change_description "svc-keycloak@$DNS_DOMAIN" "$(cat "$KEYCLOAK_PASSWORD_FILE")"

if ((failures > 0)); then
    echo "$failures check(s) failed"
    exit 1
fi
echo "All directory checks passed"
