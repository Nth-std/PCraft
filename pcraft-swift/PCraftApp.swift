// PCraft — нативный macOS-лаунчер (SwiftUI + Liquid Glass) поверх Java-движка.
import SwiftUI
import AppKit

@main
struct PCraftApp: App {
    @NSApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate

    var body: some Scene {
        Window("PCraft", id: "main") {
            RootView()
        }
        .windowStyle(.hiddenTitleBar)
        .windowResizability(.contentSize)
    }
}

final class AppDelegate: NSObject, NSApplicationDelegate {
    func applicationShouldTerminateAfterLastWindowClosed(_ sender: NSApplication) -> Bool { true }
}

// --------------------------------------------------------------------- модель

private let configURL = FileManager.default.homeDirectoryForCurrentUser
    .appendingPathComponent(".privacraft/config.json")
private let engineDir = Bundle.main.resourceURL!.appendingPathComponent("engine")

struct PCConfig {
    var nickname: String = ""
    var profile: String = "fabric"
    var memoryMb: Int = 0
    var javaPath: String = ""
    var minimizeOnLaunch: Bool = false
    var extraArgs: String = ""
    var language: String = ""

    static func load() -> PCConfig {
        var c = PCConfig()
        if let data = try? Data(contentsOf: configURL),
           let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] {
            c.nickname = obj["nickname"] as? String ?? ""
            c.profile = obj["profile"] as? String ?? "fabric"
            c.memoryMb = obj["memoryMb"] as? Int ?? 0
            c.javaPath = obj["javaPath"] as? String ?? ""
            c.minimizeOnLaunch = obj["minimizeOnLaunch"] as? Bool ?? false
            c.extraArgs = obj["extraArgs"] as? String ?? ""
            c.language = obj["language"] as? String ?? ""
        }
        return c
    }

    func save() {
        let obj: [String: Any] = [
            "nickname": nickname, "profile": profile, "memoryMb": memoryMb,
            "javaPath": javaPath, "minimizeOnLaunch": minimizeOnLaunch, "extraArgs": extraArgs,
            "language": language,
        ]
        try? FileManager.default.createDirectory(at: configURL.deletingLastPathComponent(),
                                                 withIntermediateDirectories: true)
        if let data = try? JSONSerialization.data(withJSONObject: obj, options: [.prettyPrinted, .sortedKeys]) {
            try? data.write(to: configURL)
        }
    }
}

enum LaunchPhase: Equatable {
    case idle
    case preparing
    case running
    case failed(String)
    case done(Int)
}

private let mcGreen = Color(red: 0x55 / 255, green: 0xC9 / 255, blue: 0x5A / 255)

// ----------------------------------------------------------------- локализация

enum AppLanguage: String, CaseIterable {
    case ru = "ru", en = "en", es = "es"

    var label: String {
        switch self {
        case .ru: return "Русский"
        case .en: return "English"
        case .es: return "Español"
        }
    }
}

enum L10n {
    static var current: AppLanguage = .ru

    static func tr(_ key: String) -> String {
        tables[current]?[key] ?? tables[.en]?[key] ?? key
    }

    static func trf(_ key: String, _ args: String...) -> String {
        var s = tr(key)
        for (i, a) in args.enumerated() { s = s.replacingOccurrences(of: "\(i)", with: a) }
        return s
    }

    /// Русские статусные строки Java-движка → язык интерфейса.
    static func engine(_ ru: String) -> String {
        if let exact = engineMap[ru]?[current] { return exact }
        if ru.hasPrefix("Ищу Java") {
            return enginePrefixJava[current] ?? ru
        }
        return ru
    }

    private static let enginePrefixJava: [AppLanguage: String] = [
        .en: "Looking for Java",
        .es: "Buscando Java",
    ]

    private static let engineMap: [String: [AppLanguage: String]] = [
        "Готово к запуску": [.en: "Ready", .es: "Listo"],
        "Запускаю игру…": [.en: "Launching the game…", .es: "Iniciando el juego…"],
        "Проверяю библиотеки…": [.en: "Checking libraries…", .es: "Verificando bibliotecas…"],
        "Проверяю клиент игры…": [.en: "Checking game client…", .es: "Verificando el cliente del juego…"],
        "Проверяю манифест Mojang…": [.en: "Checking Mojang manifest…", .es: "Verificando el manifiesto de Mojang…"],
        "Распаковываю нативные библиотеки…": [.en: "Extracting native libraries…", .es: "Extrayendo bibliotecas nativas…"],
        "Собираю параметры запуска…": [.en: "Preparing launch parameters…", .es: "Preparando parámetros de inicio…"],
        "Некорректный ник (3–16 символов: A–Z, 0–9, _)": [.en: "Invalid nickname (3–16 characters: A–Z, 0–9, _)", .es: "Apodo no válido (3–16 caracteres: A–Z, 0–9, _)"],
    ]

    static let tables: [AppLanguage: [String: String]] = [
        .ru: [
            "status.preparing": "Подготовка…",
            "play": "Играть", "wait": "Подождите…", "running": "Игра запущена",
            "section.player": "Имя игрока", "section.version": "Версия игры",
            "card.vanilla.title": "1.21.1 · обычная",
            "card.vanilla.subtitle": "Официальная версия Mojang (release)",
            "card.fabric.title": "1.21.1 · Fabric",
            "card.fabric.subtitle": "Загрузчик модов Fabric · папка mods",
            "card.rust.title": "26.3 · Rust",
            "card.rust.subtitle": "Нативный Rust-клиент · без Java",
            "card.rust.badge": "Rust • beta",
            "err.rust": "Не удалось подготовить Rust-клиент Horizon",
            "alert.title": "Не удалось запустить игру", "alert.ok": "Понятно",
            "err.nick": "Ник должен быть 3–16 символов: A–Z, 0–9 и «_»",
            "err.java": "Java 21+ не найдена. Установите Temurin 21 (adoptium.net) или укажите путь в настройках.",
            "err.engine": "Движок завершился с кодом 0",
            "err.run": "Не удалось запустить движок: 0",
            "set.title": "Настройки",
            "set.stored": "Хранятся в ~/.privacraft/config.json",
            "set.memory": "Память для игры",
            "set.memory.auto": "Авто",
            "set.gb": "ГБ",
            "set.memory.hint": "«Авто» — подобрать по доступной памяти",
            "set.java": "Путь к Java (пусто — искать автоматически)",
            "set.extra": "Доп. аргументы игры",
            "set.minimize": "Сворачивать лаунчер после запуска игры",
            "set.cancel": "Отмена", "set.save": "Сохранить",
            "set.language": "Язык",
        ],
        .en: [
            "status.preparing": "Preparing…",
            "play": "Play", "wait": "Please wait…", "running": "Game running",
            "section.player": "Player name", "section.version": "Game version",
            "card.vanilla.title": "1.21.1 · Standard",
            "card.vanilla.subtitle": "Official Mojang release",
            "card.fabric.title": "1.21.1 · Fabric",
            "card.fabric.subtitle": "Fabric mod loader · mods folder",
            "card.rust.title": "26.3 · Rust",
            "card.rust.subtitle": "Native Rust client · no Java",
            "card.rust.badge": "Rust • beta",
            "err.rust": "Could not prepare the Horizon Rust client",
            "alert.title": "Could not launch the game", "alert.ok": "OK",
            "err.nick": "Nickname must be 3–16 characters: A–Z, 0–9 and “_”",
            "err.java": "Java 21+ not found. Install Temurin 21 (adoptium.net) or set the path in Settings.",
            "err.engine": "Engine exited with code 0",
            "err.run": "Failed to start the engine: 0",
            "set.title": "Settings",
            "set.stored": "Stored in ~/.privacraft/config.json",
            "set.memory": "Game memory",
            "set.memory.auto": "Auto",
            "set.gb": "GB",
            "set.memory.hint": "“Auto” — pick based on available RAM",
            "set.java": "Java path (empty — find automatically)",
            "set.extra": "Extra game arguments",
            "set.minimize": "Minimize launcher when the game starts",
            "set.cancel": "Cancel", "set.save": "Save",
            "set.language": "Language",
        ],
        .es: [
            "status.preparing": "Preparando…",
            "play": "Jugar", "wait": "Espera…", "running": "Juego en ejecución",
            "section.player": "Nombre del jugador", "section.version": "Versión del juego",
            "card.vanilla.title": "1.21.1 · Estándar",
            "card.vanilla.subtitle": "Versión oficial de Mojang (release)",
            "card.fabric.title": "1.21.1 · Fabric",
            "card.fabric.subtitle": "Cargador de mods Fabric · carpeta mods",
            "card.rust.title": "26.3 · Rust",
            "card.rust.subtitle": "Cliente Rust nativo · sin Java",
            "card.rust.badge": "Rust • beta",
            "err.rust": "No se pudo preparar el cliente Rust de Horizon",
            "alert.title": "No se pudo iniciar el juego", "alert.ok": "Entendido",
            "err.nick": "El apodo debe tener 3–16 caracteres: A–Z, 0–9 y «_»",
            "err.java": "Java 21+ no encontrada. Instala Temurin 21 (adoptium.net) o indica la ruta en Ajustes.",
            "err.engine": "El motor terminó con el código 0",
            "err.run": "No se pudo iniciar el motor: 0",
            "set.title": "Ajustes",
            "set.stored": "Se guardan en ~/.privacraft/config.json",
            "set.memory": "Memoria del juego",
            "set.memory.auto": "Auto",
            "set.gb": "GB",
            "set.memory.hint": "«Auto» — elegir según la RAM disponible",
            "set.java": "Ruta de Java (vacío — buscar automáticamente)",
            "set.extra": "Argumentos extra del juego",
            "set.minimize": "Minimizar el launcher al iniciar el juego",
            "set.cancel": "Cancelar", "set.save": "Guardar",
            "set.language": "Idioma",
        ],
    ]
}

@MainActor
final class LaunchModel: ObservableObject {
    @Published var nickname: String
    @Published var profile: String
    @Published var phase: LaunchPhase = .idle
    @Published var progress: Double = 0
    @Published var status: String = "Готов к запуску"
    @Published var showSettings = false
    @Published var language: AppLanguage = .ru

    private var process: Process?

    init() {
        let c = PCConfig.load()
        nickname = c.nickname
        profile = ["vanilla", "fabric", "rust"].contains(c.profile) ? c.profile : "fabric"
        language = AppLanguage(rawValue: c.language)
            ?? Locale.preferredLanguages.map { String($0.prefix(2)) }
                .lazy.compactMap(AppLanguage.init(rawValue:)).first
            ?? .en
        L10n.current = language
    }

    var busy: Bool { phase == .preparing || phase == .running }

    static func isValidNickname(_ s: String) -> Bool {
        let r = try! NSRegularExpression(pattern: "^[A-Za-z0-9_]{3,16}$")
        return r.firstMatch(in: s, range: NSRange(s.startIndex..., in: s)) != nil
    }

    func persist() {
        var c = PCConfig.load()
        c.nickname = nickname.trimmingCharacters(in: .whitespaces)
        c.profile = profile
        c.save()
    }

    func launch() {
        guard !busy else { return }
        let nick = nickname.trimmingCharacters(in: .whitespaces)
        guard LaunchModel.isValidNickname(nick) else {
            phase = .failed(L10n.tr("err.nick"))
            return
        }
        var c = PCConfig.load()
        c.nickname = nick
        c.profile = profile
        c.save()

        phase = .preparing
        progress = 0
        status = L10n.tr("status.preparing")

        if profile == "rust" {
            prepareHorizonThenLaunch(nick: nick)
            return
        }

        guard let java = LaunchModel.locateJava(custom: PCConfig.load().javaPath) else {
            phase = .failed(L10n.tr("err.java"))
            return
        }

        let p = Process()
        p.executableURL = java
        p.arguments = ["--exec", "java", "-cp",
                       engineDir.appendingPathComponent("PrivacyCraft.jar").path,
                       "privacraft.Main", "--headless", profile]
        start(p)
    }

    /// Rust-профиль: при первом запуске качает/проверяет всё через Java-движок
    /// (`--headless rust-prepare`), затем запускает нативный бинарник напрямую — без Java в игре.
    private func prepareHorizonThenLaunch(nick: String) {
        phase = .preparing
        progress = 0
        status = L10n.tr("status.preparing")

        let home = FileManager.default.homeDirectoryForCurrentUser
            .appendingPathComponent(".privacraft/horizon", isDirectory: true)
        let bin = home.appendingPathComponent("bin/Minecraft")
        let ready = home.appendingPathComponent(".prepared")

        var resDir: ObjCBool = false
        let hasRes = FileManager.default.fileExists(atPath: home.appendingPathComponent("resources").path, isDirectory: &resDir) && resDir.boolValue
        ensureGpuDiag(home: home)
        if FileManager.default.isExecutableFile(atPath: bin.path)
            && FileManager.default.isReadableFile(atPath: ready.path)
            && hasRes
            // Самолечение: дешёвая проверка ресурсов (~мс); провал -> пере-сборка ниже.
            && horizonResourcesOk(prepare: engineDir.appendingPathComponent("horizon/horizon-prepare").path,
                                  out: home.appendingPathComponent("resources").path) {
            startHorizon(bin: bin, nick: nick, home: home)
            return
        }
        guard let java = LaunchModel.locateJava(custom: PCConfig.load().javaPath) else {
            phase = .failed(L10n.tr("err.java"))
            return
        }
        let p = Process()
        p.executableURL = java
        p.arguments = ["--exec", "java", "-cp",
                       engineDir.appendingPathComponent("PrivacyCraft.jar").path,
                       "privacraft.Main", "--headless", "rust-prepare"]
        // Встроенные в .app бинарники Horizon: ни одного обращения к их серверам.
        p.environment = ProcessInfo.processInfo.environment.merging(
            ["PCRAFT_HORIZON_BUNDLE": Bundle.main.resourceURL!
                .appendingPathComponent("engine/horizon").path]) { _, new in new }
        let out = Pipe()
        p.standardOutput = out
        p.standardError = out
        self.process = p
        let lb = LineBuffer { [weak self] line in
            Task { @MainActor in self?.handlePrepareLine(line) }
        }
        out.fileHandleForReading.readabilityHandler = { fh in
            let d = fh.availableData
            if d.isEmpty { fh.readabilityHandler = nil; return }
            lb.feed(d)
        }
        do {
            try p.run()
        } catch {
            phase = .failed(L10n.trf("err.run", error.localizedDescription))
            return
        }
        DispatchQueue.global(qos: .userInitiated).async {
            p.waitUntilExit()
            let code = p.terminationStatus
            Task { @MainActor in
                self.process = nil
                guard self.busy else { return }
                if code != 0 {
                    self.phase = .failed(L10n.tr("err.rust"))
                    self.status = "Ошибка запуска"
                    return
                }
                if FileManager.default.isExecutableFile(atPath: bin.path) {
                    self.startHorizon(bin: bin, nick: nick, home: home)
                } else {
                    self.phase = .failed(L10n.tr("err.rust"))
                }
            }
        }
    }

    private func handlePrepareLine(_ raw: String) {
        guard busy else { return }
        if raw.hasPrefix("PC_PROGRESS ") {
            let parts = raw.dropFirst("PC_PROGRESS ".count).split(separator: " ", maxSplits: 1)
            if let pct = Double(parts.first ?? "") {
                progress = min(100, pct)
                if parts.count > 1 { status = L10n.engine(String(parts[1])) }
            }
        } else if raw.hasPrefix("PC_ERROR") {
            phase = .failed(String(raw.dropFirst("PC_ERROR ".count)))
            status = "Ошибка запуска"
        }
    }

    /// Дешёвая проверка целостности ресурсов Horizon: файлы на месте и актуальны (~мс, без Java).
    private func horizonResourcesOk(prepare: String, out: String) -> Bool {
        guard FileManager.default.isExecutableFile(atPath: prepare) else { return false }
        let p = Process()
        p.executableURL = URL(fileURLWithPath: prepare)
        p.arguments = ["--check", "--output", out]
        p.standardOutput = Pipe()
        p.standardError = Pipe()
        do { try p.run() } catch { return false }
        p.waitUntilExit()
        return p.terminationStatus == 0
    }

    /// Сохраняем GPU-диагностику машины (для поддержки при артефактах рендера).
    private func ensureGpuDiag(home: URL) {
        let dest = home.appendingPathComponent("gpu-diag.json")
        guard !FileManager.default.fileExists(atPath: dest.path) else { return }
        DispatchQueue.global(qos: .utility).async {
            let bin = engineDir.appendingPathComponent("horizon/horizon-client")
            guard FileManager.default.isExecutableFile(atPath: bin.path) else { return }
            let p = Process()
            p.executableURL = bin
            p.arguments = ["--gpu-diag"]
            let out = Pipe()
            p.standardOutput = out
            p.standardError = Pipe()
            try? p.run()
            let d = out.fileHandleForReading.readDataToEndOfFile()
            try? d.write(to: dest)
        }
    }

    private func startHorizon(bin: URL, nick: String, home: URL) {
        let gameDir = home.appendingPathComponent("game", isDirectory: true)
        let resources = home.appendingPathComponent("resources", isDirectory: true)
        try? FileManager.default.createDirectory(at: gameDir, withIntermediateDirectories: true)
        let p = Process()
        p.executableURL = bin
        var args = ["--name", nick, "--game-dir", gameDir.path, "--home", home.path]
        var resDir2: ObjCBool = false
        if FileManager.default.fileExists(atPath: resources.path, isDirectory: &resDir2) && resDir2.boolValue {
            args.append(contentsOf: ["--resources", resources.path])
        }
        p.arguments = args
        var env = ProcessInfo.processInfo.environment
        env["HORIZON_TELEMETRY_URL"] = "off"
        env["HORIZON_NO_HEARTBEAT"] = "1"
        // Заголовок окна: подменяем "Horizon" на "Minecraft" лёгким хуком setTitle:
        let fixLib = Bundle.main.resourceURL!.appendingPathComponent("engine/horizon/libTitleFix.dylib").path
        if FileManager.default.fileExists(atPath: fixLib) {
            env["DYLD_INSERT_LIBRARIES"] = fixLib
        }
        p.environment = env
        start(p, isHorizon: true)
    }

    private func start(_ p: Process, isHorizon: Bool = false) {
        let out = Pipe()
        let err = Pipe()
        p.standardOutput = out
        p.standardError = err
        p.terminationHandler = { [weak self] proc in
            Task { @MainActor in
                guard let self else { return }
                self.process = nil
                if self.phase == .preparing {
                    self.phase = .failed(L10n.trf("err.engine", String(proc.terminationStatus)))
                    self.status = "Ошибка запуска"
                } else if isHorizon {
                    let code = Int(proc.terminationStatus)
                    self.phase = .done(code)
                    self.progress = 0
                    self.status = code == 0 ? "Игра закрыта" : "Игра завершилась с кодом \(code)"
                }
            }
        }
        self.process = p

        let lb = LineBuffer { [weak self] line in
            Task { @MainActor in self?.handleEngineLine(line) }
        }
        out.fileHandleForReading.readabilityHandler = { fh in
            let d = fh.availableData
            if d.isEmpty { fh.readabilityHandler = nil; return }
            lb.feed(d)
        }
        err.fileHandleForReading.readabilityHandler = { fh in
            if fh.availableData.isEmpty { fh.readabilityHandler = nil }
        }

        do {
            try p.run()
            if isHorizon {
                phase = .running
                progress = 100
                status = L10n.tr("running")
                if PCConfig.load().minimizeOnLaunch {
                    NSApp.windows.first?.miniaturize(nil)
                }
            }
        } catch {
            phase = .failed(L10n.trf("err.run", error.localizedDescription))
            status = "Ошибка запуска"
        }
    }

    private func handleEngineLine(_ raw: String) {
        guard busy else { return }
        if raw.hasPrefix("PC_PROGRESS ") {
            let body = raw.dropFirst("PC_PROGRESS ".count)
            let parts = body.split(separator: " ", maxSplits: 1)
            if let pct = Double(parts.first ?? "") {
                progress = min(100, pct)
                if parts.count > 1 { status = L10n.engine(String(parts[1])) }
            }
        } else if raw.hasPrefix("PC_LAUNCHED") {
            phase = .running
            progress = 100
            status = L10n.tr("running")
            if PCConfig.load().minimizeOnLaunch {
                NSApp.windows.first?.miniaturize(nil)
            }
        } else if raw.hasPrefix("PC_EXIT") {
            let code = Int(raw.dropFirst("PC_EXIT ".count)) ?? 0
            phase = .done(code)
            progress = 0
            status = code == 0 ? "Игра закрыта" : "Игра завершилась с кодом \(code)"
        } else if raw.hasPrefix("PC_ERROR") {
            let msg = String(raw.dropFirst("PC_ERROR ".count))
            phase = .failed(msg)
            status = "Ошибка запуска"
        }
    }

    private static func locateJava(custom: String) -> URL? {
        var candidates: [String] = []
        if !custom.isEmpty { candidates.append(custom) }
        candidates += [
            "/usr/libexec/java_home",
            "/opt/homebrew/opt/openjdk@21/bin/java",
            "/opt/homebrew/opt/openjdk/bin/java",
            "/opt/homebrew/bin/java",
            "/usr/local/bin/java",
            "/usr/bin/java",
        ]
        for path in candidates {
            guard FileManager.default.isExecutableFile(atPath: path) else { continue }
            if path == "/usr/libexec/java_home" {
                let p = Process()
                p.executableURL = URL(fileURLWithPath: path)
                p.arguments = ["--exec", "java", "-version"]
                let pipe = Pipe()
                p.standardOutput = pipe
                p.standardError = pipe
                do {
                    try p.run()
                    p.waitUntilExit()
                    if p.terminationStatus == 0 { return URL(fileURLWithPath: path) }
                } catch { continue }
            } else {
                return URL(fileURLWithPath: path)
            }
        }
        return nil
    }
}

/// Накопитель строк из stdout движка.
private final class LineBuffer {
    private var data = Data()
    private let onLine: (String) -> Void

    init(onLine: @escaping (String) -> Void) { self.onLine = onLine }

    func feed(_ chunk: Data) {
        data.append(chunk)
        while let i = data.firstIndex(of: 0x0A) {
            let line = String(data: data[..<i], encoding: .utf8) ?? ""
            data.removeSubrange(...i)
            if !line.isEmpty { onLine(line) }
        }
    }
}

// --------------------------------------------------------------------- стекло

/// Настоящее системное стекло (Liquid Glass, NSGlassEffectView) под содержимым.
struct GlassSurface: NSViewRepresentable {
    var tint: NSColor?
    var interactive: Bool
    var cornerRadius: CGFloat
    var style: NSGlassEffectView.Style = .regular

    func makeNSView(context: Context) -> NSGlassEffectView {
        let v = GlassView()
        v.cornerRadius = cornerRadius
        apply(to: v)
        return v
    }

    /// Стекло — только фон: мышь всегда проходит к SwiftUI-контролам выше.
    private class GlassView: NSGlassEffectView {
        override func hitTest(_ point: NSPoint) -> NSView? { nil }
    }

    func updateNSView(_ v: NSGlassEffectView, context: Context) { apply(to: v) }

    private func apply(to v: NSGlassEffectView) {
        v.style = style
        v.tintColor = tint
        if #available(macOS 27.0, *) { v.effectIsInteractive = false }
    }
}

extension View {
    func glassSurface(tint: Color? = nil, interactive: Bool = true,
                      radius: CGFloat, style: NSGlassEffectView.Style = .regular) -> some View {
        background(
            GlassSurface(tint: tint.map { NSColor($0) }, interactive: interactive,
                         cornerRadius: radius, style: style)
        )
    }
}

/// Размытие рабочего стола под окном — базовое «стекло» всего окна.
struct GlassBackground: NSViewRepresentable {
    func makeNSView(context: Context) -> NSVisualEffectView {
        let v = NSVisualEffectView()
        v.material = .underWindowBackground
        v.blendingMode = .behindWindow
        v.state = .active
        return v
    }
    func updateNSView(_ v: NSVisualEffectView, context: Context) {}
}

/// Прозрачное окно под стекло.
struct WindowSetup: NSViewRepresentable {
    func makeNSView(context: Context) -> NSView {
        let v = NSView()
        DispatchQueue.main.async {
            guard let w = v.window else { return }
            w.isOpaque = false
            w.backgroundColor = .clear
            w.titlebarAppearsTransparent = true
            w.isMovableByWindowBackground = true
        }
        return v
    }
    func updateNSView(_ v: NSView, context: Context) {}
}

// --------------------------------------------------------------------- UI

struct RootView: View {
    @StateObject var model = LaunchModel()
    @State private var nickDraft = ""

    var body: some View {
        ZStack {
            GlassBackground().ignoresSafeArea()
            content
        }
        .background(WindowSetup())
        .frame(width: 480, height: 588)
        .sheet(isPresented: $model.showSettings) {
            SettingsView(model: model)
        }
        .alert("Не удалось запустить игру",
               isPresented: Binding(
                   get: { if case .failed = model.phase { return true }; return false },
                   set: { _ in model.phase = .idle }))
        {
            Button("Понятно", role: .cancel) {}
        } message: {
            if case .failed(let msg) = model.phase { Text(msg) } else { Text("") }
        }
        .onAppear { nickDraft = model.nickname }
    }

    private var content: some View {
        VStack(alignment: .leading, spacing: 0) {
            header
            Spacer().frame(height: 30)
            section(L10n.tr("section.player"))
            nickField
            sectionSpacer
            section(L10n.tr("section.version"))
            versionCards
            sectionSpacer
            playButton
            progressSection
            Spacer()
                .frame(maxWidth: .infinity)
                .gesture(WindowDragGesture())
        }
        .padding(.horizontal, 28)
        .padding(.top, 26)
        .padding(.bottom, 18)
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private var header: some View {
        HStack(alignment: .center) {
            VStack(alignment: .leading, spacing: 3) {
                Text("PCraft")
                    .font(.system(size: 34, weight: .bold, design: .rounded))
                    .foregroundStyle(.primary)
                Text("Minecraft 1.21.1")
                    .font(.system(size: 12, weight: .medium))
                    .foregroundStyle(.secondary)
            }
            Spacer()
            Button {
                model.showSettings = true
            } label: {
                Image(systemName: "gearshape")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(.secondary)
                    .frame(width: 36, height: 36)
            }
            .buttonStyle(.plain)
            .glassSurface(radius: 18)
            .disabled(model.busy)
            .help(L10n.tr("set.title"))
        }
        .gesture(WindowDragGesture())
    }

    private var nickField: some View {
        TextField("Steve", text: Binding(
            get: { nickDraft },
            set: { nickDraft = $0; model.nickname = $0; model.persist() }))
        .textFieldStyle(.plain)
        .font(.system(size: 15, weight: .medium))
        .padding(.horizontal, 15)
        .padding(.vertical, 12)
        .glassSurface(radius: 14)
        .disabled(model.busy)
    }

    private var versionCards: some View {
        VStack(spacing: 10) {
            versionCard(id: "vanilla", title: L10n.tr("card.vanilla.title"),
                        subtitle: L10n.tr("card.vanilla.subtitle"))
            versionCard(id: "fabric", title: L10n.tr("card.fabric.title"),
                        subtitle: L10n.tr("card.fabric.subtitle"))
            versionCard(id: "rust", title: L10n.tr("card.rust.title"),
                        subtitle: L10n.tr("card.rust.subtitle"),
                        badge: L10n.tr("card.rust.badge"))
        }
    }

    private func versionCard(id: String, title: String, subtitle: String, badge: String? = nil) -> some View {
        let selected = model.profile == id
        return Button {
            model.profile = id
            model.persist()
        } label: {
            HStack(spacing: 12) {
                VStack(alignment: .leading, spacing: 3) {
                    HStack(spacing: 8) {
                        Text(title)
                            .font(.system(size: 15, weight: .semibold))
                            .foregroundStyle(.primary)
                        if let badge {
                            Text(badge)
                                .font(.system(size: 10, weight: .bold))
                                .foregroundStyle(.white)
                                .padding(.horizontal, 9)
                                .padding(.vertical, 3)
                                .background(
                                    LinearGradient(
                                        colors: [Color(red: 0.56, green: 0.36, blue: 0.96),
                                                 Color(red: 0.95, green: 0.38, blue: 0.68)],
                                        startPoint: .leading, endPoint: .trailing
                                    ),
                                    in: Capsule()
                                )
                        }
                    }
                    Text(subtitle)
                        .font(.system(size: 12))
                        .foregroundStyle(.secondary)
                }
                Spacer()
                Image(systemName: selected ? "checkmark.circle.fill" : "circle")
                    .font(.system(size: 19, weight: .medium))
                    .foregroundStyle(selected ? mcGreen : Color.secondary.opacity(0.5))
                    .symbolRenderingMode(.hierarchical)
            }
            .padding(.horizontal, 17)
            .padding(.vertical, 14)
            .frame(maxWidth: .infinity, alignment: .leading)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .glassSurface(tint: selected ? mcGreen.opacity(0.16) : nil, radius: 18)
        .overlay(
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .strokeBorder(selected ? mcGreen.opacity(0.9) : .clear, lineWidth: 1.5)
        )
        .disabled(model.busy)
        .accessibilityAddTraits(selected ? [.isSelected] : [])
    }

    private var playButton: some View {
        let running = model.phase == .running
        return Button {
            model.launch()
        } label: {
            HStack(spacing: 8) {
                if model.phase == .preparing {
                    ProgressView().controlSize(.small).tint(.white)
                } else {
                    Image(systemName: running ? "stop.fill" : "play.fill")
                        .font(.system(size: 15, weight: .bold))
                }
                Text(running ? L10n.tr("running") : model.busy ? L10n.tr("wait") : L10n.tr("play"))
                    .font(.system(size: 17, weight: .bold))
            }
            .foregroundStyle(.white)
            .frame(maxWidth: .infinity, minHeight: 54)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .glassSurface(tint: running ? Color.red.opacity(0.6) : mcGreen.opacity(0.68), radius: 27)
        .shadow(color: running ? Color.red.opacity(0.35) : mcGreen.opacity(model.busy ? 0.15 : 0.4), radius: 16, y: 4)
        .disabled(model.busy)
        .padding(.top, 6)
    }

    @ViewBuilder
    private var progressSection: some View {
        if model.busy || model.progress > 0 {
            VStack(alignment: .leading, spacing: 8) {
                ProgressView(value: model.progress, total: 100)
                    .progressViewStyle(.linear)
                    .tint(mcGreen)
                if model.phase == .preparing {
                    Text(model.status)
                        .font(.system(size: 12, weight: .medium))
                        .foregroundStyle(.secondary)
                }
            }
            .padding(.top, 18)
        }
    }

    private func section(_ title: String) -> some View {
        Text(title.uppercased())
            .font(.system(size: 11, weight: .bold))
            .foregroundStyle(Color.secondary.opacity(0.85))
            .padding(.bottom, 8)
    }

    private var sectionSpacer: some View { Spacer().frame(height: 26) }
}

// ------------------------------------------------------------------ настройки

struct SettingsView: View {
    @ObservedObject var model: LaunchModel
    @State private var memoryMb: Int = 0
    @State private var javaPath: String = ""
    @State private var minimize: Bool = false
    @State private var extraArgs: String = ""
    @State private var lang: AppLanguage = .ru
    @Environment(\.dismiss) private var dismiss

    private var memoryOptions: [(String, Int)] {
        [(L10n.tr("set.memory.auto"), 0)]
            + [2048, 3072, 4096, 6144, 8192].map { ("\($0 / 1024) \(L10n.tr("set.gb"))", $0) }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            Text(L10n.tr("set.title"))
                .font(.system(size: 21, weight: .bold))
            Text(L10n.tr("set.stored"))
                .font(.system(size: 11))
                .foregroundStyle(.secondary)

            VStack(alignment: .leading, spacing: 8) {
                Text(L10n.tr("set.language"))
                    .font(.system(size: 12, weight: .semibold))
                HStack(spacing: 8) {
                    ForEach(AppLanguage.allCases, id: \.rawValue) { l in
                        Button {
                            lang = l
                        } label: {
                            Text(l.label)
                                .font(.system(size: 12, weight: .semibold))
                                .padding(.horizontal, 15)
                                .padding(.vertical, 8)
                        }
                        .buttonStyle(.plain)
                        .glassSurface(tint: lang == l ? mcGreen.opacity(0.25) : nil, radius: 15)
                    }
                }
            }

            VStack(alignment: .leading, spacing: 8) {
                Text(L10n.tr("set.memory"))
                    .font(.system(size: 12, weight: .semibold))
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(memoryOptions, id: \.1) { label, mb in
                            Button {
                                memoryMb = mb
                            } label: {
                                Text(label)
                                    .font(.system(size: 12, weight: .semibold))
                                    .padding(.horizontal, 15)
                                    .padding(.vertical, 8)
                            }
                            .buttonStyle(.plain)
                            .glassSurface(tint: memoryMb == mb ? mcGreen.opacity(0.25) : nil, radius: 15)
                        }
                    }
                }
                Text(L10n.tr("set.memory.hint"))
                    .font(.system(size: 11))
                    .foregroundStyle(.secondary)
            }

            VStack(alignment: .leading, spacing: 6) {
                Text(L10n.tr("set.java"))
                    .font(.system(size: 12, weight: .semibold))
                TextField("/Library/Java/…/bin/java", text: $javaPath)
                    .textFieldStyle(.plain)
                    .font(.system(size: 13))
                    .padding(.horizontal, 12)
                    .padding(.vertical, 9)
                    .glassSurface(interactive: false, radius: 12)
            }

            VStack(alignment: .leading, spacing: 6) {
                Text(L10n.tr("set.extra"))
                    .font(.system(size: 12, weight: .semibold))
                TextField("-XX:+UseG1GC …", text: $extraArgs)
                    .textFieldStyle(.plain)
                    .font(.system(size: 13))
                    .padding(.horizontal, 12)
                    .padding(.vertical, 9)
                    .glassSurface(interactive: false, radius: 12)
            }

            Toggle(L10n.tr("set.minimize"), isOn: $minimize)
                .font(.system(size: 13))

            HStack(spacing: 10) {
                Spacer()
                Button(L10n.tr("set.cancel")) { dismiss() }
                    .keyboardShortcut(.cancelAction)
                Button(L10n.tr("set.save")) { save() }
                    .keyboardShortcut(.defaultAction)
                    .glassSurface(tint: mcGreen.opacity(0.55), radius: 16)
            }
            .padding(.top, 4)
        }
        .padding(26)
        .frame(width: 460)
        .onAppear {
            let c = PCConfig.load()
            memoryMb = c.memoryMb
            javaPath = c.javaPath
            minimize = c.minimizeOnLaunch
            extraArgs = c.extraArgs
            lang = model.language
        }
    }

    private func save() {
        var c = PCConfig.load()
        c.memoryMb = memoryMb
        c.javaPath = javaPath.trimmingCharacters(in: .whitespaces)
        c.minimizeOnLaunch = minimize
        c.extraArgs = extraArgs
        c.nickname = model.nickname.trimmingCharacters(in: .whitespaces)
        c.profile = model.profile
        c.language = lang.rawValue
        c.save()
        model.language = lang
        L10n.current = lang
        dismiss()
    }
}
