# Samba AD

Active Directory compatible domain controller. The same image runs on a laptop, in the CI system and on the directory host of the AWS environments (`deploy/aws/directory`). It is the only source of the people of MediTrack (US-55): account, password, role, facility, patient id and email.

## What it creates

- Domain `meditrack.local` (NetBIOS name `MEDITRACK`).
- LDAPS on port 636, with a certificate signed by a local certificate authority created on the first start. Passwords sent without TLS are rejected.
- Organizational unit `OU=MediTrack` with one unit per application role.
- 28 synthetic users with invented names, three of them disabled for negative tests. The names are listed in `scripts/users.csv`; none of them represents a real person.

| Organizational unit | Users | Disabled |
| --- | --- | --- |
| `OriginatingPhysicians` | `physician01` to `physician04` | `physician04` |
| `OriginatingCoordinators` | `origcoord01` to `origcoord04` | none |
| `ReceivingCoordinators` | `recvcoord01` to `recvcoord04` | `recvcoord04` |
| `Patients` | `patient01` to `patient04` | `patient04` |
| `Supervisors` | `supervisor01` to `supervisor04` | none |
| `Administrators` | `mtadmin01` to `mtadmin04` | none |
| `Auditors` | `auditor01` to `auditor04` | none |

### Roles, facility and patient id

`scripts/seed-roles.sh` reads the columns `role`, `facility_id` and `patient_id` of `users.csv`:

| Data | Where it lives in the directory |
| --- | --- |
| Role | Membership of a group in `OU=Groups,OU=MediTrack`: `ORIGINATING_PHYSICIAN`, `ORIGINATING_COORDINATOR`, `RECEIVING_COORDINATOR`, `PATIENT`, `SUPERVISOR`, `ADMIN`, `AUDITOR` (reads the audit trail of MS-09) |
| Facility (`facility_id`) | `department` attribute, for example `center-a` |
| Patient id (`patient_id`) | `employeeNumber` attribute, for example `PAT-SYN-0001` |
| Email of a registered patient | `mail` attribute |
| Patient waiting for the email verification | Disabled account |

`mtadmin04` has no role on purpose, for negative tests. The script has its own marker
(`.roles-seeded-2`), so a directory volume created before it existed receives the groups and
attributes on its next start, without deleting the volume. The number of the marker goes up when
`users.csv` gains a role (2: `AUDITOR`). `scripts/seed-directory.sh` likewise adds to a seeded
directory only the users that are new in `users.csv`, so the passwords of the others stay. Keycloak reads these values and puts
them in the tokens.

### Keycloak account

`svc-keycloak` is the account that Keycloak uses to read the directory over LDAPS
(`scripts/provision-keycloak-reader.sh`). Like `svc-register`, it lives in `CN=Users`, outside
`OU=MediTrack`, so it can never sign in to MediTrack. It receives no delegated right: it reads like
any domain user and cannot change anything. Its password is generated on the first start and kept in
`meditrack-secrets/keycloak-reader-password`.

### Registration account

`svc-register` is the service account that MS-01 uses to register patients (US-31). It lives in the
default `CN=Users` container, outside `OU=MediTrack`, so it can never sign in to MediTrack. Its rights
are delegated on `OU=Patients` (`scripts/provision-registrar.sh`) and on the `PATIENT` group, where it
may only add members (`scripts/seed-roles.sh`, entry `(OA;;WP;<member attribute>;;<SID>)`):

| Right on `OU=Patients` | Access control entry |
| --- | --- |
| Create and delete user objects | `(OA;;CCDC;<user class>;;<SID>)` |
| Reset the password of the users below it | `(OA;CIIO;CR;<Reset Password>;<user class>;<SID>)` |
| Read and write the properties of those users | `(OA;CIIO;RPWP;;<user class>;<SID>)` |

It has no right anywhere else: creating a user in another unit answers `Insufficient access (50)`.
Its password is generated on the first start and kept in `meditrack-secrets/registrar-password`
inside the volume. An existing volume receives the account the next time the image is rebuilt and
started:

```bash
docker compose -f deploy/compose/compose.yml up -d --build --wait samba-ad
```

MediTrack does not use Windows Server. If a Windows Server Active Directory ever replaced Samba, these
would be the same steps in PowerShell, as a domain administrator:

```powershell
New-ADUser -Name svc-register -SamAccountName svc-register -Path "CN=Users,DC=meditrack,DC=local" `
  -AccountPassword (Read-Host -AsSecureString "Password") -Enabled $true -PasswordNeverExpires $true
dsacls "OU=Patients,OU=MediTrack,DC=meditrack,DC=local" /G "MEDITRACK\svc-register:CCDC;user"
dsacls "OU=Patients,OU=MediTrack,DC=meditrack,DC=local" /I:S /G "MEDITRACK\svc-register:CA;Reset Password;user"
dsacls "OU=Patients,OU=MediTrack,DC=meditrack,DC=local" /I:S /G "MEDITRACK\svc-register:RPWP;;user"
```

The password is then stored in AWS Secrets Manager and given to MS-01 as `LDAP_REGISTRAR_PASSWORD`.

## Run

From the repository root:

```bash
docker compose -f deploy/compose/compose.yml up -d --build --wait
docker compose -f deploy/compose/compose.yml exec samba-ad bash /opt/meditrack/verify-directory.sh
```

The second command checks that a valid user is accepted, that a wrong password, a disabled account and a password sent without TLS are rejected, that the units, users and role groups exist, that a physician and a patient carry their facility and patient id, and that `svc-keycloak` can read but not change the directory.
The user counts look only at the synthetic users of `scripts/users.csv`, so patients who registered themselves through MS-01 (enabled or still waiting for their email check) do not change the result.

## Passwords and certificate

Passwords stay inside the `samba-data` volume and are never committed. By default every synthetic user
gets a random password on the first start. To keep the passwords after every restart (or after a new
volume), set a long secret phrase in `SYNTHETIC_USERS_SECRET` in `deploy/compose/.env`. On the next
start `scripts/set-synthetic-passwords.sh` gives each user of `users.csv` its own password: `Mt1!`
followed by 16 letters and digits of the HMAC-SHA256 of the username with the phrase. The same phrase
always gives the same passwords, and each environment (local, QA, production) uses its own phrase, so
a password of one environment does not work in another. Patients registered by people and the service
accounts keep their random passwords. In Git Bash:

```bash
# Passwords of the synthetic users
MSYS_NO_PATHCONV=1 docker compose -f deploy/compose/compose.yml exec samba-ad \
  cat /var/lib/samba/meditrack-secrets/synthetic-users.csv

# Password of one synthetic user of any environment, computed on your machine from the phrase of
# that environment (read -s keeps the phrase off the screen and out of the history)
read -rs -p "Secret phrase: " phrase; echo
printf '%s' physician01 | openssl dgst -sha256 -hmac "$phrase" -binary | base64 \
  | tr -dc 'A-Za-z0-9' | cut -c1-16 | sed 's/^/Mt1!/'

# Password of the registration account, straight into a variable for MS-01 (not printed)
export LDAP_REGISTRAR_PASSWORD=$(MSYS_NO_PATHCONV=1 docker compose \
  -f deploy/compose/compose.yml exec -T samba-ad \
  cat /var/lib/samba/meditrack-secrets/registrar-password | tr -d '\r\n')

# Certificate of the local authority, needed by LDAPS clients
MSYS_NO_PATHCONV=1 docker compose -f deploy/compose/compose.yml cp \
  samba-ad:/var/lib/samba/private/tls/ca.crt ./meditrack-local-ca.crt
```

Certificates are ignored by Git. The certificate is valid for `localhost`, `samba-ad`, `dc1` and `dc1.meditrack.local`.

## Local and AWS directory

The same image runs in both places, so only the address changes. The variable names are defined by the LDAPS adapter of MS-01 (MED-42).

| Setting | Local | AWS (QA and production) |
| --- | --- | --- |
| Address | `ldaps://localhost:636`, or `ldaps://samba-ad:636` inside Compose | `ldaps://` private name of the directory host |
| Domain | `meditrack.local` | `meditrack.local` |
| Base DN | `OU=MediTrack,DC=meditrack,DC=local` | `OU=MediTrack,DC=meditrack,DC=local` |
| Trusted certificate | Local certificate authority of the container | Certificate authority of the container on the directory host |
