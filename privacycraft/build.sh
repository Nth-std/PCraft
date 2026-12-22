#!/usr/bin/env bash
# Сборка PrivacyCraft: компиляция, jar, иконка .icns, .app для macOS.
# Требуется JDK 21+ (javac) и lib/gson-2.11.0.jar.
set -euo pipefail
cd "$(dirname "$0")"

JAVAC="${JAVAC:-javac}"
JAR="${JAR:-jar}"
OUT_CLASSES="${OUT_CLASSES:-/tmp/privacraft-classes}"
RELEASE="release"
VERSION="1.0.0"

echo "== 1/6 Компиляция =="
rm -rf "$OUT_CLASSES" && mkdir -p "$OUT_CLASSES"
"$JAVAC" -encoding UTF-8 --release 17 -cp lib/gson-2.11.0.jar -d "$OUT_CLASSES" $(find src -name '*.java')

echo "== 2/6 Ресурсы =="
cp -r src/resources/privacraft "$OUT_CLASSES/"

echo "== 3/6 Jar =="
mkdir -p "$RELEASE"
cat > /tmp/manifest.txt <<EOF
Main-Class: privacraft.Main
Class-Path: gson-2.11.0.jar
Implementation-Title: PrivacyCraft
Implementation-Version: $VERSION
EOF
"$JAR" --create --file "$RELEASE/PrivacyCraft.jar" --manifest /tmp/manifest.txt -C "$OUT_CLASSES" .
cp lib/gson-2.11.0.jar "$RELEASE/gson-2.11.0.jar"
echo "   $RELEASE/PrivacyCraft.jar ($(du -h "$RELEASE/PrivacyCraft.jar" | cut -f1))"

echo "== 4/6 Иконка .icns =="
ISET="/tmp/privacraft.iconset"
rm -rf "$ISET" && mkdir -p "$ISET"
ICON_SRC="src/resources/privacraft/icon.png"
for s in 16 32 128 256 512; do
    d=$((s * 2))
    sips -z "$s" "$s" "$ICON_SRC" --out "$ISET/icon_${s}x${s}.png" >/dev/null
    sips -z "$d" "$d" "$ICON_SRC" --out "$ISET/icon_${s}x${s}@2x.png" >/dev/null
done
iconutil -c icns "$ISET" -o "$RELEASE/icon.icns"
echo "   $RELEASE/icon.icns ($(du -h "$RELEASE/icon.icns" | cut -f1))"

echo "== 5/6 Пакет macOS .app =="

echo "== 5/6 Пакет macOS .app =="
APP="$RELEASE/macos/PrivacyCraft.app"
rm -rf "$RELEASE/macos" && mkdir -p "$APP/Contents/MacOS" "$APP/Contents/Resources"
cp "$RELEASE/PrivacyCraft.jar" "$RELEASE/gson-2.11.0.jar" "$RELEASE/icon.icns" "$APP/Contents/Resources/"
cat > "$APP/Contents/Info.plist" <<'PLIST'
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
    <key>CFBundleName</key><string>PrivacyCraft</string>
    <key>CFBundleDisplayName</key><string>PrivacyCraft</string>
    <key>CFBundleIdentifier</key><string>ru.privacraft.launcher</string>
    <key>CFBundleVersion</key><string>1.0.0</string>
    <key>CFBundleShortVersionString</key><string>1.0.0</string>
    <key>CFBundlePackageType</key><string>APPL</string>
    <key>CFBundleExecutable</key><string>PrivacyCraft</string>
    <key>CFBundleIconFile</key><string>icon.icns</string>
    <key>CFBundleSignature</key><string>????</string>
    <key>LSMinimumSystemVersion</key><string>10.15</string>
    <key>LSApplicationCategoryType</key><string>public.app-category.games</string>
    <key>NSHighResolutionCapable</key><true/>
    <key>NSSupportsAutomaticGraphicsSwitching</key><true/>
</dict>
</plist>
PLIST
cat > "$APP/Contents/MacOS/PrivacyCraft" <<'SH'
#!/bin/bash
# Запуск PrivacyCraft на macOS: ищем Java 21+, при отсутствии — показываем диалог.
DIR="$(cd "$(dirname "$0")" && pwd)"
RES="$(cd "$DIR/../Resources" && pwd)"

find_java() {
    for c in \
        "$JAVA_HOME/bin/java" \
        "$(/usr/libexec/java_home -v 21 2>/dev/null)/bin/java" \
        "$(/usr/libexec/java_home -v 22 2>/dev/null)/bin/java" \
        "$(/usr/libexec/java_home 2>/dev/null)/bin/java" \
        "/opt/homebrew/opt/openjdk@21/bin/java" \
        "/usr/local/opt/openjdk@21/bin/java" \
        "/opt/homebrew/bin/java" \
        "/usr/local/bin/java" \
        "/usr/bin/java"
    do
        [ -n "$c" ] && [ -x "$c" ] || continue
        major="$("$c" -XshowSettings:properties -version 2>&1 | awk -F'= ' '/java.specification.version/ {print $2; exit}')"
        if [ -n "$major" ] && [ "$major" -ge 21 ] 2>/dev/null; then
            echo "$c"
            return 0
        fi
    done
    return 1
}

JAVA="$(find_java)"
if [ -z "$JAVA" ]; then
    osascript -e 'display alert "Нужна Java 21+" message "PrivacyCraft требует Java 21 или новее.\n\nСкачайте Temurin 21 с adoptium.net (кнопка «Latest LTS Release»).\n\nПосле установки запустите PrivacyCraft снова." as critical' >/dev/null 2>&1
    open "https://adoptium.net/temurin/releases/?version=21" 2>/dev/null
    exit 1
fi

exec "$JAVA" \
    -Dapple.awt.application.name=PrivacyCraft \
    -Xdock:name=PrivacyCraft \
    -Xdock:icon="$RES/icon.icns" \
    -Dfile.encoding=UTF-8 \
    -cp "$RES/PrivacyCraft.jar:$RES/gson-2.11.0.jar" \
    privacraft.Main "$@"
SH
chmod +x "$APP/Contents/MacOS/PrivacyCraft"

echo "== 6/6 Готово =="
cat > "$RELEASE/macos/INSTALL.txt" <<'TXT'
PrivacyCraft 1.0.0 — лаунчер Minecraft 1.21.1 и 1.21.1 Fabric для macOS
======================================================================

1. Перетащите PrivacyCraft.app в папку «Программы» (Applications).
2. Первый запуск: правый клик по PrivacyCraft.app → «Открыть» → «Открыть».
   (Или в Терминале: xattr -dr com.apple.quarantine /Applications/PrivacyCraft.app)
3. Нужна Java 21 или новее: https://adoptium.net/temurin/releases/?version=21
   Для Apple Silicon (M1/M2/M3/M4) берите пакет aarch64, для Intel — x64.
4. Введите ник, выберите версию и нажмите «Играть».
   При первом запуске скачается около 800–900 МБ с официальных серверов Mojang.

Файлы лаунчера и игра хранятся в ~/.privacraft
(в Finder: меню «Переход» → «Перейти к папке…» → введите ~/.privacraft)

КАК ЗАЙТИ НА СВОЙ СЕРВЕР (Aternos, Fabric 1.21.1)
1. В панели Aternos: «Пиратский режим» (online-mode=false) — включён.
2. Запустите сервер и дождитесь статуса «1.21.1» (не «Offline» и не «Starting»).
3. В лаунчере выберите профиль «1.21.1 · Fabric», введите свой ник и нажмите «Играть».
4. В игре: «Сетевая игра» → «Добавить сервер» → адрес вида host:port
   (например Est_efan0.aternos.me:53038) → «Готово» → подключиться.
   Ник в лаунчере должен совпадать с тем, который вы хотите видеть на сервере.

Если Java не найдена: лаунчер покажет диалог и откроет страницу загрузки,
либо укажите путь вручную в «Настройки» → «Указать путь…»
(обычно /Library/Java/JavaVirtualMachines/<версия>/Contents/Home/bin/java).
TXT
rm -f "$RELEASE/PrivacyCraft-1.0.0-mac.zip"
( cd "$RELEASE/macos" && zip -rq "../PrivacyCraft-1.0.0-mac.zip" PrivacyCraft.app INSTALL.txt )
echo "   $RELEASE/PrivacyCraft-1.0.0-mac.zip"

cat > "$RELEASE/Запуск на macOS.command" <<'SH'
#!/bin/bash
# Альтернатива .app: двойной клик в Finder. Если macOS ругается —
# правый клик → «Открыть», либо выполните в Терминале:
#   xattr -dr com.apple.quarantine "путь/к/этой/папке"
cd "$(dirname "$0")"
DIR="$(pwd)"
JAVA=""
for c in "$JAVA_HOME/bin/java" "$(/usr/libexec/java_home -v 21 2>/dev/null)/bin/java" \
         "/opt/homebrew/opt/openjdk@21/bin/java" "/usr/local/opt/openjdk@21/bin/java" \
         "/opt/homebrew/bin/java" "/usr/local/bin/java" "/usr/bin/java"; do
    [ -n "$c" ] && [ -x "$c" ] || continue
    major="$("$c" -XshowSettings:properties -version 2>&1 | awk -F'= ' '/java.specification.version/ {print $2; exit}')"
    if [ -n "$major" ] && [ "$major" -ge 21 ] 2>/dev/null; then JAVA="$c"; break; fi
done
if [ -z "$JAVA" ]; then
    echo "Java 21+ не найдена. Скачайте Temurin 21: https://adoptium.net/temurin/releases/?version=21"
    read -r -p "Нажмите Enter, чтобы закрыть…"
    exit 1
fi
exec "$JAVA" -Dfile.encoding=UTF-8 -Dapple.awt.application.name=PrivacyCraft \
    -cp "$DIR/PrivacyCraft.jar:$DIR/gson-2.11.0.jar" privacraft.Main "$@"
SH
chmod +x "$RELEASE/Запуск на macOS.command"

# Универсальные скрипты для других систем (на случай, если понадобятся)
cat > "$RELEASE/PrivacyCraft.sh" <<'SH'
#!/bin/bash
cd "$(dirname "$0")"
exec java -Dfile.encoding=UTF-8 -cp "PrivacyCraft.jar:gson-2.11.0.jar" privacraft.Main "$@"
SH
chmod +x "$RELEASE/PrivacyCraft.sh"

printf '@echo off\r\ncd /d "%%~dp0"\r\njava -Dfile.encoding=UTF-8 -cp "PrivacyCraft.jar;gson-2.11.0.jar" privacraft.Main\r\nif errorlevel 1 pause\r\n' > "$RELEASE/PrivacyCraft.bat"

echo "   $RELEASE/macos/PrivacyCraft.app"
echo
echo "Артефакты:"
find "$RELEASE" -maxdepth 2 -mindepth 1 | sed 's/^/   /'
