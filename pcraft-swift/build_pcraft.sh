#!/usr/bin/env bash
# Сборка PCraft.app: Swift UI + Java-движок (PrivacyCraft.jar) в ресурсах.
set -euo pipefail
cd "$(dirname "$0")"
ENGINE_DIR="../privacycraft/release"
APP="/tmp/PCraft.app"

echo "== 1/3 Swift =="
swiftc -O -swift-version 5 -parse-as-library -target arm64-apple-macos27.0 \
    PCraftApp.swift -o /tmp/PCraft-bin

echo "== 2/3 Bundle =="
rm -rf "$APP"
mkdir -p "$APP/Contents/MacOS" "$APP/Contents/Resources/engine"
cp /tmp/PCraft-bin "$APP/Contents/MacOS/PCraft"
cp "$ENGINE_DIR/icon.icns" "$APP/Contents/Resources/AppIcon.icns"
cp "$ENGINE_DIR/PrivacyCraft.jar" "$ENGINE_DIR/gson-2.11.0.jar" "$APP/Contents/Resources/engine/"
# Автономная Rust-ветка: бинарники Horizon не хранятся в git (162МБ) —
# они лежат в release-архиве; без них движок качает с подписанного зеркала.
if [ -f "engine/horizon/horizon-client" ]; then
    mkdir -p "$APP/Contents/Resources/engine/horizon"
    cp -R "engine/horizon/." "$APP/Contents/Resources/engine/horizon/"
    chmod 755 "$APP/Contents/Resources/engine/horizon/horizon-client" \
              "$APP/Contents/Resources/engine/horizon/horizon-prepare"
fi
cat > "$APP/Contents/Info.plist" <<'PLIST'
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
    <key>CFBundleName</key><string>PCraft</string>
    <key>CFBundleDisplayName</key><string>PCraft</string>
    <key>CFBundleIdentifier</key><string>ru.privacraft.pcraft</string>
    <key>CFBundleVersion</key><string>2.4.0</string>
    <key>CFBundleShortVersionString</key><string>2.4.0</string>
    <key>CFBundlePackageType</key><string>APPL</string>
    <key>CFBundleExecutable</key><string>PCraft</string>
    <key>CFBundleIconFile</key><string>AppIcon</string>
    <key>LSMinimumSystemVersion</key><string>26.0</string>
    <key>LSApplicationCategoryType</key><string>public.app-category.games</string>
    <key>NSHighResolutionCapable</key><true/>
    <key>NSSupportsAutomaticGraphicsSwitching</key><true/>
</dict>
</plist>
PLIST

echo "== 3/3 Готово =="
echo "   $APP"
