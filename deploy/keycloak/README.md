# Keycloak

Keycloak signs people in and issues the tokens of MediTrack. It does not store people: it reads them from Samba AD over LDAPS, which stays the only source of accounts, passwords, roles, facilities and patient ids (see [deploy/samba-ad](../samba-ad/README.md)).

| File | Purpose |
| --- | --- |
| [`realm/meditrack-realm.json`](realm/meditrack-realm.json) | The realm `meditrack`, imported on every first start (`start --import-realm`). Nobody configures Keycloak by hand |
| [`start-local.sh`](start-local.sh) | Starts Keycloak and its database on this computer, next to the local Samba AD |
| [`verify-realm.sh`](verify-realm.sh) | Three checks of a running Keycloak, also run by the end-to-end job of the pipeline |
| [`themes/meditrack`](themes/meditrack/login) | The MediTrack design of the sign-in page (style and texts in English and Spanish) |
| [`Dockerfile`](Dockerfile) | The image for AWS: the official image with the realm and the theme inside |

Image: `quay.io/keycloak/keycloak:26.8.4`, in production mode with its own PostgreSQL.

## Image for AWS

ECS cannot mount the folders of this repository, so on AWS Keycloak runs from its own image, built from [`Dockerfile`](Dockerfile): the official image of the same version, prepared once for PostgreSQL and health checks (`kc.sh build`), with `realm/` in `/opt/keycloak/data/import` and the theme in `/opt/keycloak/themes/meditrack`. Its command is `start --import-realm`.

The image holds no secret: the placeholders of the realm (table below) are filled from the environment of the ECS task. The deploy pipeline ([deploy.yml](../../.github/workflows/deploy.yml)) builds it only when this folder changed, with the tag `<environment>-<last commit of deploy/keycloak>`, and pushes it to the ECR repository `meditrack/keycloak`. The local environment and the CI system keep the official image with the folders mounted, so a change of the realm is tried locally without building anything.

```bash
# From the repository root
docker build -t meditrack/keycloak deploy/keycloak
```

## What the realm contains

**Directory (user federation).** Provider `samba-ad`, vendor Active Directory, `READ_ONLY`. It binds as `svc-keycloak` (created by Samba AD in its default Users container, outside `OU=MediTrack`, with no delegated right) and searches `OU=MediTrack`. The certificate authority of the directory is trusted through `/opt/keycloak/conf/truststores`. A disabled account in AD (a patient who has not verified the email) cannot sign in: the search filter (`customUserSearchFilter`) leaves out the accounts with the flag `ACCOUNTDISABLE` of `userAccountControl`, so Keycloak never copies such an account. Without the filter, a patient who tried to sign in before verifying was copied as disabled and stayed locked out after opening the link, because Keycloak does not read that flag again (found by the end-to-end test of MED-350).

| Token claim | Comes from |
| --- | --- |
| `sub` | `objectGUID` of the person in the directory. Keycloak gives a person a new id on every start (its database is in memory), so the services, which store who did what by `sub`, read the id of the directory, which never changes. The ID token keeps the id of Keycloak, which only Keycloak reads |
| `preferred_username` | `sAMAccountName` |
| `roles` | Groups of the user in `OU=Groups,OU=MediTrack` (flat list, for example `["ORIGINATING_PHYSICIAN"]`) |
| `facility_id` | `department` |
| `patient_id` | `employeeNumber` (patients only) |
| `name` | Given name and surname of the person, shown in the menu of the clients |
| `aud` | `meditrack-api`, required by the four services |

**Clients.**

| Client | Type | Flow | Token lifetime |
| --- | --- | --- | --- |
| `meditrack-web` | Public | Authorization code + PKCE S256 | 15 minutes |
| `meditrack-desktop` | Public | Password grant from the form of the app | 15 minutes |
| `meditrack-android` | Public | Password grant from the form of the app | 15 minutes |
| `meditrack-n8n` | Confidential | `client_credentials`, scopes `notifications:create`, `notifications:escalate`, `facilities:read`, `sub=service:n8n` | 5 minutes |

The public clients cannot keep a secret. The web client uses PKCE and never receives the password grant. The desktop and Android apps are the exception (owner decision of 2026-12-27): the person signs in on the form of the app, which sends the username and the password to Keycloak once (`grant_type=password`) and never stores them. Only `meditrack-desktop` and `meditrack-android` have the grant, and they have no other flow. OAuth 2.1 removes this grant; it is kept here because both apps are first-party clients of the same system, Keycloak still checks the password against the directory, and the realm locks an account after 5 failed attempts (`bruteForceProtected`).

**Sign-in page.** The realm uses the login theme `meditrack` (`loginTheme`). It extends the base theme `keycloak` and changes only the style and some texts, so the pages and their security stay those of Keycloak: the page looks like the sign-in screen of the web client (brand panel, card, colours) and speaks English or Spanish. The clients pass the language chosen by the person (`ui_locales`). The folder is mounted read-only in `/opt/keycloak/themes/meditrack`.

**Brute-force protection.** After 5 wrong passwords the account waits 1 minute, then longer, up to 15 minutes. The password rules themselves stay in the directory.

**No secret in Git.** The realm file holds placeholders that Keycloak fills from environment variables when it imports it:

| Placeholder | Value |
| --- | --- |
| `${KC_LDAP_BIND_PASSWORD}` | Password of `svc-keycloak`, generated by Samba AD in its volume |
| `${KC_N8N_CLIENT_SECRET}` | Secret of `meditrack-n8n` |
| `${KC_LDAP_URL:ldaps://samba-ad:636}` | Address of the directory (default shown) |
| `${KC_LDAP_BASE_DN:DC=meditrack,DC=local}` | Base of the domain (default shown) |
| `${KC_WEB_URL:http://localhost:5173}` | Address of the web client (default shown) |

The import runs only when the realm does not exist yet. Keycloak keeps nothing that is not in this file or in the directory, so its database is in memory and every start imports the file again with the current secrets.

## Local environment

```bash
# From the repository root, with Git Bash
bash deploy/keycloak/start-local.sh
bash deploy/keycloak/verify-realm.sh
```

`start-local.sh` starts `samba-ad`, copies the certificate of the directory and reads the password of `svc-keycloak`, then starts `postgres-keycloak` and `keycloak` (profile `keycloak` of [deploy/compose](../compose/compose.yml)). The database password, the administrator password and the n8n secret are new on every start; the last two are written to `build/keycloak/` (ignored by Git, readable only by you). The first start takes about two minutes.

- Realm: `http://localhost:8180/realms/meditrack`
- Administration console: `http://localhost:8180/admin`, user `admin`, password in `build/keycloak/admin-password`

## Checks

`verify-realm.sh` prints only the claims, never a password or a token:

1. `physician01` signs in like a browser (authorization code + PKCE) and its token has `roles`, `facility_id`, `aud=meditrack-api` and lasts 15 minutes; its `sub` is the `objectGUID` of `physician01` in the directory.
2. `meditrack-n8n` gets a token with `sub=service:n8n` and its three scopes that lasts 5 minutes.
3. A wrong password receives no authorization code.
4. Only when `VERIFY_API_URL` is given (the address of the web client): the token of `physician01` is sent to MS-02 (`/api/v1/facilities`), MS-03 (`/api/v1/referrals`) and MS-06 (`/api/v1/notifications`), and each answers 200.

It ends with `All checks passed`. In the pipeline, [`tests/system/run.sh`](../../tests/system/run.sh) runs it against Keycloak of [deploy/ci](../ci/compose.directory.yml) on port 18180, with check 4 through the web client on port 18080.
