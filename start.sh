#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

if [ -f ".env" ]; then
  set -a
  # shellcheck disable=SC1091
  . "./.env"
  set +a
fi

if [ -z "${DB_PASSWORD:-}" ]; then
  echo "未配置 DB_PASSWORD。请复制 .env.example 为 .env，并填写数据库口令。" >&2
  exit 1
fi

JAR="CodeSentry.jar"
if [ ! -f "$JAR" ]; then
  JAR="code/codesentry-bootstrap/target/codesentry-server.jar"
fi
if [ ! -f "$JAR" ]; then
  echo "未找到可执行 JAR。请先按 README 构建前端与后端。" >&2
  exit 1
fi

# shellcheck disable=SC2086
exec java ${JAVA_OPTS:-} -Dfile.encoding=UTF-8 -jar "$JAR" "$@"
