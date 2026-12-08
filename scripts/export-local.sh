#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
umask 077
mkdir -p local-access
docker compose cp bootstrap:/access/client.p12 local-access/client.p12
docker compose cp bootstrap:/access/client.p12.password local-access/client.p12.password
docker compose cp bootstrap:/access/client.key local-access/client.key
docker compose cp bootstrap:/access/keycloak-admin.password local-access/keycloak-admin.password
docker compose cp bootstrap:/pki/client.crt local-access/client.crt
docker compose cp bootstrap:/pki/server-ca.crt local-access/server-ca.crt
chmod 600 local-access/*
printf '%s\n' 'Exported local-access/ (gitignored). Never share this directory. CA private keys stay in the Docker volume.'
