package privacraft;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Ядро лаунчера: получает официальные манифесты, скачивает и проверяет файлы,
 * собирает командную строку и запускает игру.
 *
 * Всё хранится в ~/.privacraft:
 *   minecraft/  — игровая папка (saves, options.txt, mods, логи)
 *   libraries/  — библиотеки
 *   assets/     — ресурсы
 *   versions/   — клиент 1.21.1.jar
 *   natives/    — распакованные нативные библиотеки
 *   meta/       — кэш манифестов
 *   logs/       — журналы запусков
 */
public final class Game {
    /** Игровая версия; переопределяется аргументом --version (выбор версии в UI PCraft). */
    public static String MC_VERSION = "1.21.1";
    public static final String LAUNCHER_VERSION = "1.0.0";

    public static final String PROFILE_VANILLA = "vanilla";
    public static final String PROFILE_FABRIC = "fabric";
    public static final String PROFILE_RUST = "rust";

    /** Поддерживаемые профили: обычная, Fabric, Rust (Horizon). */
    public static boolean isValidProfile(String p) {
        return PROFILE_VANILLA.equals(p) || PROFILE_FABRIC.equals(p) || PROFILE_RUST.equals(p);
    }

    static final String MANIFEST_URL = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";
    static final String ASSET_BASE = "https://resources.download.minecraft.net/";
    static final String FABRIC_META = "https://meta.fabricmc.net";

    public static final Path ROOT = Paths.get(System.getProperty("user.home"), ".privacraft");
    public static final Path GAME_DIR = ROOT.resolve("minecraft");
    public static final Path LIB_DIR = ROOT.resolve("libraries");
    public static final Path ASSETS_DIR = ROOT.resolve("assets");
    public static final Path META_DIR = ROOT.resolve("meta");
    public static final Path VERSIONS_DIR = ROOT.resolve("versions");
    public static final Path NATIVES_DIR = ROOT.resolve("natives");
    public static final Path LOGS_DIR = ROOT.resolve("logs");

    private Game() {}

    // ------------------------------------------------------------------ UI-хук

    public interface Ui {
        void log(String text);
        default void progress(int percent, String status) {}
        default void gameLog(String line) {}
        default void gameExit(int code) {}
    }

    public static final class Plan {
        public final List<String> command;
        public final Path workDir;
        public final String versionName;
        public final String javaVersion;

        Plan(List<String> command, Path workDir, String versionName, String javaVersion) {
            this.command = command;
            this.workDir = workDir;
            this.versionName = versionName;
            this.javaVersion = javaVersion;
        }
    }

    public static String profileName(String profile) {
        return PROFILE_FABRIC.equals(profile) ? MC_VERSION + " Fabric" : MC_VERSION;
    }

    public static boolean isValidNickname(String nick) {
        return nick != null && nick.matches("[A-Za-z0-9_]{3,16}");
    }

    // ------------------------------------------------------------ манифесты

    static JsonObject fetchJsonCached(Path cache, String url, long ttlMs) throws Exception {
        if (Files.isRegularFile(cache)) {
            long age = System.currentTimeMillis() - Files.getLastModifiedTime(cache).toMillis();
            try {
                JsonObject cached = Json.parse(cache);
                if (age >= 0 && age < ttlMs) return cached;
            } catch (Exception ignored) {}
        }
        try {
            String body = Net.getString(url);
            JsonObject fresh = JsonParser.parseString(body).getAsJsonObject();
            Json.write(cache, fresh);
            return fresh;
        } catch (Exception e) {
            if (Files.isRegularFile(cache)) {
                try { return Json.parse(cache); } catch (Exception ignored) {}
            }
            throw e;
        }
    }

    static JsonObject manifest(Ui ui) throws Exception {
        return fetchJsonCached(META_DIR.resolve("version_manifest_v2.json"), MANIFEST_URL, 60L * 60 * 1000);
    }

    static JsonObject vanillaMeta(Ui ui) throws Exception {
        Path dest = META_DIR.resolve("version-" + MC_VERSION + ".json");
        String url = null, sha1 = null, size = null;
        for (JsonElement el : Json.arr(manifest(ui).get("versions"))) {
            JsonObject v = Json.obj(el);
            if (MC_VERSION.equals(Json.str(v, "id", ""))) {
                url = Json.str(v, "url", null);
                sha1 = Json.str(v, "sha1", null);
                size = Json.str(v, "size", null);
                break;
            }
        }
        if (url == null) throw new IOException("В манифесте Mojang не найдена версия " + MC_VERSION);

        if (Files.isRegularFile(dest) && sha1 != null) {
            try {
                if (sha1.equalsIgnoreCase(Net.sha1(dest))) return Json.parse(dest);
            } catch (Exception ignored) {}
        }
        ui.log("Загружаю описание версии " + MC_VERSION + " с piston-meta.mojang.com…");
        Net.download(url, dest, sha1, size, true);
        return Json.parse(dest);
    }

    static JsonObject fabricMeta(Ui ui) throws Exception {
        Path cache = META_DIR.resolve("fabric-profile-" + MC_VERSION + ".json");
        long ttl = 24L * 60 * 60 * 1000;
        if (Files.isRegularFile(cache)) {
            try {
                JsonObject cached = Json.parse(cache);
                long saved = cached.has("savedAt") ? cached.get("savedAt").getAsLong() : 0;
                if (System.currentTimeMillis() - saved < ttl) return Json.obj(cached.get("profile"));
            } catch (Exception ignored) {}
        }
        try {
            ui.log("Проверяю версии Fabric Loader (meta.fabricmc.net)…");
            String listBody = Net.getString(FABRIC_META + "/v2/versions/loader/" + MC_VERSION);
            JsonArray list = JsonParser.parseString(listBody).getAsJsonArray();
            if (list.size() == 0) throw new IOException("Fabric не предлагает загрузчик для " + MC_VERSION);
            String loader = Json.str(Json.obj(Json.obj(list.get(0)).get("loader")), "version", null);
            ui.log("Актуальный Fabric Loader: " + loader);

            String profileBody = Net.getString(FABRIC_META + "/v2/versions/loader/" + MC_VERSION + "/" + loader + "/profile/json");
            JsonObject profile = JsonParser.parseString(profileBody).getAsJsonObject();
            JsonObject wrapper = new JsonObject();
            wrapper.addProperty("savedAt", System.currentTimeMillis());
            wrapper.addProperty("loader", loader);
            wrapper.add("profile", profile);
            Json.write(cache, wrapper);
            return profile;
        } catch (Exception e) {
            if (Files.isRegularFile(cache)) {
                ui.log("Не удалось обновить данные Fabric (" + e.getMessage() + "), беру сохранённые.");
                return Json.obj(Json.parse(cache).get("profile"));
            }
            throw new IOException("Не удалось получить данные Fabric: " + e.getMessage(), e);
        }
    }

    static final class Resolved {
        JsonObject vanilla;
        JsonObject child;
        String mainClass;
        String versionName;
        final List<JsonObject> libraries = new ArrayList<>();
    }

    static Resolved resolve(String profile, Ui ui) throws Exception {
        Resolved r = new Resolved();
        r.vanilla = vanillaMeta(ui);
        if (PROFILE_FABRIC.equals(profile)) {
            r.child = fabricMeta(ui);
            r.mainClass = Json.str(r.child, "mainClass", Json.str(r.vanilla, "mainClass", ""));
            String id = Json.str(r.child, "id", MC_VERSION + "-fabric");
            r.versionName = id == null || id.isBlank() ? MC_VERSION + "-fabric" : id;
        } else {
            r.mainClass = Json.str(r.vanilla, "mainClass", "");
            r.versionName = MC_VERSION;
        }
        if (r.mainClass.isBlank()) throw new IOException("Не удалось определить главный класс игры");

        for (JsonElement el : Json.arr(r.vanilla.get("libraries"))) {
            if (el.isJsonObject()) r.libraries.add(el.getAsJsonObject());
        }
        if (r.child != null) {
            for (JsonElement el : Json.arr(r.child.get("libraries"))) {
                if (el.isJsonObject()) r.libraries.add(el.getAsJsonObject());
            }
        }
        return r;
    }

    // ---------------------------------------------------------------- правила

    public static String osName() {
        String forced = System.getProperty("privacraft.os");
        if (forced != null && !forced.isBlank()) return forced;
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("win")) return "windows";
        if (os.contains("mac") || os.contains("darwin")) return "osx";
        return "linux";
    }

    static boolean archMatches(String ruleArch) {
        String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        String want = ruleArch.toLowerCase(Locale.ROOT);
        switch (want) {
            case "x86":
                return arch.matches("i[3-6]86|x86|ia32");
            case "x86_64":
            case "amd64":
                return arch.contains("64") && !arch.contains("aarch");
            case "arm64":
            case "aarch64":
                return arch.contains("aarch64") || arch.contains("arm64");
            default:
                return true;
        }
    }

    static boolean ruleApplies(JsonObject rule) {
        if (rule.has("os")) {
            JsonObject o = Json.obj(rule.get("os"));
            String name = Json.str(o, "name", null);
            if (name != null && !name.equals(osName())) return false;
            String arch = Json.str(o, "arch", null);
            if (arch != null && !archMatches(arch)) return false;
            String version = Json.str(o, "version", null);
            if (version != null) {
                try {
                    if (!Pattern.compile(version).matcher(System.getProperty("os.version", "")).find()) return false;
                } catch (Exception ignored) {}
            }
        }
        if (rule.has("features")) {
            JsonObject f = Json.obj(rule.get("features"));
            for (Map.Entry<String, JsonElement> en : f.entrySet()) {
                try {
                    if (en.getValue().getAsBoolean()) return false; // ни одна необязательная функция не включена
                } catch (Exception ignored) {}
            }
        }
        return true;
    }

    static boolean allowed(JsonObject element) {
        if (!element.has("rules")) return true;
        boolean allow = false;
        for (JsonElement re : Json.arr(element.get("rules"))) {
            JsonObject rule = Json.obj(re);
            if (!ruleApplies(rule)) continue;
            allow = "allow".equals(Json.str(rule, "action", "allow"));
        }
        return allow;
    }

    // ------------------------------------------------------------- аргументы

    static List<String> arguments(Resolved r, String key) {
        List<String> out = new ArrayList<>();
        addArguments(r.vanilla, key, out);
        if (r.child != null) addArguments(r.child, key, out);
        if (out.isEmpty() && "game".equals(key)) {
            // Старые версии (до 1.13): шаблон minecraftArguments вместо объекта arguments.
            String legacy = Json.str(r.vanilla, "minecraftArguments", "");
            if (!legacy.isBlank()) {
                for (String t : legacy.trim().split("\\s+")) {
                    if (!t.isEmpty()) out.add(t);
                }
            }
        }
        return out;
    }

    static void addArguments(JsonObject o, String key, List<String> out) {
        JsonObject args = Json.obj(o.get("arguments"));
        for (JsonElement el : Json.arr(args.get(key))) {
            if (el.isJsonPrimitive()) {
                out.add(el.getAsString());
            } else if (el.isJsonObject()) {
                JsonObject a = el.getAsJsonObject();
                if (!allowed(a)) continue;
                JsonElement v = a.get("value");
                if (v == null) continue;
                if (v.isJsonArray()) {
                    for (JsonElement s : v.getAsJsonArray()) out.add(s.getAsString());
                } else {
                    out.add(v.getAsString());
                }
            }
        }
    }

    // ------------------------------------------------------------ библиотеки

    static List<Path> libraryClasspath(Resolved r, Ui ui) throws Exception {
        List<JsonObject> libs = new ArrayList<>();
        for (JsonObject lib : r.libraries) {
            if (allowed(lib)) libs.add(lib);
        }
        List<Path> cp = new ArrayList<>();
        Set<Path> seen = new LinkedHashSet<>();
        int i = 0;
        for (JsonObject lib : libs) {
            i++;
            if (libs.size() > 0) {
                ui.progress(4 + (int) (12.0 * i / libs.size()), "Библиотеки: " + i + "/" + libs.size());
            }
            Path jar = ensureLibrary(lib);
            if (jar != null && seen.add(jar)) cp.add(jar);
        }
        return cp;
    }

    static Path ensureLibrary(JsonObject lib) throws Exception {
        JsonObject artifact = Json.obj(Json.obj(lib.get("downloads")).get("artifact"));
        String path = Json.str(artifact, "path", null);
        String url = Json.str(artifact, "url", null);
        if (path != null && url != null) {
            Path dest = LIB_DIR.resolve(path);
            Net.download(url, dest, Json.str(artifact, "sha1", null), Json.str(artifact, "size", null), true);
            return dest;
        }

        // Координаты Maven (так оформлены библиотеки Fabric)
        String name = Json.str(lib, "name", null);
        if (name == null) return null;
        String[] p = name.split(":");
        if (p.length < 3) return null;
        String group = p[0], artifactId = p[1], version = p[2];
        String classifier = p.length > 3 ? p[3] : null;
        String rel = group.replace('.', '/') + "/" + artifactId + "/" + version + "/"
                + artifactId + "-" + version + (classifier != null ? "-" + classifier : "") + ".jar";
        String base = Json.str(lib, "url", "https://libraries.minecraft.net/");
        if (!base.endsWith("/")) base += "/";
        Path dest = LIB_DIR.resolve(rel);
        Net.download(base + rel, dest, Json.str(lib, "sha1", null), Json.str(lib, "size", null), true);
        return dest;
    }

    static void extractNatives(Resolved r, Ui ui) throws Exception {
        Files.createDirectories(NATIVES_DIR);
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(NATIVES_DIR)) {
            for (Path p : ds) {
                if (Files.isRegularFile(p)) Files.deleteIfExists(p);
            }
        }
        for (JsonObject lib : r.libraries) {
            if (!allowed(lib)) continue;

            JsonObject natives = Json.obj(lib.get("natives"));
            String classifier = null;
            if (natives.has(osName())) {
                classifier = Json.str(natives, osName(), "").replace("${arch}", System.getProperty("os.arch", "").contains("64") ? "64" : "32");
                if (classifier.isBlank()) classifier = null;
            }
            if (classifier != null) {
                JsonObject art = Json.obj(Json.obj(Json.obj(lib.get("downloads")).get("classifiers")).get(classifier));
                String url = Json.str(art, "url", null);
                String relPath = Json.str(art, "path", null);
                if (url != null && relPath != null) {
                    Path jar = LIB_DIR.resolve(relPath);
                    Net.download(url, jar, Json.str(art, "sha1", null), Json.str(art, "size", null), true);
                    unzipNatives(jar);
                }
            } else if (Json.str(lib, "name", "").contains(":natives-")) {
                JsonObject art = Json.obj(Json.obj(lib.get("downloads")).get("artifact"));
                String relPath = Json.str(art, "path", null);
                if (relPath != null) unzipNatives(LIB_DIR.resolve(relPath));
            }
        }
    }

    static void unzipNatives(Path jar) throws IOException {
        if (!Files.isRegularFile(jar)) return;
        try (ZipInputStream zin = new ZipInputStream(Files.newInputStream(jar))) {
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                String n = e.getName();
                if (e.isDirectory() || n.contains("..")) continue;
                String low = n.toLowerCase(Locale.ROOT);
                if (!(low.endsWith(".dylib") || low.endsWith(".jnilib") || low.endsWith(".so") || low.endsWith(".dll"))) continue;
                String file = n.substring(n.lastIndexOf('/') + 1);
                Path out = NATIVES_DIR.resolve(file);
                Files.copy(zin, out, StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    // ----------------------------------------------------------------- ресурсы

    static String downloadAssets(JsonObject vanilla, Ui ui) throws Exception {
        JsonObject idx = Json.obj(vanilla.get("assetIndex"));
        String id = Json.str(idx, "id", "17");
        String url = Json.str(idx, "url", null);
        String sha1 = Json.str(idx, "sha1", null);
        if (url == null) throw new IOException("В описании версии нет индекса ресурсов");

        Path indexFile = META_DIR.resolve("assets-" + id + ".json");
        boolean need = true;
        if (Files.isRegularFile(indexFile)) {
            try {
                need = sha1 != null && !sha1.equalsIgnoreCase(Net.sha1(indexFile));
            } catch (Exception e) {
                need = true;
            }
        }
        if (need) {
            ui.log("Загружаю индекс ресурсов (assets " + id + ") с piston-data.mojang.com…");
            Net.download(url, indexFile, sha1, Json.str(idx, "size", null), true);
        }

        Path idxCopy = ASSETS_DIR.resolve("indexes").resolve(id + ".json");
        Files.createDirectories(idxCopy.getParent());
        Files.copy(indexFile, idxCopy, StandardCopyOption.REPLACE_EXISTING);

        JsonObject objects = Json.obj(Json.parse(indexFile).get("objects"));
        List<String> hashes = new ArrayList<>();
        Map<String, Long> sizes = new HashMap<>();
        for (Map.Entry<String, JsonElement> en : objects.entrySet()) {
            JsonObject o = Json.obj(en.getValue());
            String h = Json.str(o, "hash", null);
            if (h == null || h.length() < 3) continue;
            hashes.add(h);
            sizes.put(h, o.has("size") ? o.get("size").getAsLong() : -1L);
        }
        ui.log("Файлов ресурсов в индексе: " + hashes.size());

        int total = hashes.size();
        AtomicInteger done = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(10);
        List<Future<?>> futures = new ArrayList<>();
        for (String h : hashes) {
            futures.add(pool.submit(() -> {
                Path dest = ASSETS_DIR.resolve("objects").resolve(h.substring(0, 2)).resolve(h);
                String u = ASSET_BASE + h.substring(0, 2) + "/" + h;
                long sz = sizes.getOrDefault(h, -1L);
                Net.download(u, dest, h, sz >= 0 ? Long.toString(sz) : null, false);
                int d = done.incrementAndGet();
                if (d % 100 == 0 || d == total) {
                    ui.progress(20 + (int) (73.0 * d / Math.max(1, total)), "Ресурсы: " + d + "/" + total);
                }
                return null;
            }));
        }
        pool.shutdown();
        Exception firstError = null;
        for (Future<?> f : futures) {
            try {
                f.get();
            } catch (Exception e) {
                if (firstError == null) firstError = e;
            }
        }
        if (firstError != null) {
            Throwable cause = firstError.getCause() != null ? firstError.getCause() : firstError;
            pool.shutdownNow();
            throw new IOException("Ошибка загрузки ресурсов: " + cause.getMessage(), cause);
        }
        return id;
    }

    static final class LoggingConfig {
        Path file;
        String argument;
    }

    static LoggingConfig logging(JsonObject vanilla, Ui ui) throws Exception {
        JsonObject client = Json.obj(Json.obj(vanilla.get("logging")).get("client"));
        JsonObject file = Json.obj(client.get("file"));
        String url = Json.str(file, "url", null);
        String id = Json.str(file, "id", null);
        if (url == null || id == null) return null;
        Path dest = ASSETS_DIR.resolve("log_configs").resolve(id);
        Net.download(url, dest, Json.str(file, "sha1", null), Json.str(file, "size", null), true);
        LoggingConfig lc = new LoggingConfig();
        lc.file = dest;
        lc.argument = Json.str(client, "argument", "-Dlog4j.configurationFile=${path}");
        return lc;
    }

    static Path clientJar(JsonObject vanilla, Ui ui) throws Exception {
        JsonObject cl = Json.obj(Json.obj(vanilla.get("downloads")).get("client"));
        String url = Json.str(cl, "url", null);
        if (url == null) throw new IOException("В описании версии нет ссылки на клиент игры");
        long size = 0;
        try { size = Long.parseLong(Json.str(cl, "size", "0")); } catch (Exception ignored) {}
        Path dest = VERSIONS_DIR.resolve(MC_VERSION).resolve(MC_VERSION + ".jar");
        ui.log("Проверяю клиент Minecraft" + (size > 0 ? " (≈" + (size / 1024 / 1024) + " МБ)" : "") + "…");
        Net.download(url, dest, Json.str(cl, "sha1", null), Json.str(cl, "size", null), true);
        return dest;
    }

    // ------------------------------------------------------------ сборка запуска

    static Map<String, String> substitutions(String profile, Config cfg, Resolved r, String assetsId,
                                             Path loggingFile, String classpath) {
        Map<String, String> m = new HashMap<>();
        String nick = cfg.nickname == null ? "" : cfg.nickname.trim();
        String uuid = UUID.nameUUIDFromBytes(("OfflinePlayer:" + nick).getBytes(StandardCharsets.UTF_8))
                .toString().replace("-", "");
        m.put("auth_player_name", nick);
        m.put("version_name", r.versionName);
        m.put("game_directory", GAME_DIR.toString());
        m.put("assets_root", ASSETS_DIR.toString());
        m.put("assets_index_name", assetsId);
        m.put("auth_uuid", uuid);
        m.put("auth_access_token", "0");
        m.put("auth_session", "-");
        m.put("clientid", "");
        m.put("auth_xuid", "");
        m.put("user_type", "legacy");
        m.put("version_type", "release");
        m.put("user_properties", "{}");
        m.put("natives_directory", NATIVES_DIR.toString());
        m.put("library_directory", LIB_DIR.toString());
        m.put("classpath_separator", File.pathSeparator);
        m.put("classpath", classpath);
        m.put("launcher_name", "PrivacyCraft");
        m.put("launcher_version", LAUNCHER_VERSION);
        m.put("resolution_width", "1280");
        m.put("resolution_height", "720");
        m.put("game_assets", ASSETS_DIR.resolve("virtual/legacy").toString());
        if (loggingFile != null) m.put("path", loggingFile.toString());
        return m;
    }

    static String subst(String s, Map<String, String> m) {
        String out = s;
        for (Map.Entry<String, String> e : m.entrySet()) {
            out = out.replace("${" + e.getKey() + "}", e.getValue());
        }
        return out;
    }

    static void addIfAbsent(List<String> args, String value, String prefix) {
        for (String a : args) {
            if (a.equals(value) || a.startsWith(prefix)) return;
        }
        args.add(value);
    }

    public static List<String> splitArgs(String s) {
        List<String> out = new ArrayList<>();
        if (s == null || s.isBlank()) return out;
        StringBuilder cur = new StringBuilder();
        boolean quote = false;
        for (char ch : s.toCharArray()) {
            if (ch == '"') { quote = !quote; continue; }
            if (!quote && Character.isWhitespace(ch)) {
                if (cur.length() > 0) { out.add(cur.toString()); cur.setLength(0); }
            } else {
                cur.append(ch);
            }
        }
        if (cur.length() > 0) out.add(cur.toString());
        return out;
    }

    public static int defaultMemoryMb() {
        try {
            java.lang.management.OperatingSystemMXBean b = java.lang.management.ManagementFactory.getOperatingSystemMXBean();
            long totalMb = Runtime.getRuntime().maxMemory() / (1024 * 1024);
            if (b instanceof com.sun.management.OperatingSystemMXBean) {
                totalMb = ((com.sun.management.OperatingSystemMXBean) b).getTotalMemorySize() / (1024 * 1024);
            }
            long mem = Math.max(2048, Math.min(4096, totalMb / 2));
            mem = (mem / 512) * 512;
            return (int) mem;
        } catch (Throwable t) {
            return 2048;
        }
    }

    public static String offlineUuid(String nick) {
        return UUID.nameUUIDFromBytes(("OfflinePlayer:" + (nick == null ? "" : nick.trim()))
                .getBytes(StandardCharsets.UTF_8)).toString();
    }

    // ------------------------------------------------------------------ prepare

    public static Plan prepare(String profile, Config cfg, Ui ui) throws Exception {
        Files.createDirectories(META_DIR);
        Files.createDirectories(LIB_DIR);
        Files.createDirectories(ASSETS_DIR);
        Files.createDirectories(VERSIONS_DIR);
        Files.createDirectories(GAME_DIR);
        Files.createDirectories(LOGS_DIR);

        String nick = cfg.nickname == null ? "" : cfg.nickname.trim();
        if (!isValidNickname(nick)) {
            throw new IOException("Ник должен состоять из 3–16 символов: латинские буквы, цифры и «_».");
        }

        ui.progress(1, "Проверяю манифест Mojang…");
        Resolved r = resolve(profile, ui);

        if (PROFILE_FABRIC.equals(profile)) {
            Files.createDirectories(GAME_DIR.resolve("mods"));
        }

        int need = 21;
        JsonObject jv = Json.obj(r.vanilla.get("javaVersion"));
        if (jv.has("majorVersion")) {
            try { need = jv.get("majorVersion").getAsInt(); } catch (Exception ignored) {}
        }
        ui.progress(3, "Ищу Java " + need + "+…");
        JavaFinder.Found java = JavaFinder.find(cfg.javaPath, need);
        if (java == null) {
            throw new IOException("Не найдена Java " + need + " или новее.\n\n"
                    + "Установите её с https://adoptium.net (Temurin 21) и укажите путь в Настройках лаунчера.");
        }
        ui.log("Java: " + java.version + " — " + java.path);

        ui.progress(4, "Проверяю библиотеки…");
        List<Path> cp = libraryClasspath(r, ui);

        ui.progress(17, "Проверяю клиент игры…");
        Path client = clientJar(r.vanilla, ui);
        cp.add(client);

        ui.progress(19, "Распаковываю нативные библиотеки…");
        extractNatives(r, ui);

        LoggingConfig logging = logging(r.vanilla, ui);
        String assetsId = downloadAssets(r.vanilla, ui);

        ui.progress(94, "Собираю параметры запуска…");
        String classpath = cp.stream().map(Path::toString).collect(Collectors.joining(File.pathSeparator));
        Map<String, String> subs = substitutions(profile, cfg, r, assetsId,
                logging == null ? null : logging.file, classpath);

        List<String> jvmArgs = arguments(r, "jvm");
        List<String> gameArgs = arguments(r, "game");

        List<String> cmd = new ArrayList<>();
        cmd.add(java.path);

        int mem = cfg.memoryMb > 0 ? cfg.memoryMb : defaultMemoryMb();
        cmd.add("-Xmx" + mem + "M");
        cmd.add("-Xms" + Math.min(512, mem) + "M");

        List<String> jvmFinal = new ArrayList<>();
        for (String a : jvmArgs) {
            String s = subst(a, subs);
            if (logging != null && s.startsWith("-Dlog4j.configurationFile")) {
                s = logging.argument.replace("${path}", logging.file.toString());
            }
            jvmFinal.add(s);
        }
        boolean hasClasspathFlag = false;
        for (String s : jvmFinal) {
            if (s.equals("-cp") || s.equals("-classpath")) hasClasspathFlag = true;
        }
        addIfAbsent(jvmFinal, "-Dfile.encoding=UTF-8", "-Dfile.encoding=");
        addIfAbsent(jvmFinal, "-Dminecraft.launcher.brand=PrivacyCraft", "-Dminecraft.launcher.brand=");
        addIfAbsent(jvmFinal, "-Dminecraft.launcher.version=" + LAUNCHER_VERSION, "-Dminecraft.launcher.version=");
        addIfAbsent(jvmFinal, "-Djava.library.path=" + NATIVES_DIR, "-Djava.library.path=");
        addIfAbsent(jvmFinal, "-Dorg.lwjgl.system.SharedLibraryExtractPath=" + NATIVES_DIR,
                "-Dorg.lwjgl.system.SharedLibraryExtractPath=");
        jvmFinal = new ArrayList<>(new LinkedHashSet<>(jvmFinal));
        cmd.addAll(jvmFinal);

        if (!hasClasspathFlag) {
            cmd.add("-cp");
            cmd.add(classpath);
        }
        cmd.add(r.mainClass);

        if (gameArgs.isEmpty()) {
            // страховка: минимальный набор аргументов
            cmd.addAll(Arrays.asList(
                    "--username", nick,
                    "--version", r.versionName,
                    "--gameDir", GAME_DIR.toString(),
                    "--assetsDir", ASSETS_DIR.toString(),
                    "--assetIndex", assetsId,
                    "--uuid", subs.get("auth_uuid"),
                    "--accessToken", "0",
                    "--userType", "legacy",
                    "--versionType", "release"));
        } else {
            for (String a : gameArgs) cmd.add(subst(a, subs));
        }

        for (String extra : splitArgs(cfg.extraArgs)) cmd.add(extra);

        ui.progress(96, "Готово к запуску");
        ui.log("Профиль: " + profileName(profile) + " · версия " + r.versionName);
        ui.log("Память: " + mem + " МБ · файлов в classpath: " + cp.size());
        return new Plan(cmd, GAME_DIR, r.versionName, java.version);
    }

    // ------------------------------------------------------------------- запуск

    public static Process launch(Plan plan, Ui ui) throws Exception {
        Files.createDirectories(plan.workDir);
        Files.createDirectories(LOGS_DIR);
        ui.progress(98, "Запускаю игру…");
        ui.log("Стартую процесс Java…");

        ProcessBuilder pb = new ProcessBuilder(plan.command);
        pb.directory(plan.workDir.toFile());
        pb.redirectErrorStream(true);
        Process p = pb.start();

        String stamp = new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss").format(new Date());
        Path logFile = LOGS_DIR.resolve("game-" + stamp + ".log");
        Thread t = new Thread(() -> {
            try (BufferedReader rd = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8));
                 BufferedWriter w = Files.newBufferedWriter(logFile, StandardCharsets.UTF_8,
                         StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
                String line;
                while ((line = rd.readLine()) != null) {
                    try {
                        w.write(line);
                        w.newLine();
                        w.flush();
                    } catch (Exception ignored) {}
                    ui.gameLog(line);
                }
            } catch (Exception ignored) {}
        }, "game-log");
        t.setDaemon(true);
        t.start();
        return p;
    }
}
