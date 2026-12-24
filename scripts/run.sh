#!/usr/bin/env bash
# 启动服务（默认 18080，避开被占用的 8080）。
# jar 选择顺序：
#   1) 显式设置 WANXIANG_RUN_JAR 时使用它（例如 WANXIANG_RUN_JAR=target/wanxiang-engine-0.1.0.jar）；
#   2) 否则在 target/ 与 deploy.sh 复制出的稳定副本 runtime/ 中，选择较新的一个；
#      本地 mvn package 后直接运行会使用新 target jar，线上由 deploy.sh 复制并运行 runtime/ jar。
cd "$(dirname "$0")/.."
PORT="${PORT:-18080}"
TARGET_JAR="target/wanxiang-engine-0.1.0.jar"
RUNTIME_JAR="runtime/wanxiang-engine-0.1.0.jar"
if [ -n "${WANXIANG_RUN_JAR:-}" ]; then
  JAR="$WANXIANG_RUN_JAR"
elif [ -f "$TARGET_JAR" ] && { [ ! -f "$RUNTIME_JAR" ] || [ "$TARGET_JAR" -nt "$RUNTIME_JAR" ]; }; then
  JAR="$TARGET_JAR"
elif [ -f "$RUNTIME_JAR" ]; then
  JAR="$RUNTIME_JAR"
else
  JAR="$TARGET_JAR"
fi
echo "启动 jar：$JAR"
exec java -jar "$JAR" --server.port="$PORT"
