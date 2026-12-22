#!/usr/bin/env bash
# Gera o par de chaves RSA (RS256) usado pelo JWT no docker compose local.
# O par fica em docker/chaves/ (ignorada pelo git) e é só do compose: nunca reaproveita as chaves de src/main/resources.
#
# Uso: bash docker/gerar-chaves.sh [--forcar]
set -euo pipefail
cd "$(dirname "$0")/.."

destino=docker/chaves
if [ -s "$destino/privateKey.pem" ] && [ -s "$destino/publicKey.pem" ] && [ "${1:-}" != "--forcar" ]; then
  echo "As chaves já existem em $destino. Use --forcar para gerar outro par."
  exit 0
fi

mkdir -p "$destino"
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out "$destino/privateKey.pem" 2> /dev/null
openssl rsa -in "$destino/privateKey.pem" -pubout -out "$destino/publicKey.pem" 2> /dev/null
# O contêiner roda com outro usuário e precisa ler os arquivos montados; o par é descartável e só vale localmente.
chmod 644 "$destino/privateKey.pem" "$destino/publicKey.pem"
echo "Chaves geradas em $destino (privateKey.pem e publicKey.pem)."
