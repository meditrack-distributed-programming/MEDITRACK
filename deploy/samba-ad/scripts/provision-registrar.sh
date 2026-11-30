#!/usr/bin/env bash
# Creates the service account that MS-01 uses to register patients. Its rights are delegated on the
# patients organizational unit only: it can create, enable and delete user accounts there and set
# their passwords, and nothing anywhere else. Its password is generated here and stays inside the
# container volume.
set -euo pipefail
source /opt/meditrack/lib.sh

readonly REGISTRAR=svc-register
readonly DOMAIN_DN="DC=${DNS_DOMAIN//./,DC=}"
readonly PATIENTS_OU="OU=Patients,OU=MediTrack,$DOMAIN_DN"
readonly REGISTRAR_MARKER="$STATE_DIR/.registrar"
readonly REGISTRAR_PASSWORD_FILE="$SECRETS_DIR/registrar-password"

# Schema identifiers of Active Directory, the same in Samba and in Windows Server
readonly USER_CLASS=bf967aba-0de6-11d0-a285-00aa003049e2
readonly RESET_PASSWORD=00299570-246d-11d0-a768-00aa006e0529

[[ -f "$REGISTRAR_MARKER" ]] && exit 0

if ! samba-tool ou list | grep -qxF "OU=Patients,OU=MediTrack"; then
    samba-tool ou add "OU=Patients,OU=MediTrack"
fi

password="$(random_password)"
if samba-tool user show "$REGISTRAR" > /dev/null 2>&1; then
    samba-tool user setpassword "$REGISTRAR" --newpassword="$password"
else
    # In the default Users container, outside the MediTrack branch, so it can never sign in to MediTrack
    samba-tool user create "$REGISTRAR" "$password" \
        --description="MediTrack patient registration (delegated on the patients OU)"
fi
samba-tool user setexpiry "$REGISTRAR" --noexpiry

sid="$(samba-tool user show "$REGISTRAR" --attributes=objectSid | sed -n 's/^objectSid: //p')"
if [[ ! "$sid" =~ ^S-1-5-21- ]]; then
    echo "Could not read the SID of $REGISTRAR" >&2
    exit 1
fi

# Delegation on the patients OU, one access control entry at a time:
#   create and delete user objects in the OU,
#   reset the password of the users below it,
#   read and write the properties of those users (for example userAccountControl)
for ace in \
    "(OA;;CCDC;$USER_CLASS;;$sid)" \
    "(OA;CIIO;CR;$RESET_PASSWORD;$USER_CLASS;$sid)" \
    "(OA;CIIO;RPWP;;$USER_CLASS;$sid)"; do
    samba-tool dsacl set --objectdn="$PATIENTS_OU" --sddl="$ace" > /dev/null
done

install -d -m 700 "$SECRETS_DIR"
(umask 077 && printf '%s\n' "$password" > "$REGISTRAR_PASSWORD_FILE")
touch "$REGISTRAR_MARKER"
echo "Registration account $REGISTRAR delegated on $PATIENTS_OU"
