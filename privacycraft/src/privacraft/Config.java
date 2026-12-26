package privacraft;

import com.google.gson.JsonObject;

import java.nio.file.Files;
import java.nio.file.Path;

/** Настройки лаунчера: ~/.privacraft/config.json */
public final class Config {
    public String nickname = "";
    public String profile = Game.PROFILE_VANILLA;
    /** Выбранная версия обычного профиля (пусто — предложит выбрать при запуске). */
    public String vanillaVersion = "";
    /** Выбранная версия Fabric-профиля. */
    public String fabricVersion = "";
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
                JsonObject obj = Json.obj(Json.parse(file()));
                Config c = Json.GSON.fromJson(obj, Config.class);
                if (c != null) {
                    if (c.nickname == null) c.nickname = "";
                    if (c.javaPath == null) c.javaPath = "";
                    if (c.extraArgs == null) c.extraArgs = "";
                    if (c.vanillaVersion == null) c.vanillaVersion = "";
                    if (c.fabricVersion == null) c.fabricVersion = "";
                    // Конфиг старой версии лаунчера (до выбора версий): оставляем прежнюю 1.21.1
                    if (!obj.has("vanillaVersion") && (obj.has("nickname") || obj.has("profile"))) {
                        c.vanillaVersion = "1.21.1";
                        c.fabricVersion = "1.21.1";
                    }
                    if (!Game.isValidProfile(c.profile)) c.profile = Game.PROFILE_VANILLA;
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
