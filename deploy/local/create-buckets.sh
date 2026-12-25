#!/bin/sh
# Three of the four buckets: collab-snapshots is not used (snapshots stay in PostgreSQL).
set -e
for bucket in collab-uploads collab-thumbnails collab-exports; do
  echo "s3.bucket.create -name $bucket" | weed shell -master=storage:9333 -filer=storage:8888 || true
done
echo "s3.bucket.list" | weed shell -master=storage:9333 -filer=storage:8888 | tee /tmp/buckets
for bucket in collab-uploads collab-thumbnails collab-exports; do grep -q "$bucket" /tmp/buckets; done
