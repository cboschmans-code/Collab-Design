#!/bin/sh
# Sentinel rewrites its configuration, so it is generated inside the container.
cat > /tmp/sentinel.conf <<EOF
port 26379
sentinel resolve-hostnames yes
sentinel announce-hostnames yes
sentinel monitor $REDIS_MASTER redis 6379 1
sentinel auth-pass $REDIS_MASTER $REDIS_PASSWORD
EOF
exec redis-server /tmp/sentinel.conf --sentinel
