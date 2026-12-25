#!/bin/sh
# Topics from the shared contracts doc, with one replica because there is one broker.
set -e
create() {
  /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka:9092 --create --if-not-exists \
    --topic "$1" --partitions "$2" --config retention.ms="$3"
}
days() { echo $(($1 * 86400000)); }

for topic in messages:12 canvas:12 assets:6 workspaces:3 notifications:6 jobs-results:6; do
  name="collab.${topic%%:*}.v1"
  create "$name" "${topic##*:}" "$(days 14)"
  create "$name.dlt" "${topic##*:}" "$(days 30)"
done
