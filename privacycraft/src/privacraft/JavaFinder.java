package privacraft;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Поиск установленной Java 21+. */
public final class JavaFinder {

    public static final class Found {
        public final String path;
        public final String version;
        public final int major;

        Found(String path, String version, int major) {
            this.path = path;
            this.version = version;
            this.major = major;
        }

        @Override
        public String toString() {
            return path + " (Java " + version + ")";
        }
    }

    private JavaFinder() {}

    /** Возвращает лучшую подходящую Java (сначала ровно нужной мажорной версии). */
    public static Found find(String preferred, int need) {
        LinkedHashSet<String> candidates = new LinkedHashSet<>();
        if (preferred != null && !preferred.isBlank()) candidates.add(preferred.trim());
        collect(candidates);

        Found bestNewer = null;
        for (String c : candidates) {
            Found f = probe(c);
            if (f == null || f.major < need) continue;
            if (f.major == need) return f;
            if (bestNewer == null || f.major < bestNewer.major) bestNewer = f;
        }
        return bestNewer;
    }

    public static Found probe(String pathOrCommand) {
        if (pathOrCommand == null || pathOrCommand.isBlank()) return null;
        String cmd = pathOrCommand.trim();
        try {
            Path p = Paths.get(cmd);
            if (Files.isDirectory(p)) {
                Path alt = p.resolve("bin").resolve(isWindows() ? "java.exe" : "java");
                if (Files.isRegularFile(alt)) cmd = alt.toString();
            }
        } catch (Exception ignored) {}

        try {
            ProcessBuilder pb = new ProcessBuilder(cmd, "-XshowSettings:properties", "-version");
            pb.redirectErrorStream(true);
            Process p = pb.start();
            String out;
            try (InputStream in = p.getInputStream()) {
                out = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
            if (!p.waitFor(15, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return null;
            }
            if (p.exitValue() != 0) return null;
            Matcher m = Pattern.compile("java\\.version\\s*=\\s*(\\S+)").matcher(out);
            if (!m.find()) return null;
            String ver = m.group(1);
            return new Found(cmd, ver, major(ver));
        } catch (Exception e) {
            return null;
        }
    }

    static int major(String v) {
        try {
            if (v.startsWith("1.")) return Integer.parseInt(v.split("\\.")[1]);
            return Integer.parseInt(v.split("[.\\-+_]")[0]);
        } catch (Exception e) {
            return 0;
        }
    }

    private static void collect(Set<String> c) {
        String home = System.getProperty("java.home");
        if (home != null && !home.isBlank()) {
            c.add(Paths.get(home, "bin", isWindows() ? "java.exe" : "java").toString());
        }
        String jh = System.getenv("JAVA_HOME");
        if (jh != null && !jh.isBlank()) {
            c.add(Paths.get(jh, "bin", isWindows() ? "java.exe" : "java").toString());
        }

        if (isMac()) {
            for (String v : new String[]{"21", "22", "23", "17"}) {
                try {
                    Process p = new ProcessBuilder("/usr/libexec/java_home", "-v", v)
                            .redirectErrorStream(true).start();
                    String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
                    if (p.waitFor(5, TimeUnit.SECONDS) && p.exitValue() == 0 && !out.isEmpty()) {
                        c.add(Paths.get(out, "bin", "java").toString());
                    }
                } catch (Exception ignored) {}
            }
            glob(c, "/Library/Java/JavaVirtualMachines", "/Contents/Home/bin/java");
            glob(c, Paths.get(System.getProperty("user.home", "."), "Library/Java/JavaVirtualMachines").toString(), "/Contents/Home/bin/java");
            for (String base : new String[]{"/opt/homebrew/opt", "/usr/local/opt"}) {
                for (String name : new String[]{"openjdk@21", "openjdk@22", "openjdk@17", "openjdk"}) {
                    c.add(base + "/" + name + "/bin/java");
                }
            }
            c.add("/usr/bin/java");
        } else if (isWindows()) {
            String pf = System.getenv("ProgramFiles");
            String pf86 = System.getenv("ProgramFiles(x86)");
            if (pf != null) {
                glob(c, pf + "\\Java", "\\bin\\java.exe");
                glob(c, pf + "\\Eclipse Adoptium", "\\bin\\java.exe");
                glob(c, pf + "\\Microsoft", "\\bin\\java.exe");
                glob(c, pf + "\\Zulu", "\\bin\\java.exe");
                glob(c, pf + "\\BellSoft", "\\bin\\java.exe");
            }
            if (pf86 != null) glob(c, pf86 + "\\Java", "\\bin\\java.exe");
            String local = System.getenv("LOCALAPPDATA");
            if (local != null) glob(c, local + "\\Programs\\Eclipse Adoptium", "\\bin\\java.exe");
            c.add("javaw");
            c.add("java");
        } else {
            glob(c, "/usr/lib/jvm", "/bin/java");
            glob(c, "/usr/java", "/bin/java");
            glob(c, "/opt", "/bin/java");
            c.add("/usr/bin/java");
            c.add("java");
        }
    }

    private static void glob(Set<String> c, String dir, String suffix) {
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(Paths.get(dir))) {
            for (Path p : ds) {
                Path j = suffix.startsWith("\\")
                        ? Paths.get(p.toString() + suffix)
                        : Paths.get(p.toString() + suffix);
                if (Files.isRegularFile(j)) c.add(j.toString());
            }
        } catch (Exception ignored) {}
    }

    public static boolean isMac() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac");
    }

    public static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }
}
