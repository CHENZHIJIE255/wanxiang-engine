#!/usr/bin/env bash
# 安全部署：备份 -> 停服务 -> 构建前端（可选 BUILD_WEB=0 跳过）-> 打包 -> 复制 jar 到 runtime/ -> 启动 -> 健康检查；
# 失败时恢复旧 jar 与 data 备份。服务从 runtime/ 稳定副本启动，避免工作区 mvn clean 删除正在运行的 jar。
set -euo pipefail
cd "$(dirname "$0")/.."

PORT="${PORT:-18080}"
BUILD_WEB="${BUILD_WEB:-1}"
export PORT
JAR="target/wanxiang-engine-0.1.0.jar"
RUN_JAR="${WANXIANG_RUN_JAR:-runtime/wanxiang-engine-0.1.0.jar}"
export WANXIANG_RUN_JAR="$RUN_JAR"
LOG="${WANXIANG_LOG:-/tmp/wanxiang-run.log}"
STAMP="$(date +%Y%m%d-%H%M%S)"
BACKUP_DIR="backups/$STAMP"

listener_pids() {
  # 只匹配监听该端口的进程；不能匹配到连接该端口的浏览器/curl 客户端
  lsof -nP -iTCP:"$PORT" -sTCP:LISTEN -t 2>/dev/null || true
}

stop_port() {
  local pids
  pids="$(listener_pids | tr '\n' ' ' | xargs 2>/dev/null || true)"
  if [ -n "$pids" ]; then
    echo "停止旧服务 pid=$pids port=$PORT"
    for pid in $pids; do kill "$pid" 2>/dev/null || true; done
    for _ in $(seq 1 60); do
      [ -z "$(listener_pids)" ] && break
      sleep 0.25
    done
    # 仍未退出则强制结束，避免覆盖运行中的 jar / H2 文件
    for pid in $(listener_pids); do kill -9 "$pid" 2>/dev/null || true; done
    sleep 0.5
  fi
}

start_service() {
  (setsid nohup scripts/run.sh > "$LOG" 2>&1 < /dev/null &)
}

health_ok() {
  curl -sf --max-time 2 "http://localhost:$PORT/api/health" >/dev/null 2>&1
}

wait_health() {
  for _ in $(seq 1 80); do
    if grep -q "启动加载活动剧本" "$LOG" 2>/dev/null && health_ok; then return 0; fi
    sleep 0.5
  done
  return 1
}

restore_backup() {
  echo "部署失败，尝试恢复旧版本..." >&2
  stop_port
  if [ ! -f "$BACKUP_DIR/wanxiang-engine-old.jar" ] && [ ! -f "$BACKUP_DIR/wanxiang-engine-running-old.jar" ] && [ ! -d "$BACKUP_DIR/data" ]; then
    echo "没有可用备份，无法自动恢复" >&2
    return 0
  fi
  if [ -f "$BACKUP_DIR/wanxiang-engine-old.jar" ]; then cp -a "$BACKUP_DIR/wanxiang-engine-old.jar" "$JAR"; fi
  mkdir -p "$(dirname "$RUN_JAR")"
  if [ -f "$BACKUP_DIR/wanxiang-engine-running-old.jar" ]; then
    cp -a "$BACKUP_DIR/wanxiang-engine-running-old.jar" "$RUN_JAR"
  elif [ -f "$BACKUP_DIR/wanxiang-engine-old.jar" ]; then
    cp -a "$BACKUP_DIR/wanxiang-engine-old.jar" "$RUN_JAR"
  fi
  if [ -d "$BACKUP_DIR/data" ]; then rm -rf data && cp -a "$BACKUP_DIR/data" data; fi
  start_service || true
  if wait_health; then echo "已恢复旧版本并通过健康检查" >&2; else echo "恢复后健康检查仍失败，请人工检查 $LOG" >&2; fi
}

# 先停服务，确保 data/ 与旧 jar 备份一致、且打包不会覆盖运行中的 jar
stop_port
mkdir -p "$BACKUP_DIR"
if [ -d data ]; then cp -a data "$BACKUP_DIR/data"; fi
if [ -f "$JAR" ]; then cp -a "$JAR" "$BACKUP_DIR/wanxiang-engine-old.jar"; fi
if [ -f "$RUN_JAR" ]; then cp -a "$RUN_JAR" "$BACKUP_DIR/wanxiang-engine-running-old.jar"; fi
echo "备份已保存：$BACKUP_DIR"

if [ "$BUILD_WEB" != "0" ] && [ -f web/package.json ]; then
  if ! command -v npm >/dev/null 2>&1; then
    echo "未找到 npm，无法构建前端；可安装 Node.js 或使用 BUILD_WEB=0 跳过前端构建" >&2
    restore_backup
    exit 1
  fi
  if [ ! -d web/node_modules ]; then
    echo "安装前端依赖..."
    (npm --prefix web ci || npm --prefix web install) || { echo "前端依赖安装失败" >&2; restore_backup; exit 1; }
  fi
  echo "构建前端资源..."
  if ! npm --prefix web run build; then
    echo "前端构建失败" >&2
    restore_backup
    exit 1
  fi
fi

if ! mvn -q -DskipTests package; then
  echo "打包失败" >&2
  restore_backup
  exit 1
fi

echo "复制可运行 jar 到稳定路径：$RUN_JAR"
mkdir -p "$(dirname "$RUN_JAR")"
if ! cp -f "$JAR" "$RUN_JAR"; then
  echo "复制 jar 失败" >&2
  restore_backup
  exit 1
fi

start_service
if wait_health; then
  echo "部署成功：http://localhost:$PORT"
  echo "备份目录：$BACKUP_DIR"
else
  echo "健康检查失败：$LOG" >&2
  tail -40 "$LOG" >&2 || true
  restore_backup
  exit 1
fi
