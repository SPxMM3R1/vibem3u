package cl.streambox.tv;

import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Fast, persistent representation of an already parsed XMLTV document. */
final class EpgSnapshotCache {
    private static final int MAGIC = 0x56455047; // VEPG
    // v2 añade la sinopsis (<desc>); v3 (0.6.27) los canales que comparten guía
    // (data-guide-of); v4 añade las categorías (<category>) por programa. Las v3 sin
    // categorías se siguen leyendo (quedan con la lista vacía); las anteriores se regeneran.
    private static final int FORMAT_VERSION = 4;
    private static final int LEGACY_FORMAT_VERSION = 3;
    private static final int MAX_SNAPSHOTS = 4;
    private static final int MAX_PROGRAMMES = 250_000;
    private static final int MAX_STRING_BYTES = 256 * 1024;

    private final File directory;

    EpgSnapshotCache(File directory) {
        this.directory = directory;
        if (!directory.exists()) {
            //noinspection ResultOfMethodCallIgnored
            directory.mkdirs();
        }
    }

    synchronized EpgData load(String url, byte[] xmlBytes) {
        return loadFingerprint(url, fingerprint(xmlBytes));
    }

    /** 0.6.26: valida con la huella SHA-256 (hex) guardada en la caché, sin leer el XML. */
    synchronized EpgData loadDigest(String url, String sha256Hex) {
        byte[] fingerprint = unhex(sha256Hex);
        return fingerprint == null ? null : loadFingerprint(url, fingerprint);
    }

    synchronized void storeDigest(String url, String sha256Hex, EpgData data) {
        byte[] fingerprint = unhex(sha256Hex);
        if (fingerprint != null) storeFingerprint(url, fingerprint, data);
    }

    private EpgData loadFingerprint(String url, byte[] expectedFingerprint) {
        File file = snapshotFile(url);
        if (!file.isFile() || file.length() <= 0 || file.length() > Integer.MAX_VALUE) return null;
        try {
            // 0.6.72: el archivo entero de una vez y lectura directa del arreglo. Con
            // DataInputStream (cuatro read() sincronizados por número y un arreglo por texto)
            // la guía guardada tardaba ~5 s de CPU en abrir en el emulador.
            java.nio.ByteBuffer input = java.nio.ByteBuffer.wrap(
                    java.nio.file.Files.readAllBytes(file.toPath()));
            if (input.getInt() != MAGIC) {
                remove(file);
                return null;
            }
            int version = input.getInt();
            if (version != FORMAT_VERSION && version != LEGACY_FORMAT_VERSION) {
                remove(file);
                return null;
            }
            int fingerprintLength = input.getInt();
            if (fingerprintLength != expectedFingerprint.length) {
                remove(file);
                return null;
            }
            byte[] storedFingerprint = new byte[fingerprintLength];
            input.get(storedFingerprint);
            if (!Arrays.equals(expectedFingerprint, storedFingerprint)) {
                remove(file);
                return null;
            }

            int count = input.getInt();
            if (count < 0 || count > MAX_PROGRAMMES) {
                remove(file);
                return null;
            }
            List<EpgProgramme> programmes = new ArrayList<>(count);
            // 0.6.26: canal y título se repiten miles de veces; una sola copia. La sinopsis ya no
            // (0.6.72): comparar textos largos en el mapa costaba ~0,5 s de CPU por arranque y la
            // guía de Lista 1 (4 MB) apenas repite sinopsis.
            java.util.HashMap<String, String> pool = new java.util.HashMap<>();
            for (int index = 0; index < count; index++) {
                String channelId = pooled(pool, readString(input));
                String title = pooled(pool, readString(input));
                long startMillis = input.getLong();
                long stopMillis = input.getLong();
                String description = readString(input);
                List<String> categories = null;
                if (version >= FORMAT_VERSION) {
                    int categoryCount = input.getInt();
                    if (categoryCount < 0
                            || categoryCount > EpgCategories.MAX_CATEGORIES_PER_PROGRAMME) {
                        throw new IOException("Categorías EPG fuera de límite.");
                    }
                    if (categoryCount > 0) {
                        categories = new ArrayList<>(categoryCount);
                        for (int categoryIndex = 0; categoryIndex < categoryCount; categoryIndex++) {
                            categories.add(pooled(pool, readString(input)));
                        }
                    }
                }
                if (AppStrings.isBlank(channelId) || AppStrings.isBlank(title) || stopMillis <= startMillis) {
                    throw new IOException("La instantánea EPG no es válida.");
                }
                programmes.add(version >= FORMAT_VERSION
                        ? EpgProgramme.fromSnapshot(
                                channelId, title, startMillis, stopMillis, description, categories)
                        : EpgProgramme.fromSnapshot(
                                channelId, title, startMillis, stopMillis, description));
            }
            int aliasCount = input.getInt();
            if (aliasCount < 0 || aliasCount > MAX_PROGRAMMES) {
                remove(file);
                return null;
            }
            java.util.Map<String, String> aliases = new java.util.LinkedHashMap<>();
            for (int index = 0; index < aliasCount; index++) {
                String alias = pooled(pool, readString(input));
                aliases.put(alias, pooled(pool, readString(input)));
            }
            file.setLastModified(System.currentTimeMillis());
            return new EpgData(programmes, aliases);
        } catch (IOException | RuntimeException error) {
            remove(file);
            return null;
        }
    }

    synchronized void store(String url, byte[] xmlBytes, EpgData data) {
        storeFingerprint(url, fingerprint(xmlBytes), data);
    }

    private void storeFingerprint(String url, byte[] sourceFingerprint, EpgData data) {
        if (data == null || data.getProgrammeCount() <= 0) return;
        List<EpgProgramme> programmes = data.getProgrammes();
        if (programmes.size() > MAX_PROGRAMMES) return;

        File target = snapshotFile(url);
        File temporary = new File(directory, target.getName() + ".tmp");
        try (FileOutputStream fileOutput = new FileOutputStream(temporary);
             DataOutputStream output = new DataOutputStream(new BufferedOutputStream(fileOutput))) {
            output.writeInt(MAGIC);
            output.writeInt(FORMAT_VERSION);
            output.writeInt(sourceFingerprint.length);
            output.write(sourceFingerprint);
            output.writeInt(programmes.size());
            for (EpgProgramme programme : programmes) {
                writeString(output, programme.getChannelId());
                writeString(output, programme.getTitle());
                output.writeLong(programme.getStartMillis());
                output.writeLong(programme.getStopMillis());
                writeString(output, programme.getDescription());
                List<String> categories = programme.getCategories();
                output.writeInt(categories.size());
                for (String category : categories) {
                    writeString(output, category);
                }
            }
            java.util.Map<String, String> aliases = data.getGuideAliases();
            output.writeInt(aliases.size());
            for (java.util.Map.Entry<String, String> entry : aliases.entrySet()) {
                writeString(output, entry.getKey());
                writeString(output, entry.getValue());
            }
            output.flush();
            fileOutput.getFD().sync();
        } catch (IOException error) {
            remove(temporary);
            return;
        }

        if (target.exists() && !target.delete()) {
            remove(temporary);
            return;
        }
        if (!temporary.renameTo(target)) {
            remove(temporary);
            return;
        }
        target.setLastModified(System.currentTimeMillis());
        trim();
    }

    private void trim() {
        File[] files = directory.listFiles((dir, name) -> name.endsWith(".bin"));
        if (files == null || files.length <= MAX_SNAPSHOTS) return;
        Arrays.sort(files, new Comparator<>() {
            @Override
            public int compare(File first, File second) {
                return Long.compare(second.lastModified(), first.lastModified());
            }
        });
        for (int index = MAX_SNAPSHOTS; index < files.length; index++) {
            remove(files[index]);
        }
    }

    private File snapshotFile(String url) {
        return new File(directory, hex(fingerprint(url.getBytes(StandardCharsets.UTF_8))) + ".bin");
    }

    private static String readString(java.nio.ByteBuffer input) throws IOException {
        int length = input.getInt();
        if (length < 0 || length > MAX_STRING_BYTES || length > input.remaining()) {
            throw new IOException("Texto EPG fuera de límite.");
        }
        if (length == 0) return "";
        String value = new String(input.array(), input.arrayOffset() + input.position(), length,
                StandardCharsets.UTF_8);
        input.position(input.position() + length);
        return value;
    }

    private static void writeString(DataOutputStream output, String value) throws IOException {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_STRING_BYTES) {
            throw new IOException("Texto EPG fuera de límite.");
        }
        output.writeInt(bytes.length);
        output.write(bytes);
    }

    static String pooled(java.util.Map<String, String> pool, String value) {
        if (value == null || value.isEmpty()) return value;
        String existing = pool.putIfAbsent(value, value);
        return existing == null ? value : existing;
    }

    private static byte[] unhex(String value) {
        if (value == null || value.length() != 64) return null;
        byte[] result = new byte[32];
        for (int index = 0; index < 32; index++) {
            int high = Character.digit(value.charAt(index * 2), 16);
            int low = Character.digit(value.charAt(index * 2 + 1), 16);
            if (high < 0 || low < 0) return null;
            result[index] = (byte) ((high << 4) | low);
        }
        return result;
    }

    private static byte[] fingerprint(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 no está disponible.", impossible);
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder result = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            result.append(String.format(Locale.ROOT, "%02x", value & 0xff));
        }
        return result.toString();
    }

    private static void remove(File file) {
        if (file != null) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }
    }
}
