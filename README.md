# Barbershop SaaS — service

Backend of the multi-tenant SaaS that runs a barbershop and beauty salon: professionals, service visits, expenses and
the automatic monthly split of revenue between professionals, partners, expenses and rent. This repository holds the
API (Spring Boot), the infrastructure (PostgreSQL, Keycloak, MinIO, backups) and the production stack on the VPS.

The web app (Next.js, hosted on Vercel) lives in [`barbershop-saas`](https://github.com/vunge7/barbershop-saas).

- Agent instructions and business rules: [`CLAUDE.md`](CLAUDE.md)
- Execution plan: [`docs/MVP-PLAN.md`](docs/MVP-PLAN.md)

## Requirements

Docker (with Compose) and Java 17+. Without local Docker, `scripts/dev-remote.ps1` runs the infrastructure on the
VPS and `scripts/verify-remote.ps1` runs the tests there.

## Getting started

1. **Start the infrastructure** (PostgreSQL, Keycloak, MinIO):
   ```bash
   docker compose up -d postgres keycloak minio
   ```
   Keycloak imports the `barbershop` realm from `infra/keycloak/realm-barbershop.json` on first start
   (admin console: http://localhost:8180, `admin` / `admin`). The realm includes the `barbershop-admin`
   client, a service account the API uses to edit users and roles. If your realm was imported before
   that client existed, create it with:
   ```bash
   docker compose exec keycloak bash /opt/keycloak/data/import/setup-admin-client.sh
   ```
2. **Start the API** (profile `dev`, migrations and test data applied by Flyway):
   ```bash
   ./mvnw spring-boot:run
   ```
   Check http://localhost:8080/actuator/health → `{"status":"UP"}`.
3. **Test users** (password `dev123` for all of them):

   | Tenant | Partner | Partner | Manager | Cashier | Professional |
   | --- | --- | --- | --- | --- | --- |
   | Barbearia Estilo | `socio1.a` | `socio2.a` | `gerente.a` | `caixa.a` | `barbeiro.a` |
   | Salão Beleza Kianda | `socio1.b` | `socio2.b` | `gerente.b` | `caixa.b` | `cabeleireira.b` |

4. **Run the tests** (Docker must be running for Testcontainers):
   ```bash
   ./mvnw verify
   ```

To call the API from the command line during development, get a token with the password grant
(enabled on the `barbershop-web` client for development only):

```bash
curl -s -d grant_type=password -d client_id=barbershop-web -d username=gerente.a -d password=dev123 \
  http://localhost:8180/realms/barbershop/protocol/openid-connect/token
```

## Running the whole stack in Docker

```bash
cp .env.example .env        # optional: without .env the development defaults apply
docker compose up -d --build
```

| Service | URL | Notes |
| --- | --- | --- |
| `api` | http://localhost:8080 | Spring Boot; profile `dev` loads the test tenants (set `SPRING_PROFILES_ACTIVE=prod` to start empty) |
| `keycloak` | http://localhost:8180 | Realm `barbershop` imported on first start |
| `minio` | http://localhost:9001 | Console; receipts in bucket `barbershop` |
| `postgres` | localhost:5432 | |
| `backup` | — | Daily `pg_dump` into `./backups` |

The browser reaches Keycloak and MinIO through their public URLs (`KEYCLOAK_PUBLIC_URL`, `STORAGE_PUBLIC_URL`), while
the API uses the internal Docker network; tokens keep the public issuer. `APP_URL` is the web app's URL: if it
changes, add the new redirect URI to the `barbershop-web` client in Keycloak (`infra/keycloak/setup-web-client.sh`).

### Production on a VPS with Dokploy

`docker-compose.prod.yml` puts the stack behind Dokploy's Traefik (HTTPS with Let's Encrypt) and publishes no
host ports. This stack runs only `postgres`, `api` and `backup`; only `api` (`API_HOST`) is routed. The web app on Vercel
calls the API at `https://API_HOST` from its server (the browser never calls the API) and signs users in at
`https://AUTH_HOST`; `APP_URL` is the Vercel production URL.

Keycloak and MinIO are **shared services**, not part of this stack: they run in Dokploy's **Infra** project as two
Compose apps with a raw compose (no repository), so other apps can use them too and a release of this API does not
restart them. Each app gets its own Keycloak realm (here `barbershop`) and its own MinIO bucket (here `barbershop`).

| Infra app | Reached by the API at (`dokploy-network`) | Public host | Environment |
| --- | --- | --- | --- |
| Keycloak | `http://infra-keycloak:8080` | `AUTH_HOST` | `KEYCLOAK_ADMIN`, `KEYCLOAK_ADMIN_PASSWORD`, `KEYCLOAK_PUBLIC_URL`, `AUTH_HOST` |
| MinIO (S3 API only) | `http://infra-minio:9000` | `FILES_HOST` | `MINIO_ROOT_USER`, `MINIO_ROOT_PASSWORD`, `FILES_HOST` |

Their data is still in the volumes first created by this stack (`barbershop-vdnha9_kcdata`, `barbershop-vdnha9_miniodata`,
declared `external` in the Infra composes). The Keycloak image is built from an inline Dockerfile that clones this
repository and copies `infra/keycloak-themes/barbershop`. In `docker-compose.prod.yml` the `keycloak` and `minio` services
sit in the never-enabled `embedded` profile; the local `docker-compose.yml` still runs everything.

This stack is a Dokploy **Compose** app that deploys `main` from GitHub on every push. To release, merge into `main`
and push; follow the build in the app's **Deployments** tab.

| Dokploy field | Value |
| --- | --- |
| App Name | `barbershop-vdnha9` (Dokploy adds the suffix; it is the Compose project name, so the volumes are `barbershop-vdnha9_pgdata`, ...) |
| Provider / branch | Git, `https://github.com/vunge7/barbershop-service.git`, `main`, Autodeploy on; a GitHub push webhook calls the URL shown in the Deployments tab |
| Compose Path | `./docker-compose.yml` |
| Advanced → Command | `compose -p barbershop-vdnha9 --env-file .env -f ./docker-compose.yml -f ./docker-compose.prod.yml up -d --build --remove-orphans` |
| Environment | the production `.env` (strong passwords, `https://` URLs, `*_HOST` names) plus `BACKUP_DIR=../files/backups` |
| Domains / Isolated Deployments | none / off: routing comes from the labels in `docker-compose.prod.yml` |

Dokploy clones the repository into `/etc/dokploy/compose/barbershop-vdnha9/code` and wipes that folder on every deploy, so
anything that must persist lives in named volumes or in `../files`.

The Keycloak setup scripts in `infra/keycloak` are not mounted into the shared Keycloak. To run one (for example on a
fresh realm), copy it into the container and run it there:

```bash
KC=$(docker ps -q --filter name=infra-keycloak)
# point the barbershop-web client at APP_URL (first start on empty volumes, or when the web app's URL changes)
docker cp infra/keycloak/setup-web-client.sh $KC:/tmp/ && docker exec -e APP_URL=https://<web app> $KC bash /tmp/setup-web-client.sh
# first start on empty volumes only: align the admin client secret
docker cp infra/keycloak/setup-admin-client.sh $KC:/tmp/ && docker exec -e KEYCLOAK_ADMIN_CLIENT_SECRET=<secret> $KC bash /tmp/setup-admin-client.sh
# once, on a realm imported before the login theme existed: switch it to the barbershop theme
docker cp infra/keycloak/setup-login-theme.sh $KC:/tmp/ && docker exec $KC bash /tmp/setup-login-theme.sh
```

The Keycloak login pages use the `barbershop` theme (`infra/keycloak-themes`): it extends `keycloak.v2` and only
changes the CSS (the web app's dark entry screen, brand orange, Plus Jakarta Sans and the two poles) and a few
`pt-AO` texts. It is copied into the shared Keycloak image at build time, so a theme change ships when the Infra
Keycloak app is deployed again (not with a release of this API).

`infra/keycloak/realm-barbershop.json` is imported only by the local stack on a fresh `kcdata` volume. In production,
apply realm changes in the admin console or with the setup scripts.

### Backups

The `backup` service runs `infra/backup/pg-backup.sh` and writes `barbearia-YYYYMMDD-HHMMSS.dump` into `BACKUP_DIR`
(default `./backups`; `/etc/dokploy/compose/barbershop-vdnha9/files/backups` in production) every day at `BACKUP_TIME` in
`TZ` (default 02:00, Africa/Luanda), keeping `BACKUP_RETENTION_DAYS` days (default 14).

```bash
docker compose run --rm backup once                          # backup now (in production, from the code folder: docker compose -p barbershop-vdnha9 -f docker-compose.yml -f docker-compose.prod.yml run --rm backup once)
docker compose run --rm --entrypoint pg_restore backup \
  --clean --if-exists -d barbearia /backups/<file>.dump       # restore
```

Copy the backups off the server regularly: a backup on the same disk does not survive a disk failure.
