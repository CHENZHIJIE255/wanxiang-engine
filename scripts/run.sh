#!/usr/bin/env bash
# 启动服务（默认 18080，避开被占用的 8080）
cd "$(dirname "$0")/.."
PORT="${PORT:-18080}"
exec java -jar target/wanxiang-engine-0.1.0.jar --server.port="$PORT"
