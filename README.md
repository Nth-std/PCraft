# PCraft

**A native macOS Minecraft launcher with a Liquid Glass UI.**

English · [Русский](#русский) · [Español](#español)

![PCraft](docs/screenshot.png)

PCraft is a small, privacy-friendly launcher for Minecraft **1.21.1** (vanilla and Fabric).
The interface is built with SwiftUI and [NSGlassEffectView](https://developer.apple.com/documentation/appkit/nsglasseffectview) — real system glass, not a bitmap imitation.
The download & launch engine is written in Java and runs headlessly inside the app bundle.

## Features

- 🪟 **Liquid Glass UI** — native macOS 27 glass materials, no telemetry, no ads, no logos on screen
- 🌍 **RU / EN / ES localization** — switch in Settings → Language
- 🎮 **Vanilla & Fabric** profiles for Minecraft 1.21.1
- 👤 **Offline nickname** — play on servers with `online-mode=false`
- ⚙️ **Settings**: game memory, Java path, extra JVM arguments, minimize-on-launch
- 🔒 All files are downloaded **only from official Mojang and Fabric servers** and verified by SHA-1
- 📦 Everything lives in `~/.privacraft` — the vanilla `.minecraft` folder is never touched

## Requirements

| | |
|---|---|
| macOS | 27.0 or newer (Apple Silicon) |
| Java | 21+ (e.g. [Eclipse Temurin 21](https://adoptium.net/temurin/releases/?version=21)) |
| Disk | ~1 GB for game files on first run |

## Install

1. Grab `PCraft-2.1.0-mac.zip` from [Releases](../../releases).
2. Unzip and drag **PCraft.app** into **/Applications**.
3. Enter your nickname, pick a version, hit **Play**.

> The app is not code-signed. It is built locally from open sources, so macOS will run it without prompts as long as you don't re-download it through a browser quarantine.

## Build from source

**Java engine** (JDK 17+ required to compile):

```bash
cd privacycraft
bash build.sh          # produces release/PrivacyCraft.jar + .icns
```

**macOS app** (Xcode 27 / Swift 6.4, macOS 27 SDK):

```bash
cd pcraft-swift
bash build_pcraft.sh   # produces /tmp/PCraft.app (engine jar is bundled into Resources)
```

## Project layout

```
├── privacycraft/     Java engine: version manifest, Fabric meta, libraries,
│                     assets (SHA-1), natives, game launch, headless CLI mode
├── pcraft-swift/     SwiftUI shell: glass UI, localization, settings, engine bridge
├── scripts/          dev tools (icon generator, UI snapshot harness)
└── docs/             screenshots
```

## Configuration

Stored in `~/.privacraft/config.json`:

| Key | Meaning |
|---|---|
| `nickname` | offline nickname (3–16 chars: `A–Z 0–9 _`) |
| `profile` | `vanilla` or `fabric` |
| `memoryMb` | game RAM in MB, `0` = auto |
| `javaPath` | custom `bin/java`, empty = auto-detect |
| `minimizeOnLaunch` | minimize launcher when the game starts |
| `extraArgs` | extra JVM arguments for the game |
| `language` | `ru` / `en` / `es` (empty = follow system) |

## Privacy

The launcher talks **only** to official endpoints over plain HTTPS and sends nothing anywhere:

- `piston-meta.mojang.com` — version metadata
- `piston-data.mojang.com`, `libraries.minecraft.net` — client & libraries
- `resources.download.minecraft.net` — game assets
- `meta.fabricmc.net`, `maven.fabricmc.net` — Fabric loader only

No accounts, no tokens, no analytics, no crash reporting.

## Legal

Not an official Minecraft product. Not affiliated with Mojang, Microsoft or FabricMC.
Game files belong to their respective owners. Offline play is allowed only on servers
whose owners permit it.

## License

[MIT](privacycraft/LICENSE)

---

<a name="русский"></a>
## Русский

**PCraft** — нативный macOS-лаунчер Minecraft 1.21.1 (обычная и Fabric) с интерфейсом на настоящем системном стекле (Liquid Glass). Без телеметрии, рекламы и аккаунтов: офлайн-ник, все файлы качаются только с официальных серверов Mojang/Fabric и проверяются по SHA-1. Языки: русский, английский, испанский — переключаются в Настройках.

Установка: скачайте `PCraft-2.1.0-mac.zip` из [Releases](../../releases), перетащите **PCraft.app** в /Applications, нужна Java 21+. Все данные — в `~/.privacraft`, ванильная папка `.minecraft` не трогается.

<a name="español"></a>
## Español

**PCraft** es un launcher nativo de Minecraft 1.21.1 (estándar y Fabric) para macOS con interfaz de cristal líquido (Liquid Glass). Sin telemetría, sin anuncios, sin cuentas: apodo sin conexión, todos los archivos se descargan solo de los servidores oficiales de Mojang/Fabric y se verifican con SHA-1. Idiomas: ruso, inglés y español, se cambian en Ajustes.

Instalación: descarga `PCraft-2.1.0-mac.zip` en [Releases](../../releases), arrastra **PCraft.app** a /Applications; se necesita Java 21+. Todos los datos viven en `~/.privacraft`.
