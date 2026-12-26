# PCraft

**A native macOS Minecraft launcher with a Liquid Glass UI.**

English · [Русский](#русский) · [Español](#español)

![PCraft](docs/screenshot.png)

PCraft is a small, privacy-friendly launcher for Minecraft **1.21.1** (vanilla and Fabric) — and for **26.3 on Rust**: the third version card runs a native Rust client, so that edition needs no Java at all.
The interface is built with SwiftUI and [NSGlassEffectView](https://developer.apple.com/documentation/appkit/nsglasseffectview) — real system glass, not a bitmap imitation.
The download & launch engine is written in Java and runs headlessly inside the app bundle.

## Features

- 🪟 **Liquid Glass UI on macOS, native flat UI on Windows** — the same design, no telemetry, no ads, no logos on screen
- 🌍 **RU / EN / ES localization** — switch in Settings → Language
- 🎮 **Vanilla & Fabric** profiles for Minecraft 1.21.1
- 🦀 **Rust edition 26.3** — a native client, zero Java in the game; sounds, textures and the world generator work out of the box
- 🗂 **Any version, 1.0 → 26.4.1** — the Standard and Fabric cards open a live Mojang catalog (releases, snapshots, old betas) with search; the chosen version downloads on Play and launches right away. New Minecraft releases appear on their own — no launcher update needed
- 👤 **Offline nickname** — play on servers with `online-mode=false`
- ⚙️ **Settings**: game memory, Java path, extra JVM arguments, minimize-on-launch
- 🔒 All files are downloaded **only from official Mojang and Fabric servers** and verified by SHA-1
- 📦 Everything lives in `~/.privacraft` — the vanilla `.minecraft` folder is never touched

## Requirements

| | |
|---|---|
| macOS | 27.0 or newer (Apple Silicon) |
| Windows | 10/11, x64 or ARM64 — Java 21+ required ([Adoptium](https://adoptium.net)) |
| Java | 21+ for 1.21.1; **not required for the Rust edition on macOS** (engine itself compiles for Java 17+) |
| Disk | ~1 GB for game files on first run |

## Install

**macOS**

1. Grab `PCraft-2.4.0-mac.zip` from [Releases](../../releases).
2. Unzip and drag **PCraft.app** into **/Applications**.
3. Enter your nickname, pick a version, hit **Play**.

**Windows**

1. Grab `PCraft-2.4.0-win.zip` from [Releases](../../releases) and unzip it anywhere.
2. Install Java 21+ ([Adoptium](https://adoptium.net), Temurin 21 or newer) — the launcher finds it automatically; `PCraft.bat` will show a hint if Java is missing.
3. Run **PCraft.bat**. Enter your nickname, pick a version, hit **Play**.

> The same UI as on macOS, just without the glass transparency. All data lives in `%USERPROFILE%\.privacraft`; the vanilla `.minecraft` folder is never touched. Logs: `%USERPROFILE%\.privacraft\logs`.

> The app is not code-signed. It is built locally from open sources, so macOS will run it without prompts as long as you don't re-download it through a browser quarantine.

Found a bug? [Open a bug report](../../issues/new?template=bug_report.yml) — the form walks you through everything (English or Russian).

## Build from source

**Java engine** (JDK 17+ required to compile):

```bash
cd privacycraft
bash build.sh          # produces release/PrivacyCraft.jar + .icns
```

> Horizon binaries (162 MB) are **not stored in git** — they ship inside the release zip. Building locally without them still works: `build_pcraft.sh` just skips bundling, and on first Rust launch the engine downloads the signed binaries instead (see the Rust edition section).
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


## Rust edition (Horizon, 26.3) — auto-download

Third card in the UI: **26.3 · Rust**. The native client is installed as `Minecraft`, so the window and the menu bar just say Minecraft. On first launch PCraft itself downloads and verifies:

1. **Bundled binaries** (`horizon-client`, `horizon-prepare`) shipped inside `PCraft.app` and verified by pinned SHA-256 — **no connection to Horizon or GitHub at runtime**. As a fallback only, `PCRAFT_HORIZON_MIRROR` can point to a self-hosted mirror of `horizon-macos-arm64.zip` + `SHA256SUMS` + `SHA256SUMS.sig` (still verified with Horizon's embedded Ed25519 keys).
2. Minecraft 26.3 client/server jars, version JSON, assets and libraries from official Mojang endpoints, verified against SHA-1 pinned in `research-lock.json` (reuses the `~/.privacraft` cache).
3. Runs `horizon-prepare assemble` + `sounds` with the bundled `horizon-facts-26.3.zip` — **no Java at any stage of the Rust edition** — then starts the native client directly — no JVM in the running game.

Your nickname is passed via `--name` (Horizon's built-in offline mode); data lives in `~/.privacraft/horizon`, `.minecraft` is untouched. Telemetry and the "I'm playing" ping are disabled (`HORIZON_TELEMETRY_URL=off`, `HORIZON_NO_HEARTBEAT=1`).

Horizon is licensed **GNU LGPL-3.0-or-later** — see [LICENSE-Horizon](LICENSE-Horizon) (the same file ships inside `PCraft.app` at `Resources/engine/horizon/LICENSE`). PCraft's own code stays MIT. Not an official Horizon or Minecraft product.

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

PCraft — [MIT](LICENSE). The bundled Horizon Rust client — [GNU LGPL-3.0-or-later](LICENSE-Horizon).

---

<a name="русский"></a>
## Русский

**PCraft** — лаунчер Minecraft для macOS и Windows: 1.21.1 (обычная и Fabric) и 26.3 на нативном Rust-клиенте — для Rust-версии на Mac Java не нужна вообще. На Mac интерфейс — настоящее системное стекло (Liquid Glass), на Windows — тот же дизайн без прозрачности. Без телеметрии, рекламы и аккаунтов: офлайн-ник, все файлы качаются только с официальных серверов Mojang/Fabric и проверяются по SHA-1. Языки: русский, английский, испанский — переключаются в Настройках.

Установка: скачайте `PCraft-2.4.0-mac.zip` (Mac) или `PCraft-2.4.0-win.zip` (Windows, нужен Java 21+ с [adoptium.net](https://adoptium.net), запуск — **PCraft.bat**) из [Releases](../../releases); на Mac перетащите **PCraft.app** в /Applications, Java 21+ нужна только для 1.21.1; Rust-версия (Horizon, LGPL-3.0) на Mac работает без Java. Все данные — в `~/.privacraft` (в Windows — `%USERPROFILE%\.privacraft`), ванильная папка `.minecraft` не трогается. Нашли баг? [Сообщите об ошибке](../../issues/new?template=bug_report.yml) — форма всё подскажет.

<a name="español"></a>
## Español

**PCraft** es un launcher de Minecraft (1.21.1: estándar y Fabric, más 26.3 en Rust — cliente nativo, sin Java en Mac) para macOS y Windows; en Mac, con interfaz de cristal líquido (Liquid Glass), en Windows el mismo diseño sin transparencia. Sin telemetría, sin anuncios, sin cuentas: apodo sin conexión, todos los archivos se descargan solo de los servidores oficiales de Mojang/Fabric y se verifican con SHA-1. Idiomas: ruso, inglés y español, se cambian en Ajustes.

Instalación: descarga `PCraft-2.4.0-mac.zip` o `PCraft-2.4.0-win.zip` (Windows necesita Java 21+, ejecuta **PCraft.bat**) en [Releases](../../releases), arrastra **PCraft.app** a /Applications; se necesita Java 21+ solo para 1.21.1; la versión Rust (Horizon, LGPL-3.0) funciona sin Java en Mac. Todos los datos viven en `~/.privacraft`. ¿Encontraste un error? [Repórtalo aquí](../../issues/new?template=bug_report.yml).
