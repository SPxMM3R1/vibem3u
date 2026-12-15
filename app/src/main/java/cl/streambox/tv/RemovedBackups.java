package cl.streambox.tv;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URI;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;

/**
 * Respaldos directos quitados desde esta TV («Quitar este respaldo»). El cambio se ve al tiro:
 * mientras el catálogo publicado siga trayendo esa copia, la TV la omite de los respaldos del
 * canal. Cuando Lista M3U ya aplicó el pedido {@code trash-backup}, la copia ya no viene; si no
 * se aplica en el plazo, la entrada vence y el canal vuelve a como estaba.
 */
final class RemovedBackups {
    private static final String PREFS = "removed_backups";
    private static final String KEY = "entries";
    private static final int MAX_ENTRIES = 200;
    static final long MAX_MS = 3L * 24L * 60L * 60L * 1000L;

    static final class Entry {
        final String tvgId;
        final URI uri;
        final long atMillis;

        Entry(String tvgId, URI uri, long atMillis) {
            this.tvgId = tvgId;
            this.uri = uri;
            this.atMillis = atMillis;
        }
    }

    private final SharedPreferences preferences;
    private final List<Entry> entries = new ArrayList<>();

    RemovedBackups(Context context) {
        preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        entries.addAll(parse(preferences.getString(KEY, "")));
    }

    synchronized void add(String tvgId, URI uri, long nowMillis) {
        if (AppStrings.isBlank(tvgId) || uri == null) return;
        for (Iterator<Entry> iterator = entries.iterator(); iterator.hasNext(); ) {
            Entry entry = iterator.next();
            if (expired(entry, nowMillis) || (tvgId.equals(entry.tvgId) && uri.equals(entry.uri))) {
                iterator.remove();
            }
        }
        entries.add(new Entry(tvgId, uri, nowMillis));
        while (entries.size() > MAX_ENTRIES) entries.remove(0);
        save();
    }

    synchronized Channel apply(Channel channel, long nowMillis) {
        return apply(channel, entries, nowMillis);
    }

    static Channel apply(Channel channel, List<Entry> source, long nowMillis) {
        if (channel == null || source == null || source.isEmpty()) return channel;
        Channel result = channel;
        for (Entry entry : source) {
            if (entry == null || expired(entry, nowMillis)) continue;
            if (!channel.getTvgId().equals(entry.tvgId)) continue;
            result = TvVooBackup.withoutDirectBackup(result, entry.uri);
        }
        return result;
    }

    static boolean expired(Entry entry, long nowMillis) {
        return entry == null || nowMillis - entry.atMillis >= MAX_MS;
    }

    private void save() {
        preferences.edit().putString(KEY, serialize(entries)).apply();
    }

    static String serialize(Collection<Entry> values) {
        JSONArray array = new JSONArray();
        for (Entry entry : values) {
            if (entry == null) continue;
            try {
                array.put(new JSONObject()
                        .put("tvgId", entry.tvgId)
                        .put("url", entry.uri.toString())
                        .put("at", entry.atMillis));
            } catch (org.json.JSONException ignored) {
                // Un valor no serializable se omite.
            }
        }
        return array.toString();
    }

    static List<Entry> parse(String text) {
        List<Entry> result = new ArrayList<>();
        if (AppStrings.isBlank(text) || text.length() > 256 * 1024) return result;
        try {
            JSONArray array = new JSONArray(text);
            for (int index = 0; index < array.length() && result.size() < MAX_ENTRIES; index++) {
                JSONObject value = array.optJSONObject(index);
                String tvgId = value == null ? "" : value.optString("tvgId", "").trim();
                String url = value == null ? "" : value.optString("url", "").trim();
                if (tvgId.isEmpty() || tvgId.length() > 600
                        || !(url.startsWith("http://") || url.startsWith("https://"))) continue;
                try {
                    result.add(new Entry(tvgId, URI.create(url), value.optLong("at", 0L)));
                } catch (IllegalArgumentException invalid) {
                    // Dirección dañada: esa señal se omite.
                }
            }
        } catch (org.json.JSONException ignored) {
            // Preferencia dañada: se parte de cero (el catálogo publicado manda).
        }
        return result;
    }
}
