#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")"
(cd frontend && npm ci --no-fund --no-audit && npm run build)
bash ./gradlew --no-daemon test bootJar
exec java -jar build/libs/mutual-fund-analyzer.jar --spring.profiles.active=dev --server.address=127.0.0.1 --debug=false
