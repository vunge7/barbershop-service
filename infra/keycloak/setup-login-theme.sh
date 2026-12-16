#!/bin/bash
# Activa o tema de login "barbershop" (infra/keycloak-themes) no realm. O realm importado já o traz;
# correr uma vez num servidor cujo realm foi importado antes do tema existir. É idempotente.
# Uso: docker compose exec keycloak bash /opt/keycloak/data/import/setup-login-theme.sh
set -euo pipefail

KCADM=/opt/keycloak/bin/kcadm.sh
REALM=barbershop

"$KCADM" config credentials --server http://localhost:8080 --realm master \
  --user "$KC_BOOTSTRAP_ADMIN_USERNAME" --password "$KC_BOOTSTRAP_ADMIN_PASSWORD"

"$KCADM" update "realms/$REALM" -s loginTheme=barbershop
echo "Tema de login barbershop activo no realm $REALM."
