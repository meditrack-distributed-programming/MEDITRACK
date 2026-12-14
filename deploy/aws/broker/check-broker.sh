#!/usr/bin/env bash
# Sends one message through each broker of the broker host and reads it back:
#   Kafka     a referral event on meditrack.referrals.v1, read again with its key
#   RabbitMQ  a job on the work queue, a job that goes through the 10 s retry queue and comes
#             back to the work queue, and a job on the dead-letter queue
# Then it asks OpenSearch for its health. It prints OK or FAIL for each check and stops at the
# first failure. The messages carry no patient data.
#
# Run it on the broker host (aws ssm start-session), as root:
#   bash /opt/meditrack/check-broker.sh <qa|prod> [region]
# The RabbitMQ password is read from Secrets Manager, kept in memory and never printed.
# COMPOSE_PROJECT and RABBITMQ_PASSWORD (with RABBITMQ_USER) let it check another Compose project.
set -euo pipefail

readonly ENVIRONMENT="${1:?usage: check-broker.sh <qa|prod> [region]}"
export AWS_DEFAULT_REGION="${2:-us-east-1}"
readonly PROJECT="${COMPOSE_PROJECT:-meditrack-broker}"
readonly API="http://localhost:${RABBITMQ_MANAGEMENT_PORT:-15672}/api"
readonly EXCHANGE=meditrack.referrals.delivery
STAMP="check-$(date +%s)"
readonly STAMP

pass() { echo "OK    $1"; }
fail() { echo "FAIL  $1"; exit 1; }
container() { docker ps -q --filter "label=com.docker.compose.project=$PROJECT" --filter "label=com.docker.compose.service=$1" | sed -n 1p; }

kafka="$(container kafka)"
rabbitmq="$(container rabbitmq)"
[[ -n "$kafka" && -n "$rabbitmq" ]] || fail "the brokers of the project $PROJECT are not running"

if [[ -z "${RABBITMQ_PASSWORD:-}" ]]; then
    secret="$(aws secretsmanager get-secret-value --secret-id "meditrack-$ENVIRONMENT/broker" \
        --query SecretString --output text)"
    RABBITMQ_USER="$(python3 -c 'import json,sys; print(json.load(sys.stdin)["username"])' <<<"$secret")"
    RABBITMQ_PASSWORD="$(python3 -c 'import json,sys; print(json.load(sys.stdin)["password"])' <<<"$secret")"
    unset secret
fi

# The login goes to curl through its standard input, so it is not in the process list
rabbit() { printf 'user = "%s:%s"\n' "${RABBITMQ_USER:-meditrack}" "$RABBITMQ_PASSWORD" |
    curl -fsS -K - -H 'content-type: application/json' "$@"; }
publish() { # <routing key> <payload>: the answer says whether a queue received it
    grep -q '"routed":true' <<<"$(rabbit -X POST "$API/exchanges/meditrack/$EXCHANGE/publish" \
        -d "{\"properties\":{},\"routing_key\":\"$1\",\"payload\":\"$2\",\"payload_encoding\":\"string\"}")"
}
take() { # <queue>: the next message of the queue, removed
    rabbit -X POST "$API/queues/meditrack/$1/get" -d '{"count":1,"ackmode":"ack_requeue_false","encoding":"auto"}'
}

# --- Kafka. The producer reads "key|value" lines: the referral id is the key
printf 'referral-%s|{"event":"ReferralSubmitted","check":"%s"}\n' "$STAMP" "$STAMP" |
    docker exec -i "$kafka" /opt/kafka/bin/kafka-console-producer.sh --bootstrap-server localhost:19092 \
        --topic meditrack.referrals.v1 --property parse.key=true --property key.separator='|' >/dev/null
kafka_read="$(docker exec "$kafka" /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:19092 \
    --topic meditrack.referrals.v1 --from-beginning --timeout-ms 15000 --property print.key=true 2>/dev/null || true)"
if grep -q "referral-$STAMP" <<<"$kafka_read"; then
    pass "Kafka: the event of referral-$STAMP was published and read again with its key"
else
    fail "Kafka: the event was not read back"
fi

# --- RabbitMQ
publish deliver "work-$STAMP" || fail "RabbitMQ: the job was not routed to the work queue"
if grep -q "work-$STAMP" <<<"$(take meditrack.referrals.delivery.work)"; then
    pass "RabbitMQ: a job reached the work queue"
else
    fail "RabbitMQ: the job is not in the work queue"
fi

publish retry.10s "retry-$STAMP" || fail "RabbitMQ: the job was not routed to the retry queue"
sleep 13
if grep -q "retry-$STAMP" <<<"$(take meditrack.referrals.delivery.work)"; then
    pass "RabbitMQ: after 10 s in the retry queue the job came back to the work queue"
else
    fail "RabbitMQ: the job did not come back from the retry queue"
fi

publish dead "dead-$STAMP" || fail "RabbitMQ: the job was not routed to the dead-letter queue"
if grep -q "dead-$STAMP" <<<"$(take meditrack.referrals.delivery.dlq)"; then
    pass "RabbitMQ: a job reached the dead-letter queue"
else
    fail "RabbitMQ: the job is not in the dead-letter queue"
fi

# --- OpenSearch
opensearch="$(curl -fsS "http://localhost:${OPENSEARCH_PORT:-9200}/_cluster/health")" || fail "OpenSearch does not answer"
pass "OpenSearch: $(grep -o '"status":"[a-z]*"' <<<"$opensearch")"
echo "All the checks passed"
