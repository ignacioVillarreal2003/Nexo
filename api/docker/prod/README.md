# Nexo en producción (un servidor)

`compose.yml` levanta todo: infraestructura, las ocho APIs, la web con TLS y los respaldos. Es independiente del
entorno de desarrollo (`api/docker/docker-compose.*.yml`), que **no** sirve para producción.

## Requisitos

- Un servidor con Docker y Compose 2.24 o más nuevo, **8 GB de RAM como mínimo** (16 GB recomendados).
- Un dominio que apunte al servidor, con los puertos 80 y 443 abiertos (y ningún otro).

## Primer despliegue

```bash
cd api/docker/prod
./generate-env.sh nexo.midominio.com admin@midominio.com
nano .env                      # MAIL_USERNAME, MAIL_PASSWORD, EMAIL_FROM y, si querés, GEMINI_API_KEY
docker compose up -d --build
docker compose ps              # todo "healthy"
```

Después entrá con `ADMIN_EMAIL` y `ADMIN_PASSWORD`, cambiá la contraseña, poné `ADMIN_SEED_ENABLED=false` y
borrá `ADMIN_PASSWORD` del `.env`; aplicalo con `docker compose up -d`.

Con métricas y alertas: `docker compose --profile monitoring up -d` (Prometheus queda en `127.0.0.1:9090`).

## Qué queda expuesto

Solo la web (80 y 443). PostgreSQL, Redis y Kafka están en una red interna sin salida; las APIs se alcanzan
únicamente por `/<prefijo>/api/*` a través de la web, y `ai-api` ni siquiera así.

## Actualizar

```bash
git pull
docker compose up -d --build
```

## Respaldos

El servicio `backup` guarda un volcado diario de cada base en `BACKUP_DIR` (por defecto `./backups`, 14 días).
**Copialos fuera del servidor** y probá restaurar alguno:

```bash
docker compose exec -T postgres pg_restore -U nexo -d nexo_content --clean --if-exists < backups/nexo_content_FECHA.dump
```

Guardá también una copia segura del `.env`: sin `JWT_PRIVATE_KEY` y las contraseñas no se puede reconstruir.

## Límites conocidos

- **Un solo servidor.** Si se cae, se cae todo. Kafka tiene un nodo y una réplica.
- **Kafka sin autenticación ni TLS.** Aceptable porque solo es alcanzable desde la red interna; con varios
  servidores hay que configurar SASL/TLS.
- **Un único usuario de PostgreSQL** para todas las bases. Lo ideal es uno por servicio.
- **Alertas sin destinatario.** Agregá un `email_configs` en `../observability/alertmanager/alertmanager.yml`.
- **Acceso con Google.** Además de `GOOGLE_CLIENT_ID`, hay que poner el mismo id en
  `app/src/environments/environment.prod.ts` (`googleClientId`) y reconstruir la web.
- Sin política CSP en la web.
