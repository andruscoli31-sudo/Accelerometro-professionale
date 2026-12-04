#!/usr/bin/env bash
# Prova di parità Kotlin / JavaScript dell'analisi del cammino.
# 1) i test Kotlin scrivono ingressi e risultati in android/sensing-core/build/parita/
# 2) Node ricalcola con docs/web/analisi-core.js e confronta.
# Facoltativo: ZIP_CAMMINATA=/percorso/2026-12-04_16-06-59.zip per includere la registrazione di riferimento.
set -euo pipefail
cd "$(dirname "$0")/.."
(cd android && ./gradlew :sensing-core:test --rerun-tasks)
node docs/web/test/parita.mjs
