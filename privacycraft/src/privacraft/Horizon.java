package privacraft;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Автономная Rust-ветка (Horizon 26.3) по схеме PCraft:
 * - проверенные бинарники и таблицы (facts) лежат внутри PCraft.app, сеть к Horizon не нужна;
 * - игровые файлы качаются только с официальных Mojang-серверов с проверкой SHA-1;
 * - ресурсы собираются через `horizon-prepare assemble` + `sounds` БЕЗ JAVA;
 * - резервное зеркало (`PCRAFT_HORIZON_MIRROR`) принимается только при Ed25519-подписи и SHA-256.
 */
public final class Horizon {
    public static final String TAG = "nightly";
    private static final String DEFAULT_RELEASE = "https://github.com/horizon-rust/horizon/releases/download/" + TAG + "/";
    private static final String ZIP_MAC = "horizon-macos-arm64.zip";
    private static final String ZIP_WIN = "horizon-windows-x64.zip";
    private static final String ZIP_WIN_ARM = "horizon-windows-arm64.zip";
    private static final String FACTS_NAME = "horizon-facts-26.3.zip";

    /** SHA-256 проверенных сборок nightly от 2026-12-20 (автономный режим), по платформам. */
    private static final String CLIENT_SHA256_MAC = "fda9ae6cbf54e746adfe39be20944b744c76409f583a3932a808ae6bcadb3d0d";
    private static final String PREPARE_SHA256_MAC = "f55b1d66aab847a2c13b0e1333b0ab6e6e5b1dc8f70e91b464f5348bdf48c80b";
    private static final String CLIENT_SHA256_WIN = "80670a7cc45992376647158c9495fc71139517599097715b5ede801b6a4eedc4";
    private static final String PREPARE_SHA256_WIN = "362c0e5b1884629087972d7e6c9d2e8e647398fe6c8ed3d65fe3375b6eaf99de";
    private static final String CLIENT_SHA256_WIN_ARM = "2131db5dd599ce853290d94b7e84eb5053c055aa8a7ce0f3dc6fd338d557ffde";
    private static final String PREPARE_SHA256_WIN_ARM = "4988d41ddd24d2621d1ccff96e2db14d44fa02f3a5bbdc55dbb611dd7a737149";
    private static final String FACTS_SHA256  = "b5ae90116948893c2b4fd55126c5316d1bf172f40627f2789e5a8a1a462e2dcb";

    /** Публичные ключи подписи релизов Horizon (crates/horizon-release-sign/release-keys.txt). */
    private static final String[] RELEASE_KEYS = {
            "MU4oiIQcCxkZvbwSjjXs7SySCuM6ywRQ3nGaJYZG0gw=",
            "m++JJAsVOqwwVfOArWR4yvwctB7mxJbeapvFs2ZcUfw="
    };
    private static final byte[] SPKI = hex("302a300506032b6570032100");

    public static final Path ROOT = Game.ROOT.resolve("horizon");
    public static final Path BIN = ROOT.resolve("bin");
    public static final Path MC = ROOT.resolve("mc");
    public static final Path ASSETS = Game.ASSETS_DIR;
    public static final Path RESOURCES = ROOT.resolve("resources");
    public static final Path GAME_DIR = ROOT.resolve("game");
    public static final Path LOGS = ROOT.resolve("logs");

    private Horizon() {}

    private static boolean isWin() { return JavaFinder.isWindows(); }

    private static boolean isWinArm() {
        return isWin() && System.getProperty("os.arch", "").toLowerCase(Locale.ROOT).contains("aarch64");
    }

    /** Имя zip-сборки Horizon под текущую ОС и архитектуру. */
    private static String zipName() {
        if (!isWin()) return ZIP_MAC;
        return isWinArm() ? ZIP_WIN_ARM : ZIP_WIN;
    }

    /** Префикс пути внутри zip: horizon-windows-x64/ и т.п. */
    private static String zipPrefix() {
        String z = zipName();
        return z.substring(0, z.length() - 4) + "/";
    }

    /** Имя бинарника клиента в BIN (имя файла задаёт заголовок окна игры). */
    private static String clientBin() { return isWin() ? "Minecraft.exe" : "Minecraft"; }

    private static String prepareBin() { return isWin() ? "horizon-prepare.exe" : "horizon-prepare"; }

    /** Имя клиента/prepare внутри zip текущей платформы. */
    private static String zipClient() { return isWin() ? "horizon-client.exe" : "horizon-client"; }

    private static String zipPrepare() { return isWin() ? "horizon-prepare.exe" : "horizon-prepare"; }

    /** Платформенная вспомогательная библиотека рядом с клиентом. */
    private static String auxLib() { return isWin() ? "dxcompiler.dll" : "libTitleFix.dylib"; }

    private static String clientSha() {
        if (isWin()) return isWinArm() ? CLIENT_SHA256_WIN_ARM : CLIENT_SHA256_WIN;
        return CLIENT_SHA256_MAC;
    }

    private static String prepareSha() {
        if (isWin()) return isWinArm() ? PREPARE_SHA256_WIN_ARM : PREPARE_SHA256_WIN;
        return PREPARE_SHA256_MAC;
    }

    private static byte[] hex(String s) {
        byte[] b = new byte[s.length() / 2];
        for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        return b;
    }

    private static String sha256(Path p) throws Exception {
        java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
        try (InputStream in = Files.newInputStream(p)) {
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        }
        return java.util.HexFormat.of().formatHex(md.digest());
    }

    private static boolean same(Path p, String hash) throws Exception {
        return Files.isRegularFile(p) && hash.equalsIgnoreCase(sha256(p));
    }

    /** Устанавливает встроенные бинарники; при их отсутствии — загрузка с проверкой подписи. */
    public static void ensureBinaries(Game.Ui ui) throws Exception {
        Path client = BIN.resolve(clientBin());
        Path prep = BIN.resolve(prepareBin());
        Path lock = BIN.resolve("research-lock.json");
        Path facts = BIN.resolve(FACTS_NAME);
        Path tagFile = BIN.resolve(".tag");
        if (same(client, clientSha()) && same(prep, prepareSha())
                && Files.isRegularFile(lock) && same(facts, FACTS_SHA256)
                && Files.isRegularFile(tagFile) && TAG.equals(Files.readString(tagFile).trim())) {
            return;
        }

        // 1. Автономный режим: всё уже внутри PCraft.app, без единого сетевого запроса.
        String bundle = System.getenv("PCRAFT_HORIZON_BUNDLE");
        if (bundle != null && !bundle.isBlank()) {
            Path src = Paths.get(bundle.trim());
            if (same(src.resolve(zipClient()), clientSha())
                    && same(src.resolve(zipPrepare()), prepareSha())
                    && same(src.resolve(FACTS_NAME), FACTS_SHA256)) {
                ui.progress(5, "Устанавливаю встроенный Rust-клиент…");
                Files.createDirectories(BIN);
                for (String name : new String[]{prepareBin(), "research-lock.json", FACTS_NAME, auxLib()}) {
                    Path srcFile = src.resolve(name);
                    if (Files.isRegularFile(srcFile)) Files.copy(srcFile, BIN.resolve(name), StandardCopyOption.REPLACE_EXISTING);
                }
                // под именем Minecraft — оно становится именем окна и приложения
                Files.copy(src.resolve(zipClient()), BIN.resolve(clientBin()), StandardCopyOption.REPLACE_EXISTING);
                client.toFile().setExecutable(true, false);
                prep.toFile().setExecutable(true, false);
                Files.writeString(tagFile, TAG + "\n");
                return;
            }
        }

        // 2. Резерв: настраиваемое зеркало, но только с действительной подписью Ed25519.
        String base = System.getenv("PCRAFT_HORIZON_MIRROR");
        if (base == null || base.isBlank()) base = DEFAULT_RELEASE;
        if (!base.endsWith("/")) base += "/";
        ui.progress(5, "Проверяю подпись релиза Horizon…");
        Path sums = Game.META_DIR.resolve("horizon-" + TAG + "-SHA256SUMS.txt");
        Path sig = Game.META_DIR.resolve("horizon-" + TAG + "-SHA256SUMS.sig");
        Net.download(base + "SHA256SUMS", sums, null, null, false);
        Net.download(base + "SHA256SUMS.sig", sig, null, null, false);

        // crates/horizon-release-sign :: message(tag, sums) = "horizon release <tag>\n" + sums
        ByteArrayOutputStream msg = new ByteArrayOutputStream();
        msg.write(("horizon release " + TAG + "\n").getBytes(StandardCharsets.UTF_8));
        msg.write(Files.readAllBytes(sums));
        byte[] message = msg.toByteArray();

        boolean signed = false;
        List<byte[]> signatures = new ArrayList<>();
        for (String line : Files.readAllLines(sig, StandardCharsets.UTF_8)) {
            if (!line.isBlank()) signatures.add(Base64.getDecoder().decode(line.trim()));
        }
        for (String keyB64 : RELEASE_KEYS) {
            byte[] raw = Base64.getDecoder().decode(keyB64.trim());
            if (raw.length != 32) continue;
            byte[] spki = Arrays.copyOf(SPKI, SPKI.length + raw.length);
            System.arraycopy(raw, 0, spki, SPKI.length, raw.length);
            PublicKey pk = KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(spki));
            for (byte[] signature : signatures) {
                Signature verifier = Signature.getInstance("Ed25519");
                verifier.initVerify(pk);
                verifier.update(message);
                if (verifier.verify(signature)) { signed = true; break; }
            }
            if (signed) break;
        }
        if (!signed) throw new java.io.IOException("Подпись релиза Horizon не подтверждена — загрузка отклонена");

        String expectedSha = null;
        for (String line : Files.readAllLines(sums, StandardCharsets.UTF_8)) {
            String[] parts = line.trim().split("\\s+");
            if (parts.length >= 2 && zipName().equals(parts[1])) expectedSha = parts[0];
        }
        if (expectedSha == null || !expectedSha.matches("[0-9a-fA-F]{64}")) {
            throw new java.io.IOException("В SHA256SUMS нет хеша для " + zipName());
        }

        ui.progress(10, "Скачиваю официальный Rust-клиент Horizon…");
        Path zip = ROOT.resolve(zipName());
        Net.download(base + zipName(), zip, null, null, false);
        if (!expectedSha.equalsIgnoreCase(sha256(zip))) {
            Files.deleteIfExists(zip);
            throw new java.io.IOException("SHA-256 архива Horizon не совпал с подписанным списком");
        }

        ui.progress(18, "Распаковываю бинарники…");
        Files.createDirectories(BIN);
        String prefix = zipPrefix();
        try (java.util.zip.ZipInputStream zin = new java.util.zip.ZipInputStream(Files.newInputStream(zip))) {
            java.util.zip.ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                String n = e.getName();
                if (e.isDirectory() || !n.startsWith(prefix)) continue;
                String rel = n.substring(prefix.length());
                if (!rel.equals(zipClient()) && !rel.equals(zipPrepare())
                        && !rel.equals("research-lock.json")) continue;
                Path out = BIN.resolve(zipClient().equals(rel) ? clientBin() : rel).normalize();
                if (!out.startsWith(BIN)) continue;
                Files.copy(zin, out, StandardCopyOption.REPLACE_EXISTING);
                if (rel.endsWith("client") || rel.endsWith("prepare")) out.toFile().setExecutable(true, false);
            }
        }
        if (!same(client, clientSha()) || !same(prep, prepareSha())) {
            throw new java.io.IOException("Распакованные бинарники не совпали с зафиксированными хешами");
        }
        Files.writeString(tagFile, TAG + "\n");
    }

    /** Скачивает игровые файлы с Mojang и собирает ресурсы Horizon без Java. */
    public static void prepare(Game.Ui ui, Config cfg) throws Exception {
        ensureBinaries(ui);
        JsonObject pin = Json.obj(Json.parse(BIN.resolve("research-lock.json")).get("minecraft"));
        String version = Json.str(pin, "version", "26.3");
        String pinClient = Json.str(pin, "client_sha1", null);
        String pinServer = Json.str(pin, "server_sha1", null);

        // 1. Описание версии из официального манифеста Mojang
        ui.progress(22, "Загружаю описание Minecraft " + version + "…");
        Path verJson = MC.resolve("version-" + version + ".json");
        String verUrl = null, verSha = null, verSize = null;
        for (JsonElement el : Json.arr(Game.manifest(ui).get("versions"))) {
            JsonObject v = Json.obj(el);
            if (version.equals(Json.str(v, "id", ""))) {
                verUrl = Json.str(v, "url", null);
                verSha = Json.str(v, "sha1", null);
                verSize = Json.str(v, "size", null);
                break;
            }
        }
        if (verUrl == null) throw new java.io.IOException("В манифесте Mojang нет версии " + version);
        if (!(Files.isRegularFile(verJson) && verSha != null && verSha.equalsIgnoreCase(Net.sha1(verJson)))) {
            Net.download(verUrl, verJson, verSha, verSize, true);
        }
        JsonObject meta = Json.parse(verJson);
        JsonObject downloads = Json.obj(meta.get("downloads"));

        // 2. Клиент и сервер: SHA-1 зафиксирован в research-lock.json Horizon
        JsonObject cl = Json.obj(downloads.get("client"));
        JsonObject srv = Json.obj(downloads.get("server"));
        Path clientJar = MC.resolve("client-" + version + ".jar");
        Path serverJar = MC.resolve("server-" + version + ".jar");
        ui.progress(28, "Скачиваю client.jar…");
        Net.download(Json.str(cl, "url", null), clientJar,
                pinClient != null ? pinClient : Json.str(cl, "sha1", null), Json.str(cl, "size", null), true);
        ui.progress(34, "Скачиваю server.jar…");
        Net.download(Json.str(srv, "url", null), serverJar,
                pinServer != null ? pinServer : Json.str(srv, "sha1", null), Json.str(srv, "size", null), true);

        // 3. Индекс и объекты ресурсов (общий content-addressed кэш с 1.21.1)
        JsonObject idx = Json.obj(meta.get("assetIndex"));
        String idxId = Json.str(idx, "id", version);
        String idxSha = Json.str(idx, "sha1", null);
        if (idxSha == null) throw new java.io.IOException("Нет SHA-1 индекса ресурсов");
        Path indexFile = Game.META_DIR.resolve("assets-" + idxId + ".json");
        if (!(Files.isRegularFile(indexFile) && idxSha.equalsIgnoreCase(Net.sha1(indexFile)))) {
            ui.progress(38, "Загружаю индекс ресурсов…");
            Net.download(Json.str(idx, "url", null), indexFile, idxSha, Json.str(idx, "size", null), true);
        }
        Path idxCopy = ASSETS.resolve("indexes").resolve(idxId + ".json");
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
        int total = hashes.size();
        AtomicInteger done = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(10);
        List<Future<?>> futures = new ArrayList<>();
        for (String h : hashes) {
            futures.add(pool.submit(() -> {
                Path dest = ASSETS.resolve("objects").resolve(h.substring(0, 2)).resolve(h);
                long sz = sizes.getOrDefault(h, -1L);
                Net.download(Game.ASSET_BASE + h.substring(0, 2) + "/" + h, dest, h,
                        sz >= 0 ? Long.toString(sz) : null, false);
                int d = done.incrementAndGet();
                if (d % 100 == 0 || d == total) {
                    ui.progress(40 + (int) (25.0 * d / Math.max(1, total)), "Ресурсы: " + d + "/" + total);
                }
                return null;
            }));
        }
        pool.shutdown();
        for (Future<?> f : futures) f.get();

        // 4. Клиентские библиотеки в Maven-раскладке
        ui.progress(66, "Проверяю библиотеки…");
        List<JsonElement> libs = new ArrayList<>();
        for (JsonElement el : Json.arr(meta.get("libraries"))) libs.add(el);
        for (int i = 0; i < libs.size(); i++) {
            JsonObject lib = Json.obj(libs.get(i));
            if (Game.allowed(lib)) Game.ensureLibrary(lib);
            if ((i + 1) % 20 == 0 || i + 1 == libs.size()) {
                ui.progress(66 + (int) (9.0 * (i + 1) / Math.max(1, libs.size())),
                        "Библиотеки: " + (i + 1) + "/" + libs.size());
            }
        }

        // 5. Сборка ресурсов БЕЗ JAVA: готовые таблицы + локальные файлы игрока + звуки.
        Path prep = BIN.resolve(prepareBin());
        if (Files.isDirectory(RESOURCES)) {
            Process check = new ProcessBuilder(prep.toString(), "--check", "--output", RESOURCES.toString())
                    .redirectErrorStream(true).start();
            if (check.waitFor() == 0) {
                ui.progress(95, "Ресурсы Horizon готовы");
                Files.writeString(ROOT.resolve(".prepared"), TAG + "\n");
                return;
            }
        }

        Path facts = BIN.resolve(FACTS_NAME);
        if (same(facts, FACTS_SHA256)) {
            ui.progress(76, "Собираю ресурсы Horizon (без Java)…");
            runPrep(ui, Arrays.asList(prep.toString(), "assemble",
                    "--facts", facts.toString(),
                    "--client-jar", clientJar.toString(),
                    "--asset-index", idxCopy.toString(),
                    "--output", RESOURCES.toString()), 76, 14);
            ui.progress(90, "Копирую звуки…");
            runPrep(ui, Arrays.asList(prep.toString(), "sounds",
                    "--version-json", verJson.toString(),
                    "--assets-dir", ASSETS.toString(),
                    "--output", RESOURCES.toString()), 90, 6);
        } else {
            // Резерв, если facts-архив не встроен: полная подготовка с JDK 25.
            int javaMajor = pin.has("java_major") ? pin.get("java_major").getAsInt() : 25;
            JavaFinder.Found jdk = JavaFinder.find(cfg.javaPath, javaMajor);
            if (jdk == null) throw new java.io.IOException("Нужен JDK " + javaMajor + " для подготовки ресурсов");
            Path jdkHome = Paths.get(jdk.path).toAbsolutePath().normalize();
            if (jdkHome.getFileName() != null && jdkHome.getFileName().toString().equalsIgnoreCase("java")) {
                jdkHome = jdkHome.getParent().getParent();
            }
            ui.progress(76, "Собираю ресурсы Horizon…");
            runPrep(ui, Arrays.asList(prep.toString(), "--prepare",
                    "--root", BIN.toString(),
                    "--server-jar", serverJar.toString(),
                    "--version-json", verJson.toString(),
                    "--client-jar", clientJar.toString(),
                    "--libraries-dir", Game.LIB_DIR.toString(),
                    "--assets-dir", ASSETS.toString(),
                    "--java-home", jdkHome.toString(),
                    "--output", RESOURCES.toString()), 76, 20);
        }
        ui.progress(96, "Ресурсы Horizon готовы");
        Files.writeString(ROOT.resolve(".prepared"), TAG + "\n");
    }

    private static void runPrep(Game.Ui ui, List<String> cmd, int from, int span) throws Exception {
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        StringBuilder err = new StringBuilder();
        try (java.io.BufferedReader rd = new java.io.BufferedReader(
                new java.io.InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = rd.readLine()) != null) {
                err.append(line).append('\n');
                if (line.startsWith("{") && line.contains("\"fraction\"")) {
                    try {
                        double f = Json.COMPACT.fromJson(line, JsonObject.class).get("fraction").getAsDouble();
                        ui.progress(from + (int) (span * Math.max(0, Math.min(1, f))), "Собираю ресурсы Horizon…");
                    } catch (Exception ignored) {}
                }
            }
        }
        int code = p.waitFor();
        if (code != 0) throw new java.io.IOException("horizon-prepare завершился с кодом " + code
                + (err.length() > 0 ? ": " + err.toString().trim().replaceAll("[\\r\\n]+", " | ") : ""));
    }

    /** Прямой запуск нативного Rust-клиента, без Java в процессе игры. */
    public static Process launch(String nick) throws Exception {
        Files.createDirectories(GAME_DIR);
        Files.createDirectories(LOGS);
        List<String> cmd = new ArrayList<>(Arrays.asList(
                BIN.resolve(clientBin()).toString(),
                "--name", nick,
                "--game-dir", GAME_DIR.toString(),
                "--home", LOGS.toString()));
        if (Files.isDirectory(RESOURCES)) {
            cmd.add("--resources");
            cmd.add(RESOURCES.toString());
        }
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.environment().put("HORIZON_TELEMETRY_URL", "off");
        pb.environment().put("HORIZON_NO_HEARTBEAT", "1");
        java.nio.file.Path fixLib = BIN.resolve("libTitleFix.dylib");
        if (Files.isRegularFile(fixLib)) pb.environment().put("DYLD_INSERT_LIBRARIES", fixLib.toString());
        return pb.start();
    }
}
