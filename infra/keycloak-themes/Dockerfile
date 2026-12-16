# Keycloak com o tema de login da barbearia dentro da imagem (e não montado: o Dokploy apaga a pasta do código
# a cada deploy, e uma montagem ficaria a apontar para uma pasta apagada)
FROM quay.io/keycloak/keycloak:26.0
COPY barbershop /opt/keycloak/themes/barbershop
