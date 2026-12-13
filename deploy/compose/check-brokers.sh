#!/usr/bin/env bash
# Sends one message through each broker of the local environment and reads it back:
#   Kafka     a referral event on meditrack.referrals.v1, read again with its key
#   RabbitMQ  a job on the work queue, a job that goes through the 10 s retry queue and comes
#             back to the work queue, and a job on the dead-letter queue
# Then it asks OpenSearch for its health. It prints OK or FAIL for each check and stops at the
# first failure. The messages carry no patient data.
#
# Usage, from the repository root, with the brokers started (docker compose -f deploy/compose/compose.yml up -d --wait):
#   RABBITMQ_PASSWORD=<the one you used to start them> bash deploy/compose/check-brokers.sh
# COMPOSE_PROJECT=<name> checks another Compose project (default: meditrack).
set -euo pipefail
export MSYS_NO_PATHCONV=1 # Git Bash on Windows would rewrite the paths given to docker

readonly PROJECT="${COMPOSE_PROJECT:-meditrack}"
readonly RABBIT_USER="${RABBITMQ_USER:-meditrack}"
readonly RABBIT_PASSWORD="${RABBITMQ_PASSWORD:?export RABBITMQ_PASSWORD, the password the broker was started with}"
readonly API="http://localhost:${RABBITMQ_MANAGEMENT_PORT:-15672}/api"
readonly EXCHANGE=meditrack.referrals.delivery
STAMP="check-$(date +%s)"
readonly STAMP

compose() { docker compose -p "$PROJECT" -f deploy/compose/compose.yml "$@"; }
rabbit() { curl -fsS -u "$RABBIT_USER:$RABBIT_PASSWORD" -H 'content-type: application/json' "$@"; }
pass() { echo "OK    $1"; }
fail() { echo "FAIL  $1"; exit 1; }

publish() { # <routing key> <payload>: the answer says whether a queue received it
    grep -q '"routed":true' <<<"$(rabbit -X POST "$API/exchanges/meditrack/$EXCHANGE/publish" \
        -d "{\"properties\":{},\"routing_key\":\"$1\",\"payload\":\"$2\",\"payload_encoding\":\"string\"}")"
}
take() { # <queue>: the next message of the queue, removed
    rabbit -X POST "$API/queues/meditrack/$1/get" -d '{"count":1,"ackmode":"ack_requeue_false","encoding":"auto"}'
}

# --- Kafka. The producer reads "key|value" lines: the referral id is the key
printf 'referral-%s|{"event":"ReferralSubmitted","check":"%s"}\n' "$STAMP" "$STAMP" |
    compose exec -T kafka /opt/kafka/bin/kafka-console-producer.sh --bootstrap-server localhost:19092 \
        --topic meditrack.referrals.v1 --property parse.key=true --property key.separator='|' >/dev/null
kafka_read="$(compose exec -T kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:19092 \
    --topic meditrack.referrals.v1 --from-beginning --timeout-ms 15000 --property print.key=true 2>/dev/null || true)"
grep -q "referral-$STAMP" <<<"$kafka_read" && pass "Kafka: the event of referral-$STAMP was published and read again with its key" ||
    fail "Kafka: the event was not read back"

# --- RabbitMQ
publish deliver "work-$STAMP" || fail "RabbitMQ: the job was not routed to the work queue"
grep -q "work-$STAMP" <<<"$(take meditrack.referrals.delivery.work)" && pass "RabbitMQ: a job reached the work queue" ||
    fail "RabbitMQ: the job is not in the work queue"

publish retry.10s "retry-$STAMP" || fail "RabbitMQ: the job was not routed to the retry queue"
sleep 13
grep -q "retry-$STAMP" <<<"$(take meditrack.referrals.delivery.work)" &&
    pass "RabbitMQ: after 10 s in the retry queue the job came back to the work queue" ||
    fail "RabbitMQ: the job did not come back from the retry queue"

publish dead "dead-$STAMP" || fail "RabbitMQ: the job was not routed to the dead-letter queue"
grep -q "dead-$STAMP" <<<"$(take meditrack.referrals.delivery.dlq)" && pass "RabbitMQ: a job reached the dead-letter queue" ||
    fail "RabbitMQ: the job is not in the dead-letter queue"

# --- OpenSearch
if opensearch="$(curl -fsS "http://localhost:${OPENSEARCH_PORT:-9200}/_cluster/health" 2>/dev/null)"; then
    pass "OpenSearch: $(grep -o '"status":"[a-z]*"' <<<"$opensearch")"
else
    echo "SKIP  OpenSearch is not running in this project"
fi
echo "All the checks passed"
