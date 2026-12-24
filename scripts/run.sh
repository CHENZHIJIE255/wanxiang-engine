#!/usr/bin/env bash
# 启动服务（默认 18080，避开被占用的 8080）
cd "$(dirname "$0")/.."
PORT="${PORT:-18080}"
JAR="${WANXIANG_RUN_JAR:-runtime/wanxiang-engine-0.1.0.jar}"
if [ ! -f "$JAR" ]; then
  JAR="target/wanxiang-engine-0.1.0.jar"
fi
exec java -jar "$JAR" --server.port="$PORT"
