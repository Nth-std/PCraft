package privacraft;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Каталог версий из официальных источников: манифест Mojang и Fabric meta.
 * Кэш на час — как и манифест, по которому качается сама игра.
 */
public final class Versions {

    /** Запись каталога: id, тип (release/snapshot/old_beta/old_alpha/fabric), дата. */
    public record Entry(String id, String kind, String date, boolean fabric) {
        public boolean isRelease() { return !fabric && "release".equals(kind); }
        public boolean isSnapshot() { return !fabric && "snapshot".equals(kind); }
        public boolean isOld() { return !fabric && ("old_beta".equals(kind) || "old_alpha".equals(kind)); }
    }

    private static final String FABRIC_GAME = "https://meta.fabricmc.net/v2/versions/game";
    private static final long TTL = 60L * 60 * 1000; // 1 час

    private static List<Entry> mojangCache;
    private static List<Entry> fabricCache;
    private static long mojangAt, fabricAt;

    private Versions() {}

    /** Все версии официального манифеста Mojang (новые сверху). */
    public static synchronized List<Entry> mojang(Game.Ui ui) throws Exception {
        if (mojangCache != null && System.currentTimeMillis() - mojangAt <= TTL) return mojangCache;
        List<Entry> out = new ArrayList<>();
        for (JsonElement el : Json.arr(Game.manifest(ui).get("versions"))) {
            JsonObject v = Json.obj(el);
            String t = Json.str(v, "releaseTime", "");
            out.add(new Entry(Json.str(v, "id", ""), Json.str(v, "type", "release"),
                    t.length() >= 10 ? t.substring(0, 10) : "", false));
        }
        mojangCache = out;
        mojangAt = System.currentTimeMillis();
        return out;
    }

    /** Версии игры, поддержанные Fabric (в порядке meta.fabricmc.net: новые сверху). */
    public static synchronized List<Entry> fabric() throws Exception {
        if (fabricCache != null && System.currentTimeMillis() - fabricAt <= TTL) return fabricCache;
        List<Entry> out = new ArrayList<>();
        for (JsonElement el : Json.arr(Json.COMPACT.fromJson(Net.getString(FABRIC_GAME), JsonElement.class))) {
            JsonObject v = Json.obj(el);
            out.add(new Entry(Json.str(v, "version", ""), "fabric", "", true));
        }
        fabricCache = out;
        fabricAt = System.currentTimeMillis();
        return out;
    }
}
