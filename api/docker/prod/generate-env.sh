#!/usr/bin/env bash
# Crea .env a partir de .env.example con secretos aleatorios. No pisa un .env existente.
# Uso: ./generate-env.sh nexo.midominio.com admin@midominio.com
set -euo pipefail
cd "$(dirname "$0")"

if [[ $# -ne 2 ]]; then
  echo "uso: $0 <dominio> <email del administrador>" >&2
  exit 1
fi
if [[ -e .env ]]; then
  echo ".env ya existe; no lo toco" >&2
  exit 1
fi

domain=$1
admin_email=$2
secret() { openssl rand -hex 24; }

cp .env.example .env
chmod 600 .env
put() { sed -i "s|^$1=.*|$1=$2|" .env; }

put SITE_ADDRESS "$domain"
put PUBLIC_URL "https://$domain"
put POSTGRES_PASSWORD "$(secret)"
put REDIS_PASSWORD "$(secret)"
put MONITORING_PASSWORD "$(secret)"
put COLLECTOR_SERVICE_CLIENT_SECRET "$(secret)"
put CONTENT_SERVICE_CLIENT_SECRET "$(secret)"
put DELIVERY_SERVICE_CLIENT_SECRET "$(secret)"
put KAFKA_CLUSTER_ID "$(openssl rand -base64 16 | tr '+/' '-_' | tr -d '=')"
# PKCS#8 explícito: según la versión, openssl genpkey escribe la clave en DER como PKCS#1.
jwt_key() {
  openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:3072 2>/dev/null \
    | openssl pkcs8 -topk8 -nocrypt -outform DER | base64 | tr -d '\n'
}
put JWT_PRIVATE_KEY "$(jwt_key)"
put ADMIN_EMAIL "$admin_email"
put EMAIL_FROM "$admin_email"
put ADMIN_PASSWORD "Nx-$(openssl rand -hex 12)-7!"

echo "Listo: completá MAIL_USERNAME, MAIL_PASSWORD y EMAIL_FROM en .env. La contraseña inicial del"
echo "administrador está en ADMIN_PASSWORD, dentro de ese archivo."
