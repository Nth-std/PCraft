#!/usr/bin/env bash
# Сборка Windows-пакета PCraft:
#   PrivacyCraft.jar (Java-движок + Swing-UI) + gson + PCraft.bat + встроенный Horizon windows-x64.
# Бинарники Horizon скачаиваются с официального nightly и проверяются по SHA-256,
# facts-архив переиспользуется из macOS-комплекта (платформонезависимые таблицы).
# Использование: bash scripts/make-win-package.sh [версия]   (по умолчанию 2.4.0)
set -euo pipefail
cd "$(dirname "$0")/.."

VER="${1:-2.4.0}"
HZ_SHA="da176bd758bb23ab98f0ee618d945e0b289ab46a165ac8c68496eddc29dc2fca"     # horizon-windows-x64.zip
FACTS_SHA="b5ae90116948893c2b4fd55126c5316d1bf172f40627f2789e5a8a1a462e2dcb" # horizon-facts-26.3.zip
CACHE=/tmp/horizon-win-cache
ZIP="$CACHE/horizon-windows-x64.zip"

echo "== 1/5 Сборка движка =="
( cd privacycraft && bash build.sh > /tmp/pcraft-jdk-build.log 2>&1 )
grep -q "error" /tmp/pcraft-jdk-build.log && { cat /tmp/pcraft-jdk-build.log; exit 1; }

echo "== 2/5 Horizon windows-x64 (проверка SHA-256) =="
mkdir -p "$CACHE"
if [ ! -f "$CACHE/.verified" ]; then
  curl -L --fail -o "$ZIP.part" \
    "https://github.com/horizon-rust/horizon/releases/download/nightly/horizon-windows-x64.zip"
  echo "$HZ_SHA  $ZIP.part" | shasum -a 256 -c -
  mv "$ZIP.part" "$ZIP"
  touch "$CACHE/.verified"
fi

echo "== 3/5 facts-архив из macOS-комплекта =="
FACTS="pcraft-swift/engine/horizon/horizon-facts-26.3.zip"
echo "$FACTS_SHA  $FACTS" | shasum -a 256 -c -

echo "== 4/5 PCraft.exe (нативный лаунчер) ==" 
CC="x86_64-w64-mingw32-gcc"; RC="x86_64-w64-mingw32-windres"
command -v "$CC" >/dev/null || { echo "Нет $CC — brew install mingw-w64"; exit 1; }
LDIR="scripts/win-launcher"
[ -f "$LDIR/icon.ico" ] || { echo "Нет $LDIR/icon.ico — сгенерируйте PngToIco"; exit 1; }
( cd "$LDIR" && "$RC" pcraft.rc -O coff -o pcraft.res &&
  "$CC" -O2 -municode -mwindows -finput-charset=UTF-8 PCraft.c pcraft.res -o PCraft.exe \
    -lshell32 -lshlwapi -ladvapi32 -luser32 )

echo "== 5/5 Сборка пакета =="
WORK=$(mktemp -d /tmp/pcraft-win-pkg.XXXXXX)
trap 'rm -rf "$WORK"' EXIT
DIST="$WORK/PCraft"
mkdir -p "$DIST/horizon"
unzip -q -o "$ZIP" "horizon-windows-x64/horizon-client.exe" \
                    "horizon-windows-x64/horizon-prepare.exe" \
                    "horizon-windows-x64/research-lock.json" \
                    "horizon-windows-x64/dxcompiler.dll" -d "$WORK/hz"
cp privacycraft/release/PrivacyCraft.jar "$DIST/"
cp privacycraft/lib/gson-2.11.0.jar "$DIST/"
cp "$WORK/hz/horizon-windows-x64/horizon-client.exe" "$DIST/horizon/"
cp "$WORK/hz/horizon-windows-x64/horizon-prepare.exe" "$DIST/horizon/"
cp "$WORK/hz/horizon-windows-x64/research-lock.json" "$DIST/horizon/"
cp "$WORK/hz/horizon-windows-x64/dxcompiler.dll" "$DIST/horizon/"
cp "$FACTS" "$DIST/horizon/"
cp "$LDIR/PCraft.exe" "$DIST/PCraft.exe"
cp scripts/PCraft.bat "$DIST/PCraft.bat"
cp scripts/win-README.txt "$DIST/README.txt"

echo "== 6/6 Архив =="
OUT="/tmp/PCraft-$VER-win.zip"
rm -f "$OUT"
( cd "$WORK" && zip -rq "$OUT" PCraft )
echo
echo "Готово: $OUT"
shasum -a 256 "$OUT"
ls -la "$OUT"
