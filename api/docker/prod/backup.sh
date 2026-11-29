#!/usr/bin/env bash
# Un respaldo de cada base al arrancar y luego cada 24 horas; borra los más viejos que BACKUP_RETENTION_DAYS.
set -uo pipefail

DATABASES="nexo_authentication nexo_notification nexo_topic nexo_subscription nexo_content nexo_delivery"

while true; do
  stamp=$(date -u +%Y%m%dT%H%M%SZ)
  for db in $DATABASES; do
    # Primero a un archivo temporal: un volcado cortado nunca queda con nombre de respaldo válido.
    if pg_dump -Fc -d "$db" -f "/backups/.${db}.partial"; then
      mv "/backups/.${db}.partial" "/backups/${db}_${stamp}.dump"
      echo "$(date -u +%FT%TZ) backup ok: ${db}"
    else
      rm -f "/backups/.${db}.partial"
      echo "$(date -u +%FT%TZ) BACKUP FAILED: ${db}" >&2
    fi
  done
  find /backups -name '*.dump' -mtime "+${BACKUP_RETENTION_DAYS:-14}" -delete
  sleep 86400
done
