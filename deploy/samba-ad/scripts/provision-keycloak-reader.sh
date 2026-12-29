#!/usr/bin/env bash
# Creates the account that Keycloak uses to read the directory (US-55). It receives no delegated
# right, so it can read like any domain user and cannot change anything. Its password is generated
# here and stays inside the container volume.
set -euo pipefail
source /opt/meditrack/lib.sh

readonly READER=svc-keycloak
readonly READER_MARKER="$STATE_DIR/.keycloak-reader"
readonly READER_PASSWORD_FILE="$SECRETS_DIR/keycloak-reader-password"

[[ -f "$READER_MARKER" ]] && exit 0

password="$(random_password)"
if samba-tool user show "$READER" > /dev/null 2>&1; then
    samba-tool user setpassword "$READER" --newpassword="$password"
else
    # In the default Users container, outside the MediTrack branch, so it can never sign in to MediTrack
    samba-tool user create "$READER" "$password" \
        --description="Keycloak user federation (read only)"
fi
samba-tool user setexpiry "$READER" --noexpiry

install -d -m 700 "$SECRETS_DIR"
(umask 077 && printf '%s\n' "$password" > "$READER_PASSWORD_FILE")
touch "$READER_MARKER"
echo "Read-only account $READER created for Keycloak"
