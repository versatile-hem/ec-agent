#!/usr/bin/env bash
# Database backup. Run it nightly from cron:
#   15 2 * * * /home/ubuntu/tamqor/deploy/backup.sh >> /home/ubuntu/tamqor/backup.log 2>&1
# It only ever ADDS files. It never deletes old backups: set an S3 lifecycle rule (expire after 30 days)
# and clear old files in the backup folder yourself now and then.
set -euo pipefail
cd "$(dirname "$0")"
set -a; . ./.env; set +a

DIR="${BACKUP_DIR:-$HOME/tamqor-backups}"
mkdir -p "$DIR"
FILE="$DIR/tamqor-$(date +%Y-%m-%d-%H%M).dump"

docker compose exec -T db pg_dump -U "${DB_USER:-tamqor}" -d "${DB_NAME:-tamqor}" -Fc > "$FILE.partial"
if [ ! -s "$FILE.partial" ]; then
  echo "$(date -Is) backup came out empty, left $FILE.partial for you to look at" >&2
  exit 1
fi
mv "$FILE.partial" "$FILE"
echo "$(date -Is) wrote $FILE ($(du -h "$FILE" | cut -f1))"

if [ -n "${BACKUP_S3_BUCKET:-}" ]; then
  aws s3 cp "$FILE" "s3://${BACKUP_S3_BUCKET}/$(basename "$FILE")" --only-show-errors
  echo "$(date -Is) copied to s3://${BACKUP_S3_BUCKET}/"
fi
