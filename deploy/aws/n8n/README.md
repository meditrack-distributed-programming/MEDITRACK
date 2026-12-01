# n8n on AWS

n8n runs on its **own EC2 host** (`meditrack-<env>-n8n-app`), separate from the host of MS-01 and
MS-06. The host is created by the Terraform module `automation-host`; this folder holds what runs
on it.

```text
app host (MS-01, MS-06)                       n8n host
  MS-01 ──outbox, port 5678 ───────────────▶  n8n ──Gmail API (443)──▶ patient
  MS-01 ◀──service token, 8081 ─────────────  n8n
  MS-06 ◀──create notice, 8086 ─────────────  n8n
```

Only the security groups of the two hosts can use those ports. Neither host has SSH or a public
address in a rule; the n8n editor is not published.

| File | Role |
| --- | --- |
| `docker-compose.yml` | The n8n container, its volume `n8n-data` and the addresses of MS-01 and MS-06 |
| `deploy-n8n.sh` | Run by the pipeline through Systems Manager: reads the shared secrets, loads credentials and workflows, starts n8n |

## Secrets

The webhook token and the secret of the n8n client are created once, by `deploy-n8n.sh`, in the
Secrets Manager secret `meditrack-<env>/automation`. `deploy.sh` (application host) reads the same
secret and gives them to MS-01, so both sides always agree. Nothing is stored in Git.

The Google credential is not automated: it is an OAuth sign-in of a person.

## First deployment of an environment

1. Apply the Terraform of the environment (creates the n8n host and the `n8n` repository in ECR).
2. In the GitHub environment add the variable `ALERT_EMAIL` (receives the automation warnings).
3. Run the pipeline. n8n starts, but the workflows wait: the Google credential does not exist yet.
4. Open the editor through a Session Manager tunnel (needs the AWS CLI and its Session Manager
   plugin), then browse to `http://localhost:5678`:

   ```bash
   aws ssm start-session --target <n8n instance id> \
     --document-name AWS-StartPortForwardingSession \
     --parameters portNumber=5678,localPortNumber=5678
   ```

5. Create the owner account, then a **Gmail OAuth2 API** credential named exactly
   `MediTrack Gmail API` (the same steps as in `automation/n8n/README.md`).
6. Run the deployment again (re-run the `deploy` job). The workflows are loaded and published.

Later deployments update n8n and the workflows without any manual step; the Google authorization
expires after about 7 days while the Google app is in testing.
