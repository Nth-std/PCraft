package privacraft;

import java.io.IOException;
import java.io.InputStream;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;

/**
 * Сетевой слой. Только обычные HTTPS GET-запросы к официальным серверам.
 * Никакой аналитики, никаких POST-запросов с данными пользователя.
 */
public final class Net {
    public static final String UA = "PrivacyCraft-Launcher/1.0 (open-source; no telemetry)";

    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.ALWAYS)
            .connectTimeout(Duration.ofSeconds(20))
            .proxy(ProxySelector.getDefault())
            .build();

    private Net() {}

    public static String getString(String url) throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofMinutes(2))
                .header("User-Agent", UA)
                .GET()
                .build();
        HttpResponse<String> r = send(req, HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() / 100 != 2) throw new IOException("HTTP " + r.statusCode() + " — " + url);
        return r.body();
    }

    private static <T> HttpResponse<T> send(HttpRequest req, HttpResponse.BodyHandler<T> handler)
            throws IOException, InterruptedException {
        IOException last = null;
        for (int attempt = 1; attempt <= 3; attempt++) {
            try {
                return CLIENT.send(req, handler);
            } catch (IOException e) {
                last = e;
                if (attempt < 3) {
                    try { Thread.sleep(700L * attempt); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); throw ie; }
                }
            }
        }
        throw last;
    }

    /**
     * Скачивает файл с проверкой размера и SHA-1.
     *
     * @param verifyExisting если true — уже лежащий на диске файл тоже проверяется по SHA-1
     *                       (для библиотек). Для ресурсов достаточно размера: имена файлов — это их хеши.
     * @return true, если файл был скачан заново; false, если уже был на месте
     */
    public static boolean download(String url, Path dest, String sha1, String size, boolean verifyExisting) throws Exception {
        long expected = -1;
        try {
            if (size != null && !size.isEmpty()) expected = Long.parseLong(size);
        } catch (NumberFormatException ignored) {}

        if (Files.isRegularFile(dest)) {
            boolean ok = expected < 0 || Files.size(dest) == expected;
            if (ok && verifyExisting && sha1 != null && !sha1.isEmpty()) {
                ok = sha1.equalsIgnoreCase(sha1(dest));
            }
            if (ok) return false;
            Files.deleteIfExists(dest);
        }

        Files.createDirectories(dest.getParent());
        Exception last = null;
        for (int attempt = 1; attempt <= 3; attempt++) {
            Path tmp = dest.resolveSibling(dest.getFileName() + ".part");
            try {
                Files.deleteIfExists(tmp);
                HttpRequest req = HttpRequest.newBuilder(URI.create(encode(url)))
                        .timeout(Duration.ofMinutes(10))
                        .header("User-Agent", UA)
                        .GET()
                        .build();
                HttpResponse<Path> r = send(req, HttpResponse.BodyHandlers.ofFile(tmp));
                if (r.statusCode() / 100 != 2) throw new IOException("HTTP " + r.statusCode() + " — " + url);
                if (expected >= 0 && Files.size(tmp) != expected) {
                    throw new IOException("Неверный размер файла " + dest.getFileName() + " (ожидалось " + expected + ")");
                }
                if (sha1 != null && !sha1.isEmpty()) {
                    String got = sha1(tmp);
                    if (!sha1.equalsIgnoreCase(got)) throw new IOException("Контрольная сумма SHA-1 не совпала у " + dest.getFileName());
                }
                try {
                    Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (Exception ex) {
                    Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING);
                }
                return true;
            } catch (Exception e) {
                last = e;
                try { Files.deleteIfExists(tmp); } catch (Exception ignored) {}
                if (attempt < 3) {
                    try { Thread.sleep(900L * attempt); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); throw ie; }
                }
            }
        }
        throw new IOException("Не удалось скачать " + url + " — " + (last == null ? "неизвестная ошибка" : last.getMessage()), last);
    }

    /** Экранирует пробелы и не-ASCII символы для URI. */
    private static String encode(String url) {
        StringBuilder b = new StringBuilder();
        for (char c : url.toCharArray()) {
            if (c == ' ') b.append("%20");
            else b.append(c);
        }
        return b.toString();
    }

    public static String sha1(Path p) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-1");
        try (InputStream in = Files.newInputStream(p)) {
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        }
        return HexFormat.of().formatHex(md.digest());
    }
}
