# n8n on AWS

n8n runs on its own private EC2 host (`meditrack-<env>-n8n-app`), created by the Terraform module
`docker-host`; this folder holds what runs on it.

```text
MS-01 (ECS) ──outbox, n8n.meditrack.local:5678──▶ n8n ──Gmail API (443)──▶ patient
n8n ──service token, facility names, notices──▶ internal load balancer ──▶ MS-01, MS-02, MS-06
MS-03 ──Kafka──▶ n8n ──RabbitMQ──▶ n8n ──▶ MS-06          (broker host, broker.meditrack.local)
```

Only the security groups of MS-01 and the bastion reach this host. The editor is not published.
n8n opens the connections to Kafka (9092) and RabbitMQ (5672) on the broker host itself.

| File | Role |
| --- | --- |
| `compose.yml` | The n8n container, its volume `n8n-data` and the address of the services |
| `deploy-n8n.sh` | Run by the pipeline through Systems Manager: reads the secrets, loads credentials and workflows, starts n8n |

## Secrets

`infra/scripts/seed-secrets.sh` creates the webhook token and the secret of the n8n client once, in
`meditrack-<env>/automation`. MS-01 and n8n read the same secret, so both sides always agree.
The user and password of RabbitMQ come from `meditrack-<env>/broker`, the secret the broker host
also reads. Kafka has no password: it is reached only inside the private network.

The Google credential is not automated: it is an OAuth sign-in of a person.

## First deployment of an environment

1. Add the variable `ALERT_EMAIL` to the GitHub environment (receives the automation warnings).
2. Run the pipeline. n8n starts, but the workflows wait: the Google credential does not exist yet.
3. Open the editor through the bastion, then browse to `http://localhost:5678`:

   ```bash
   ssh -L 5678:localhost:5678 -J ec2-user@<bastion public IP> ec2-user@<n8n private IP>
   ```

4. Create the owner account, then a **Gmail OAuth2 API** credential named exactly
   `MediTrack Gmail API` (the same steps as in `automation/n8n/README.md`).
5. Run the deployment again. The workflows are loaded and published.

Later deployments update n8n and the workflows without any manual step; the Google authorization
expires after about 7 days while the Google app is in testing.
