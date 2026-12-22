package privacraft;

import java.nio.file.Files;
import java.nio.file.Path;

/** Настройки лаунчера: ~/.privacraft/config.json */
public final class Config {
    public String nickname = "";
    public String profile = Game.PROFILE_VANILLA;
    /** 0 — подобрать автоматически */
    public int memoryMb = 0;
    /** пусто — искать Java автоматически */
    public String javaPath = "";
    public boolean minimizeOnLaunch = false;
    public String extraArgs = "";

    public static Path file() {
        return Game.ROOT.resolve("config.json");
    }

    public static Config load() {
        try {
            if (Files.isRegularFile(file())) {
                Config c = Json.GSON.fromJson(Files.readString(file()), Config.class);
                if (c != null) {
                    if (c.nickname == null) c.nickname = "";
                    if (c.javaPath == null) c.javaPath = "";
                    if (c.extraArgs == null) c.extraArgs = "";
                    if (c.profile == null) c.profile = Game.PROFILE_VANILLA;
                    return c;
                }
            }
        } catch (Exception ignored) {}
        return new Config();
    }

    public void save() {
        try {
            Json.write(file(), Json.GSON.toJsonTree(this));
        } catch (Exception ignored) {}
    }
}
