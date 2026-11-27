#!/usr/bin/env bash
# Detecta cambios que rompen a los consumidores comparando cada contrato OpenAPI
# con la versión publicada en la rama base (por defecto origin/main).
# Uso: governance/oasdiff/check-breaking.sh [rama-base]
set -euo pipefail

BASE_REF="${1:-origin/main}"
ROOT="$(git rev-parse --show-toplevel)"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

status=0
for spec in "$ROOT"/contracts/openapi/*.yaml; do
  rel="${spec#"$ROOT"/}"
  if ! git cat-file -e "$BASE_REF:$rel" 2>/dev/null; then
    echo "[nuevo] $rel no existe en $BASE_REF: nada que comparar"
    continue
  fi
  git show "$BASE_REF:$rel" > "$TMP/base.yaml"
  echo "[oasdiff] comparando $rel con $BASE_REF"
  # --fail-on ERR hace fallar el pipeline si hay cambios que rompen (rompen = ERR).
  if ! oasdiff breaking "$TMP/base.yaml" "$spec" --fail-on ERR; then
    echo "Cambios que rompen en $rel: requiere nueva versión mayor o migración acordada con los consumidores."
    status=1
  fi
done
exit "$status"
