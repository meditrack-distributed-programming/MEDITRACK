# Docker Compose

Compose files for the local environment.

| Service | Purpose | Address on this computer |
| --- | --- | --- |
| `samba-ad` | Active Directory compatible domain controller | `ldaps://localhost:636` |
| `postgres-ms01` | PostgreSQL database of MS-01 | `localhost:5433` |
| `dynamodb-local` | DynamoDB database of MS-06, in memory | `http://localhost:8000` |

## Commands

Run them from the repository root. The database needs a local password, which you choose and
export before the first start. Port 5433 avoids a PostgreSQL installed on the computer.

```bash
export MS01_DB_PASSWORD='choose-a-local-password'

# Build and start, and wait until the services are healthy
docker compose -f deploy/compose/docker-compose.yml up -d --build --wait

# State and logs
docker compose -f deploy/compose/docker-compose.yml ps
docker compose -f deploy/compose/docker-compose.yml logs samba-ad

# Stop, keeping the data
docker compose -f deploy/compose/docker-compose.yml down

# Stop and delete the data: the next start creates a new domain and new passwords
docker compose -f deploy/compose/docker-compose.yml down -v
```

No `.env` file is needed. To change a default, copy `.env.example` to `.env`. The password of the database is set when its volume is created; to change it, delete the volume.
