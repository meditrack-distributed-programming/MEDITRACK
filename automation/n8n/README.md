# n8n workflows

n8n sends the emails of the patient registration (US-13). It receives the events of the MS-01 outbox
and uses MS-06 for the welcome notice.

It also turns the referral events of MS-03 (US-44) and the deadline alerts of MS-05 (US-66) into
notices for the physician who sent the referral. n8n is the hub: MS-03 and MS-05 do not know MS-06,
and MS-06 does not know Kafka.

```text
patient ──register──▶ MS-01 ──PatientRegistered──▶ n8n ──▶ verification email (Gmail API)
patient ──opens link─▶ MS-01 ──PatientActivated───▶ n8n ──▶ service token from Keycloak
                                                       ──▶ welcome notice in MS-06
                                                       ──▶ welcome email (Gmail API)
```

| File | Content |
| --- | --- |
| `workflows/patient-emails.json` | Webhook, switch by event type, the three HTTP and email steps |
| `workflows/referral-events.json` | Kafka triggers on `meditrack.referrals.v1` and `meditrack.deadlines.v1`, chooses the notice, asks MS-02 for the facility name, puts one delivery job in RabbitMQ |
| `workflows/referral-delivery.json` | RabbitMQ trigger on the work queue, service token, notice in MS-06, retry queues and dead-letter queue |
| `workflows/automation-errors.json` | Emails the owner when a step of the other workflows fails |
| `run-local.sh` | Loads the workflows into n8n and runs the whole flow on this computer |
| `tests/referral-events.test.mjs` | Unit tests of the code of `referral-events`, read from the exported file: `node --test "automation/n8n/tests/*.test.mjs"` |

## Referral notices (US-44)

```text
MS-03 ──outbox──▶ Kafka meditrack.referrals.v1 ──▶ referral-events ──▶ RabbitMQ work queue
MS-05 ──outbox──▶ Kafka meditrack.deadlines.v1 ──┘   │ token (Keycloak)
                                                     │ facility name (MS-02)
RabbitMQ work queue ──▶ referral-delivery ──▶ token (Keycloak) ──▶ POST /internal/v1/notices (MS-06)
                              │ failure
                              ▼
                 retry.10s ─▶ retry.30s ─▶ retry.90s ─▶ dlq
```

| Event | Notice |
| --- | --- |
| `ReferralReceived` | `REFERRAL_RECEIVED` |
| `ReferralAccepted` | `REFERRAL_ACCEPTED` |
| `ReferralReturned` | `REFERRAL_RETURNED` |
| `ReferralClosed` | `REFERRAL_CLOSED` |
| `ReceiptOverdue` (MS-03, only where MS-05 does not run) | `RECEIPT_OVERDUE` |
| `DeadlineExceeded` with stage `SUBMITTED` (MS-05: not received in time) | `RECEIPT_OVERDUE` |
| `DeadlineExceeded` with stage `RECEIVED` (MS-05: received, not accepted or returned in time) | `REVIEW_OVERDUE` |
| `ReferralSubmitted`, `ReferralResubmitted` | none: the physician did them |

- The notice goes to `physician_subject`. It never copies the summary or the return reason.
- The overdue notices go to the physician, the one person the event names: they can follow it up or,
  when no answer comes in time, send the patient elsewhere. The coordinators of the destination, who
  have to act, are not looked up here (n8n gets no access to the people of the directory): they see
  the overdue referrals of their facility in MS-05 and get them live over MQTT.
- Where MS-05 runs, MS-03 does not raise `ReceiptOverdue` (`RECEIPT_OVERDUE_ENABLED=false`), so the
  physician gets each warning once.
- The end-to-end tests of the pipeline load `referral-events` and `referral-delivery` into a new n8n
  (`tests/system/run.sh`, `deploy/ci/compose.notices.yml`) and walk the whole path with a deadline of
  one minute: referral sent, not received in time, one notice in the inbox of the physician and the
  alert in the audit trail (`clients/web/e2e/deadline-flow.spec.ts`).
- The job follows `services/ms03-referrals/events/delivery-job.schema.json`. MS-06 receives the
  `Idempotency-Key` `event_id:recipient_id:notice_type`, so a repeated event or job creates one notice.
- Kafka: consumer groups `meditrack-n8n-notices` (referral events) and `meditrack-n8n-deadlines`
  (alerts of MS-05); the offset moves on only when the job is in RabbitMQ.
  The facility name is optional: if MS-01 or MS-02 do not answer, the text uses the facility id.
- RabbitMQ: the job is confirmed only when the notice exists in MS-06 or the job is safely in a retry
  queue. After the fourth failure it stays in `meditrack.referrals.delivery.dlq`.

The exported files hold no secrets: they only name the credentials.

## First setup

Needed once. Run the commands from the repository root.

1. Start n8n. `MEDITRACK_MAIL_FROM` is the address that receives the warnings of the error workflow.
   n8n also starts Kafka and RabbitMQ; RabbitMQ keeps the password of its first start.

   ```bash
   export MEDITRACK_MAIL_FROM='you@gmail.com'
   export RABBITMQ_PASSWORD="$(openssl rand -hex 16)"   # keep it: run-local.sh needs the same one
   docker compose -f deploy/compose/compose.yml up -d --wait n8n
   ```

2. Open <http://localhost:5678> and create the owner account.
3. In the [Google Cloud console](https://console.cloud.google.com/): create a project, enable the
   **Gmail API**, configure the OAuth consent screen (external, in testing, with your address as test
   user) and create an OAuth client of type **Web application** with this redirect URI:

   ```text
   http://localhost:5678/rest/oauth2-credential/callback
   ```

4. In n8n create a **Gmail OAuth2 API** credential named exactly `MediTrack Gmail API`, paste the
   client ID and secret, and sign in with Google.

The email is sent through the Gmail API (HTTPS, port 443), so it also works on networks or security
software that block the SMTP ports.

## Run the flow

```bash
export RABBITMQ_PASSWORD='<the password RabbitMQ was started with>'
bash automation/n8n/run-local.sh
```

The script creates the other four credentials (two with new random secrets), imports and publishes
the workflows (MS-05 is not started here, so MS-03 keeps its own overdue detector), starts Samba AD, DynamoDB Local, Keycloak (with the same n8n client secret), the
temporary databases, MS-06, MS-01, MS-02 and MS-03, and shows the events until `Ctrl+C`.

Since US-58 n8n asks Keycloak for its service token. A n8n container created before that has no
`MEDITRACK_KEYCLOAK_URL`; the script then stops and asks you to create the container again with
`docker compose -f deploy/compose/compose.yml up -d n8n` (the volume `n8n-data` is kept; export
`MEDITRACK_MAIL_FROM` first). The registration also creates the profile of the patient in MS-11
(US-63), so its container runs with the token the script gives to MS-01:

```bash
export MS11_INTERNAL_TOKEN="$(openssl rand -hex 32)"
docker compose -f deploy/compose/compose.yml up -d ms11
```

In a second terminal, register a patient with an address you own and a new identity card of 10
digits:

```bash
curl -s http://localhost:8081/api/v1/auth/register -H 'Content-Type: application/json' \
  -d '{"username":"<new user name>","password":"<patient password>","email":"you+patient1@gmail.com",
       "given_name":"Ana","family_name":"Torres","national_id":"<10 digits>","birth_date":"1990-03-14",
       "sex":"FEMALE","home_facility_id":"center-a"}'
```

Open the email **on the same computer** (the link points to `localhost`) and press the link once.

## Credentials

| Name in n8n | Type | Used for | Created by |
| --- | --- | --- | --- |
| `MediTrack Gmail API` | Gmail OAuth2 | Sending the emails | The owner, in n8n |
| `MediTrack webhook token` | Header auth, `X-MediTrack-Webhook-Token` | Only MS-01 can call the webhook | `run-local.sh` |
| `MediTrack n8n client` | Basic auth, user `meditrack-n8n` | Service token of Keycloak, client `meditrack-n8n` (scopes `notifications:create`, `notifications:escalate` and `facilities:read`, `sub=service:n8n`) | `run-local.sh` |
| `MediTrack Kafka` | Kafka, broker `kafka:19092` | Reading the referral events | `run-local.sh` |
| `MediTrack RabbitMQ` | RabbitMQ, vhost `meditrack` | The delivery jobs | `run-local.sh` |

To import by hand instead: import the JSON files in the editor, select the credential in each step
that asks for one, choose the error workflow in the settings of the other workflows, and publish
them. n8n and MS-01 must share the same webhook token, and n8n and Keycloak the same client secret.

## Settings of n8n (Docker Compose)

| Variable | Default | Meaning |
| --- | --- | --- |
| `MEDITRACK_MAIL_FROM` | empty | Receives the error warnings |
| `MEDITRACK_KEYCLOAK_URL` | `http://keycloak:8080` | Keycloak inside Compose, for the service token |
| `MEDITRACK_MS06_URL` | `http://host.docker.internal:8086` | MS-06 as seen from the container |
| `MEDITRACK_MS02_URL` | `http://host.docker.internal:8082` | MS-02 as seen from the container |
| `N8N_PORT` | `5678` | Port of the editor, on this computer only |

n8n keeps its account, its encryption key and the encrypted credentials in the volume `n8n-data`. No
`.env` file is used.

## Reliability and limits

- Each HTTP and email step retries three times, two seconds apart; the calls time out after 5 s.
- The webhook answers after the last step. If a step fails, MS-01 keeps the event in its outbox and
  sends it again with a growing delay.
- MS-06 receives the `Idempotency-Key` `welcome:<account_id>`, so a repeated event creates only one
  notice.
- **MS-01 must wait longer than the slowest run.** Set `MEDITRACK_OUTBOX_WEBHOOK_READ_TIMEOUT=90s`
  (the script does). With 20 s, a slow first run made MS-01 resend the event and the welcome email
  arrived three times.
- Delivery is at least once: an email can still be repeated if a run fails after sending it.
- The execution history of n8n holds the data of each event, including the address and the link
  (valid once, for 24 hours). Keep the editor private.
- While the Google app is in testing, its authorization expires after about 7 days: sign in again in
  the credential.

## On AWS

QA and production run n8n on its own host. See `deploy/aws/n8n/README.md`.
