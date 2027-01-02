#!/usr/bin/env bash
# Starts Kafka, RabbitMQ and OpenSearch on the broker host and creates the topic and the queues.
# GitHub Actions runs it through AWS Systems Manager. The passwords of RabbitMQ and of the MS-05
# user are read from Secrets Manager, kept in memory only and never printed. RabbitMQ asks MS-05
# who may read the live alerts (MQTT) through the internal load balancer at <services address>.
# Running it again changes nothing.
#
# Usage: deploy-broker.sh <qa|prod> <region> <ECR registry> <kafka tag> <rabbitmq tag> <opensearch tag>
#        <broker address> <services address>
set -euo pipefail

readonly ENVIRONMENT="$1" REGION="$2"
export REGISTRY="$3" KAFKA_TAG="$4" RABBITMQ_TAG="$5" OPENSEARCH_TAG="$6" BROKER_ADDRESS="$7"
readonly SERVICES_ADDRESS="$8"
export AWS_DEFAULT_REGION="$REGION"
cd "$(dirname "$0")"

say() { printf '\n== %s\n' "$1"; }

say "1/5 Settings of the host and of RabbitMQ"
# OpenSearch maps many files into memory; the default limit of Linux is too low for it
sysctl -q -w vm.max_map_count=262144
echo 'vm.max_map_count = 262144' > /etc/sysctl.d/90-opensearch.conf
# The same MQTT settings as the local environment; MS-05 answers here behind the load balancer
sed -i "s#http://ms05:8085/#http://$SERVICES_ADDRESS/#" rabbitmq-mqtt.conf
grep -q "http://$SERVICES_ADDRESS/internal/v1/mqtt/user" rabbitmq-mqtt.conf

say "2/5 Reading the RabbitMQ user and the MS-05 user"
secret="$(aws secretsmanager get-secret-value --secret-id "meditrack-$ENVIRONMENT/broker" \
    --query SecretString --output text)"
RABBITMQ_USER="$(python3 -c 'import json,sys; print(json.load(sys.stdin)["username"])' <<<"$secret")"
RABBITMQ_PASSWORD="$(python3 -c 'import json,sys; print(json.load(sys.stdin)["password"])' <<<"$secret")"
secret="$(aws secretsmanager get-secret-value --secret-id "meditrack-$ENVIRONMENT/ms05-mqtt" \
    --query SecretString --output text)"
MS05_MQTT_PASSWORD="$(python3 -c 'import json,sys; print(json.load(sys.stdin)["password"])' <<<"$secret")"
export RABBITMQ_USER RABBITMQ_PASSWORD MS05_MQTT_PASSWORD
unset secret

say "3/5 Pulling the images"
aws ecr get-login-password | docker login --username AWS --password-stdin "$REGISTRY" >/dev/null
docker compose pull --quiet

say "4/5 Starting the brokers and OpenSearch"
docker compose up -d --wait --wait-timeout 600 kafka rabbitmq opensearch
docker compose run --rm kafka-init
docker compose run --rm rabbitmq-init

say "5/5 What is running"
for topic in meditrack.referrals.v1 meditrack.deadlines.v1; do
    docker compose exec -T kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:19092 \
        --describe --topic "$topic" | sed -n 1p
done
docker compose exec -T rabbitmq rabbitmqctl -q list_queues -p meditrack name messages
docker compose exec -T rabbitmq rabbitmqctl -q list_user_topic_permissions ms05-mqtt
curl -fsS 'http://localhost:9200/_cluster/health?filter_path=status,number_of_nodes'; echo
docker compose ps --format 'table {{.Service}}\t{{.Status}}'
echo "The brokers of $ENVIRONMENT are running at $BROKER_ADDRESS"
