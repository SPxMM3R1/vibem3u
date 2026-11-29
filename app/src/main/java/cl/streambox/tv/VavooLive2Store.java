package cl.streambox.tv;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Lo que Vavoo publica en abierto, guardado en disco para no esperar la red al abrir (0.6.83).
 *
 * <ul>
 *   <li><b>Ids por versión</b>: el número live2 de cada copia de una versión (alias). Con él se
 *       pide el enlace directo y no hace falta el índice (~1,4 MB). Son ids públicos del índice,
 *       no tokens ni URL firmadas: esas nunca se guardan.</li>
 *   <li><b>Índice reducido</b>: id, país, nombre y sus formas ya normalizadas (~500 KB). Una apertura usa
 *       el del disco aunque tenga horas y lo renueva en segundo plano.</li>
 * </ul>
 *
 * <p>Medición (2026-11-29): bajar el índice tarda 3–4 s en un PC con cable y ~14 s en el
 * emulador; el ~92 % de los ids sigue igual 15 h después. Un id que deja de servir se olvida y
 * la versión vuelve a buscarse en el índice.</p>
 *
 * <p>Sin Android (también lo compila {@code local-catalog}): la app le pasa su carpeta de
 * archivos y las pruebas una temporal.</p>
 */
final class VavooLive2Store {
    static final long IDS_TTL_MS = 24L * 60L * 60L * 1000L;
    private static final int MAX_ALIASES = 300;
    private static final int MAX_IDS_PER_ALIAS = 12;
    private static final String INDEX_FILE = "vavoo_live2_index.tsv";
    private static final String IDS_FILE = "vavoo_live2_ids.tsv";
    private static final String INDEX_HEADER = "vavoo-live2-index 2";
    private static final String IDS_HEADER = "vavoo-live2-ids 1";

    private static volatile VavooLive2Store active;

    private final File indexFile;
    private final File idsFile;
    private final Object idsLock = new Object();
    private final Object indexLock = new Object();
    /** alias canónico → ids (y cuándo se guardaron); se lee del disco una sola vez. */
    private Map<String, Remembered> ids;

    VavooLive2Store(File folder) {
        this.indexFile = new File(folder, INDEX_FILE);
        this.idsFile = new File(folder, IDS_FILE);
    }

    static void install(VavooLive2Store store) {
        active = store;
    }

    static VavooLive2Store active() {
        return active;
    }

    /** Clave estable de una versión; vacía si el alias no es válido. */
    static String aliasKey(String alias) {
        String key = TvVooSourceHistory.canonicalAlias(alias == null ? "" : alias.trim());
        return key.indexOf('\t') >= 0 || key.indexOf('\n') >= 0 || key.indexOf('\r') >= 0 ? "" : key;
    }

    // ---- Ids por versión ----

    /** Ids guardados de la versión, en orden de prueba; vacío si no hay o vencieron. */
    List<String> ids(String aliasKey, long now) {
        if (AppStrings.isBlank(aliasKey)) return Collections.emptyList();
        synchronized (idsLock) {
            Remembered value = loadedIds().get(aliasKey);
            if (value == null || now - value.savedAt > IDS_TTL_MS || now < value.savedAt) {
                return Collections.emptyList();
            }
            return value.ids;
        }
    }

    void rememberIds(String aliasKey, List<String> values, long now) {
        if (AppStrings.isBlank(aliasKey) || values == null) return;
        List<String> clean = new ArrayList<>();
        for (String value : values) {
            if (value != null && value.matches("\\d{1,20}") && !clean.contains(value)) clean.add(value);
            if (clean.size() >= MAX_IDS_PER_ALIAS) break;
        }
        if (clean.isEmpty()) return;
        synchronized (idsLock) {
            Map<String, Remembered> map = loadedIds();
            Remembered previous = map.get(aliasKey);
            if (previous != null && previous.ids.equals(clean) && now - previous.savedAt < IDS_TTL_MS / 4) {
                return;
            }
            map.remove(aliasKey);
            map.put(aliasKey, new Remembered(Collections.unmodifiableList(clean), now));
            while (map.size() > MAX_ALIASES) map.remove(map.keySet().iterator().next());
            saveIds(map);
        }
    }

    /** Pone primero la copia que acaba de funcionar, sin cambiar cuándo se aprendió. */
    void promoteId(String aliasKey, String id) {
        if (AppStrings.isBlank(aliasKey) || id == null) return;
        synchronized (idsLock) {
            Map<String, Remembered> map = loadedIds();
            Remembered value = map.get(aliasKey);
            if (value == null || value.ids.isEmpty() || value.ids.get(0).equals(id)
                    || !value.ids.contains(id)) return;
            List<String> ordered = new ArrayList<>(value.ids);
            ordered.remove(id);
            ordered.add(0, id);
            map.put(aliasKey, new Remembered(Collections.unmodifiableList(ordered), value.savedAt));
            saveIds(map);
        }
    }

    void forgetIds(String aliasKey) {
        if (AppStrings.isBlank(aliasKey)) return;
        synchronized (idsLock) {
            if (loadedIds().remove(aliasKey) != null) saveIds(ids);
        }
    }

    private Map<String, Remembered> loadedIds() {
        if (ids != null) return ids;
        ids = new LinkedHashMap<>();
        if (!idsFile.isFile()) return ids;
        try (BufferedReader reader = reader(idsFile)) {
            if (!IDS_HEADER.equals(reader.readLine())) return ids;
            String line;
            while ((line = reader.readLine()) != null) {
                String[] parts = line.split("\t", -1);
                if (parts.length != 3 || parts[0].isEmpty()) continue;
                long savedAt;
                try {
                    savedAt = Long.parseLong(parts[1]);
                } catch (NumberFormatException ignored) {
                    continue;
                }
                List<String> list = new ArrayList<>();
                for (String id : parts[2].split(",")) {
                    if (id.matches("\\d{1,20}")) list.add(id);
                }
                if (!list.isEmpty()) ids.put(parts[0], new Remembered(Collections.unmodifiableList(list), savedAt));
            }
        } catch (IOException ignored) {
            ids.clear();
        }
        return ids;
    }

    private void saveIds(Map<String, Remembered> map) {
        StringBuilder text = new StringBuilder(IDS_HEADER).append('\n');
        for (Map.Entry<String, Remembered> entry : map.entrySet()) {
            text.append(entry.getKey()).append('\t').append(entry.getValue().savedAt).append('\t')
                    .append(String.join(",", entry.getValue().ids)).append('\n');
        }
        try {
            writeAtomically(idsFile, text.toString());
        } catch (IOException ignored) {
            // Sin disco se sigue con el índice: solo se pierde el atajo.
        }
    }

    // ---- Índice reducido ----

    /** Índice guardado y cuándo se bajó; null si no hay o no se puede leer. */
    Snapshot readIndex() {
        synchronized (indexLock) {
            if (!indexFile.isFile()) return null;
            try (BufferedReader reader = reader(indexFile)) {
                String header = reader.readLine();
                if (header == null || !header.startsWith(INDEX_HEADER + "\t")) return null;
                long loadedAt = Long.parseLong(header.substring(INDEX_HEADER.length() + 1).trim());
                List<VavooSessionClient.CatalogEntry> entries = new ArrayList<>();
                String line;
                // Solo separar texto: los nombres normalizados vienen guardados (sin regex
                // ni Normalizer por entrada al abrir la app).
                while ((line = reader.readLine()) != null) {
                    String[] parts = line.split("\t", -1);
                    if (parts.length != 8 || parts[0].isEmpty() || AppStrings.isBlank(parts[2])) continue;
                    String group = parts[1];
                    entries.add(new VavooSessionClient.CatalogEntry(
                            parts[0], parts[2], VavooSessionClient.baseCountry(group), group,
                            parts[3], parts[4], parts[5], parts[6],
                            parts[7].indexOf('b') >= 0, parts[7].indexOf('h') >= 0));
                }
                return entries.isEmpty() ? null : new Snapshot(Collections.unmodifiableList(entries), loadedAt);
            } catch (IOException | RuntimeException ignored) {
                return null;
            }
        }
    }

    void writeIndex(List<VavooSessionClient.CatalogEntry> entries, long loadedAt) {
        if (entries == null || entries.isEmpty()) return;
        StringBuilder text = new StringBuilder(entries.size() * 32);
        text.append(INDEX_HEADER).append('\t').append(loadedAt).append('\n');
        for (VavooSessionClient.CatalogEntry entry : entries) {
            text.append(entry.id).append('\t').append(oneLine(entry.group)).append('\t')
                    .append(oneLine(entry.name)).append('\t')
                    .append(oneLine(entry.exactName)).append('\t')
                    .append(oneLine(entry.relaxedName)).append('\t')
                    .append(oneLine(entry.countryKey)).append('\t')
                    .append(oneLine(entry.number)).append('\t')
                    .append(entry.backupOrLocal ? "b" : "").append(entry.hd ? "h" : "").append('\n');
        }
        synchronized (indexLock) {
            try {
                writeAtomically(indexFile, text.toString());
            } catch (IOException ignored) {
                // La próxima apertura lo bajará de nuevo.
            }
        }
    }

    private static String oneLine(String value) {
        if (value == null) return "";
        return value.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ');
    }

    private static BufferedReader reader(File file) throws IOException {
        return new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8));
    }

    private static void writeAtomically(File file, String text) throws IOException {
        File folder = file.getParentFile();
        if (folder != null && !folder.isDirectory() && !folder.mkdirs()) {
            throw new IOException("Sin carpeta para " + file.getName());
        }
        File temp = new File(folder, file.getName() + ".tmp");
        try (BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(new FileOutputStream(temp), StandardCharsets.UTF_8))) {
            writer.write(text);
        }
        if (!temp.renameTo(file)) {
            if (!file.delete() || !temp.renameTo(file)) {
                temp.delete();
                throw new IOException("No se pudo guardar " + file.getName());
            }
        }
    }

    static final class Snapshot {
        final List<VavooSessionClient.CatalogEntry> entries;
        final long loadedAt;

        Snapshot(List<VavooSessionClient.CatalogEntry> entries, long loadedAt) {
            this.entries = entries;
            this.loadedAt = loadedAt;
        }
    }

    private static final class Remembered {
        final List<String> ids;
        final long savedAt;

        Remembered(List<String> ids, long savedAt) {
            this.ids = ids;
            this.savedAt = savedAt;
        }
    }
}
