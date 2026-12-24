#!/usr/bin/env bash
# 打包 Windows 便携版（内置 Eclipse Temurin JRE 17）。
# 用法：
#   mvn -q -DskipTests package
#   scripts/package-windows.sh [version]
# 可选环境变量：
#   WINDOWS_JRE_DIR=/path/to/jre       使用已有 Windows JRE 目录（需包含 bin/java.exe）
#   WINDOWS_JRE_ZIP=/path/to/jre.zip   使用已有 JRE zip（默认从 Adoptium API 下载并缓存）
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

if [[ -n "${1:-}" ]]; then
  VERSION="$1"
else
  VERSION="$(awk '/<parent>/{p=1} /<\/parent>/{p=0} !p && /<version>/{gsub(/.*<version>|<\/version>.*/,""); gsub(/[[:space:]]/,""); print; exit}' pom.xml)"
fi
if [[ ! "$VERSION" =~ ^[A-Za-z0-9._-]+$ ]]; then
  echo "Invalid version: $VERSION" >&2
  exit 2
fi

JAR="target/wanxiang-engine-${VERSION}.jar"
if [[ ! -f "$JAR" ]]; then
  echo "Missing $JAR. Run 'mvn -q -DskipTests package' first." >&2
  exit 1
fi

CACHE_DIR="$ROOT/target/cache"
JRE_ZIP="${WINDOWS_JRE_ZIP:-$CACHE_DIR/temurin-jre17-windows-x64.zip}"
JRE_TMP=""

download_temurin_jre() {
  local out="$1"
  local adoptium_url="https://api.adoptium.net/v3/binary/latest/17/ga/windows/x64/jre/hotspot/normal/eclipse?project=jdk"
  if curl -fL --retry 2 --connect-timeout 20 --max-time 300 -o "$out" "$adoptium_url" \
      && unzip -tq "$out" >/dev/null 2>&1; then
    return 0
  fi
  rm -f "$out"
  echo "Adoptium API unavailable; resolving Eclipse Temurin JRE from GitHub Releases..." >&2
  local api="${GITHUB_API_URL:-https://api.github.com}/repos/adoptium/temurin17-binaries/releases/latest"
  local meta="$CACHE_DIR/temurin-release.json"
  local curl_auth=()
  if [[ -n "${GITHUB_TOKEN:-}" ]]; then
    curl_auth=(-H "Authorization: Bearer ${GITHUB_TOKEN}")
  fi
  curl -fsSL --retry 2 --connect-timeout 20 --max-time 60 "${curl_auth[@]}" \
    -H "Accept: application/vnd.github+json" -o "$meta" "$api"
  local asset_url
  asset_url="$(python3 - "$meta" <<'PY'
import json
import sys

with open(sys.argv[1], encoding="utf-8") as fh:
    data = json.load(fh)
for asset in data.get("assets", []):
    name = asset.get("name", "")
    if name.startswith("OpenJDK17U-jre_x64_windows_hotspot_") and name.endswith(".zip"):
        print(asset.get("browser_download_url", ""))
        break
PY
)"
  if [[ -z "$asset_url" ]]; then
    echo "Failed to resolve Eclipse Temurin Windows JRE zip from GitHub Releases." >&2
    return 1
  fi
  curl -fL --retry 3 --connect-timeout 30 --max-time 300 -o "$out" "$asset_url"
  if ! unzip -tq "$out" >/dev/null 2>&1; then
    echo "Downloaded JRE zip is invalid: $out" >&2
    return 1
  fi
}

if [[ -n "${WINDOWS_JRE_DIR:-}" ]]; then
  JRE_SRC="$WINDOWS_JRE_DIR"
else
  if [[ ! -f "$JRE_ZIP" ]]; then
    mkdir -p "$CACHE_DIR"
    echo "Downloading Eclipse Temurin JRE 17 (Windows x64)..."
    download_temurin_jre "$JRE_ZIP.tmp"
    mv "$JRE_ZIP.tmp" "$JRE_ZIP"
  fi
  JRE_TMP="$CACHE_DIR/jre-extract"
  rm -rf "$JRE_TMP"
  mkdir -p "$JRE_TMP"
  unzip -q "$JRE_ZIP" -d "$JRE_TMP"
  JRE_SRC="$(find "$JRE_TMP" -maxdepth 4 -type f -path '*/bin/java.exe' -printf '%h\n' | head -1 | sed 's:/bin$::')"
fi
if [[ -z "${JRE_SRC:-}" || ! -f "$JRE_SRC/bin/java.exe" ]]; then
  echo "Windows JRE not found (need bin/java.exe). Check WINDOWS_JRE_DIR/WINDOWS_JRE_ZIP." >&2
  exit 1
fi

NAME="Wanxiang-Engine-${VERSION}-Windows"
STAGE_ROOT="$ROOT/target/windows-package"
STAGE="$STAGE_ROOT/$NAME"
DIST="$ROOT/target/dist"
rm -rf "$STAGE"
mkdir -p "$STAGE/config" "$STAGE/scenarios" "$DIST"

cp "$JAR" "$STAGE/wanxiang-engine-${VERSION}.jar"
cp -R "$JRE_SRC" "$STAGE/jre"
cp -R scenarios/timecop_1924 "$STAGE/scenarios/timecop_1924"
cp -R scenarios/harbor_signal "$STAGE/scenarios/harbor_signal"
cp THIRD_PARTY_NOTICES.md "$STAGE/THIRD_PARTY_NOTICES.md"
cp scripts/windows/application.example.yml "$STAGE/config/application.example.yml"
sed -e "s/__JAR__/wanxiang-engine-${VERSION}.jar/g" \
    -e "s/__VERSION__/${VERSION}/g" \
    scripts/windows/run.bat > "$STAGE/run.bat"
sed -e "s/__JAR__/wanxiang-engine-${VERSION}.jar/g" \
    -e "s/__VERSION__/${VERSION}/g" \
    scripts/windows/run.ps1 > "$STAGE/run.ps1"
sed -e "s/__JAR__/wanxiang-engine-${VERSION}.jar/g" \
    -e "s/__VERSION__/${VERSION}/g" \
    scripts/windows/README-Windows.txt > "$STAGE/README-Windows.txt"
sed -e "s/__JAR__/wanxiang-engine-${VERSION}.jar/g" \
    -e "s/__VERSION__/${VERSION}/g" \
    scripts/windows/README-Windows-en.txt > "$STAGE/README-Windows-en.txt"
cp LICENSE "$STAGE/LICENSE"

COMMIT="$(git rev-parse --short HEAD 2>/dev/null || echo unknown)"
BUILT="$(date -u '+%Y-%m-%dT%H:%M:%SZ')"
JRE_VERSION="$(grep -m1 '^JAVA_VERSION=' "$STAGE/jre/release" 2>/dev/null | cut -d= -f2- | tr -d '"\r' || true)"
JAR_SHA="$(sha256sum "$STAGE/wanxiang-engine-${VERSION}.jar" | awk '{print $1}')"
{
  echo "Wanxiang Engine ${VERSION} (Windows portable package)"
  echo "Git commit: ${COMMIT}"
  echo "Built: ${BUILT}"
  if [[ -n "$JRE_VERSION" ]]; then echo "Bundled Runtime: Eclipse Temurin JRE ${JRE_VERSION} (Windows x64, jre/)"; fi
  echo "Internal jar: wanxiang-engine-${VERSION}.jar"
  echo "Jar SHA-256: ${JAR_SHA}"
} > "$STAGE/VERSION.txt"

rm -f "$DIST/${NAME}.zip" "$DIST/${NAME}.zip.sha256" "$DIST/wanxiang-engine-${VERSION}.jar" "$DIST/wanxiang-engine-${VERSION}.jar.sha256"
cp "$JAR" "$DIST/wanxiang-engine-${VERSION}.jar"
( cd "$DIST" && sha256sum "wanxiang-engine-${VERSION}.jar" > "wanxiang-engine-${VERSION}.jar.sha256" )
( cd "$STAGE_ROOT" && zip -qr "$DIST/${NAME}.zip" "$NAME" )
( cd "$DIST" && sha256sum "${NAME}.zip" > "${NAME}.zip.sha256" )

if [[ -n "$JRE_TMP" ]]; then rm -rf "$JRE_TMP"; fi
echo "Built: $DIST/${NAME}.zip"
echo "Built: $DIST/wanxiang-engine-${VERSION}.jar"
