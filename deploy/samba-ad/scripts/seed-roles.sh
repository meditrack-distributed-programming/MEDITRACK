#!/usr/bin/env bash
# Makes the directory the only source of the people of MediTrack (US-55): one group per application
# role, each synthetic user in the group of its role, and its facility and patient id as attributes.
# It has its own marker, so a directory that was seeded before this script existed receives it too.
# The marker carries a number: raise it when users.csv gains a role, so a directory that was
# already seeded receives the new group and its members on its next start (2: AUDITOR, US-68).
# Runs before the domain controller starts, so it writes to the directory database directly.
set -euo pipefail
source /opt/meditrack/lib.sh

readonly ROLES_MARKER="$STATE_DIR/.roles-seeded-2"
readonly DIRECTORY_DB="$STATE_DIR/private/sam.ldb"
readonly DOMAIN_DN="DC=${DNS_DOMAIN//./,DC=}"
readonly GROUPS_OU="OU=Groups,OU=MediTrack"
readonly ROLES=(ORIGINATING_PHYSICIAN ORIGINATING_COORDINATOR RECEIVING_COORDINATOR PATIENT SUPERVISOR ADMIN AUDITOR)

# Schema identifier of the member attribute, the same in Samba and in Windows Server
readonly MEMBER_ATTRIBUTE=bf9679c0-0de6-11d0-a285-00aa003049e2

[[ -f "$ROLES_MARKER" ]] && exit 0

if ! samba-tool ou list | grep -qxF "$GROUPS_OU"; then
    samba-tool ou add "$GROUPS_OU"
fi

for role in "${ROLES[@]}"; do
    if ! samba-tool group show "$role" > /dev/null 2>&1; then
        samba-tool group add "$role" --groupou="$GROUPS_OU" --description="MediTrack role $role"
    fi
done

# replace_attribute <username> <attribute> <value>
replace_attribute() {
    local dn
    dn="$(samba-tool user show "$1" --attributes=sAMAccountName | sed -n 's/^dn: //p')"
    printf 'dn: %s\nchangetype: modify\nreplace: %s\n%s: %s\n' "$dn" "$2" "$2" "$3" \
        | ldbmodify -H "$DIRECTORY_DB" > /dev/null
}

# Safe to repeat: an interrupted first run can run this script again
while IFS=, read -r -u 3 username _ou _given _surname _enabled role facility_id patient_id; do
    if [[ -n "$role" ]] && ! samba-tool group listmembers "$role" | grep -qxF "$username"; then
        samba-tool group addmembers "$role" "$username" > /dev/null
    fi
    if [[ -n "$facility_id" ]]; then
        replace_attribute "$username" department "$facility_id"
    fi
    if [[ -n "$patient_id" ]]; then
        replace_attribute "$username" employeeNumber "$patient_id"
    fi
done 3< <(tail -n +2 "$SCRIPTS_DIR/users.csv")

# The registration account may add members to the PATIENT group and to no other group
sid="$(samba-tool user show svc-register --attributes=objectSid | sed -n 's/^objectSid: //p')"
if [[ ! "$sid" =~ ^S-1-5-21- ]]; then
    echo "Could not read the SID of svc-register" >&2
    exit 1
fi
# A directory that receives a new version of this script already has the permission
if ! samba-tool dsacl get --objectdn="CN=PATIENT,$GROUPS_OU,$DOMAIN_DN" | grep -qF "$sid"; then
    samba-tool dsacl set --objectdn="CN=PATIENT,$GROUPS_OU,$DOMAIN_DN" \
        --sddl="(OA;;WP;$MEMBER_ATTRIBUTE;;$sid)" > /dev/null
fi

touch "$ROLES_MARKER"
echo "Directory roles seeded: ${#ROLES[@]} groups in $GROUPS_OU"
