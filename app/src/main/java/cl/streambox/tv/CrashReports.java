package cl.streambox.tv;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Informes de cierre guardados en disco al caer (#110); el envío a GitHub va en
 * {@code CrashReportSender}, que usa de acá el título, la firma y las reglas anti-spam.
 *
 * <p>Pura a propósito, sin Android: la app pasa versión, equipo y hora, y las pruebas usan
 * archivos temporales. El informe nunca lleva canal, URL ni listas, y todo texto pasa por
 * {@link #sanitize(String)} antes de escribirse: nada de tokens ni URL firmadas en disco.
 */
final class CrashReports {
    static final String LOG_TAG = "VibeM3U-Startup";
    /** Tope duro del informe completo, en bytes UTF-8. */
    static final int MAX_REPORT_BYTES = 12 * 1024;
    /** Máximo de informes pendientes en disco; el más viejo se borra. */
    static final int MAX_PENDING = 3;
    /** Espera tras abrir el primer canal antes de enviar los pendientes, en milisegundos. */
    static final long SEND_DELAY_MS = 20_000L;
    /** Una firma ya enviada no se reenvía dentro de esta ventana (7 días). */
    static final long SIGNATURE_WINDOW_MS = 7L * 24L * 60L * 60L * 1000L;
    /** Ventana del tope de issues por día: las últimas 24 horas. */
    static final long DAY_MS = 24L * 60L * 60L * 1000L;
    /** Máximo de issues de cierre por día. */
    static final int MAX_ISSUES_PER_DAY = 3;
    /** Fallos de envío tolerados por informe; al llegar se borra el pendiente. */
    static final int MAX_SEND_FAILURES = 5;
    /** Tope de la sección del hilo {@code main} de una traza ANR, en bytes UTF-8. */
    static final int MAX_ANR_TRACE_BYTES = 8 * 1024;
    /** Cuánto puede diferir un pendiente Java de un {@code REASON_CRASH} para ser el mismo cierre. */
    static final long NEARBY_MS = 10_000L;
    /** Cuánto de la traza ANR se lee como máximo antes de quedarse solo con {@code main}. */
    static final int MAX_ANR_RAW_BYTES = 512 * 1024;
    /** Tope por línea de la pila: un mensaje enorme no debe comerse los marcos al cortar a 12 KB. */
    private static final int MAX_STACK_LINE_BYTES = 2 * 1024;

    // Valores de android.app.ApplicationExitInfo (API 30+), repetidos para no arrastrar
    // Android a las pruebas puras. VibeApplication pasa las constantes de la plataforma.
    static final int REASON_CRASH = 4;
    static final int REASON_CRASH_NATIVE = 5;
    static final int REASON_ANR = 6;

    private static final String APP_PACKAGE = "cl.streambox.tv";
    private static final Pattern URL = Pattern.compile("(?i)https?://\\S+");
    private static final Pattern SECRET_VALUE = Pattern.compile(
            "(?i)\\b(token|key|auth|sig)=[^\\s&,;\"')\\]}]+");
    private static final Pattern AUTHORIZATION = Pattern.compile(
            "(?im)(Authorization\\s*[:=]\\s*).*$");
    private static final Pattern IPV4 = Pattern.compile(
            "\\b(?:(?:25[0-5]|2[0-4][0-9]|1[0-9]{2}|[1-9]?[0-9])\\.){3}"
                    + "(?:25[0-5]|2[0-4][0-9]|1[0-9]{2}|[1-9]?[0-9])\\b");

    private CrashReports() {
    }

    // ---- Saneado y topes ----

    /**
     * Quita lo que no debe salir de la tele: toda URL pasa a {@code <url>}, el valor de
     * {@code token=}/{@code key=}/{@code auth=}/{@code sig=} y del encabezado
     * {@code Authorization:} a {@code <oculto>}, y toda IPv4 a {@code <ip>}.
     */
    static String sanitize(String text) {
        if (text == null) return "";
        String clean = URL.matcher(text).replaceAll("<url>");
        clean = SECRET_VALUE.matcher(clean).replaceAll("$1=<oculto>");
        clean = AUTHORIZATION.matcher(clean).replaceAll("$1<oculto>");
        clean = IPV4.matcher(clean).replaceAll("<ip>");
        return clean;
    }

    /** Recorta a lo más {@code maxBytes} bytes UTF-8, sin partir un carácter. */
    static String limitBytes(String text, int maxBytes) {
        if (text == null || maxBytes <= 0) return "";
        if (text.getBytes(StandardCharsets.UTF_8).length <= maxBytes) return text;
        StringBuilder out = new StringBuilder(Math.min(text.length(), maxBytes));
        int bytes = 0;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            int size = cp < 0x80 ? 1 : cp < 0x800 ? 2 : cp < 0x10000 ? 3 : 4;
            if (bytes + size > maxBytes) break;
            out.appendCodePoint(cp);
            bytes += size;
            i += Character.charCount(cp);
        }
        return out.toString();
    }

    // ---- Informe de un cierre Java ----

    /** Informe de una excepción no atrapada; saneado y cortado a {@link #MAX_REPORT_BYTES}. */
    static String buildReport(String versionName, int versionCode, String buildType,
            String manufacturer, String model, int sdkInt, long timestampMillis,
            String threadName, Throwable error) {
        StringBuilder report = new StringBuilder();
        appendHeader(report, versionName, versionCode, buildType,
                manufacturer, model, sdkInt, timestampMillis);
        report.append("hilo=").append(oneLine(threadName)).append('\n');
        report.append(capLongLines(formatStackTrace(error), MAX_STACK_LINE_BYTES));
        return limitBytes(sanitize(report.toString()), MAX_REPORT_BYTES);
    }

    /** Informe de un cierre que no pasó por Java (ANR o nativo), desde ApplicationExitInfo. */
    static String buildExitReport(String versionName, int versionCode, String buildType,
            String manufacturer, String model, int sdkInt, long timestampMillis,
            int reason, int status, String description, String mainTrace) {
        StringBuilder report = new StringBuilder();
        appendHeader(report, versionName, versionCode, buildType,
                manufacturer, model, sdkInt, timestampMillis);
        report.append("motivo=").append(reasonLabel(reason)).append('\n');
        report.append("estado=").append(status).append('\n');
        if (description != null && !description.trim().isEmpty()) {
            report.append("descripcion=").append(oneLine(description)).append('\n');
        }
        if (mainTrace != null && !mainTrace.isEmpty()) {
            report.append(limitBytes(sanitize(mainTrace), MAX_ANR_TRACE_BYTES)).append('\n');
        }
        return limitBytes(sanitize(report.toString()), MAX_REPORT_BYTES);
    }

    private static void appendHeader(StringBuilder report, String versionName, int versionCode,
            String buildType, String manufacturer, String model, int sdkInt,
            long timestampMillis) {
        report.append("VibeM3U ").append(oneLine(versionName))
                .append(" (").append(versionCode).append(") ").append(oneLine(buildType))
                .append('\n');
        report.append("fabricante=").append(oneLine(manufacturer)).append('\n');
        report.append("modelo=").append(oneLine(model)).append('\n');
        report.append("sdk=").append(sdkInt).append('\n');
        report.append("hora=").append(timestampMillis).append('\n');
    }

    static String formatStackTrace(Throwable error) {
        if (error == null) return "";
        StringWriter writer = new StringWriter();
        error.printStackTrace(new PrintWriter(writer));
        return writer.toString();
    }

    // ---- Firma y título (los usa el envío a GitHub; van acá porque son puros) ----

    /**
     * SHA-256 de la excepción + primeros 5 marcos de la app, en hex. No incluye el mensaje:
     * el mismo error con otro texto firma igual.
     */
    static String signature(Throwable error) {
        if (error == null) return sha256("");
        return signature(error.getClass().getName(), error.getStackTrace());
    }

    static String signature(String exceptionName, StackTraceElement[] frames) {
        StringBuilder material = new StringBuilder(oneLine(exceptionName));
        for (StackTraceElement frame : appFrames(frames, 5)) {
            material.append('\n').append(formatFrame(frame));
        }
        return sha256(material.toString());
    }

    /** `Cierre de la app: <Excepción> en <Clase.método:línea>`, con el primer marco de la app. */
    static String title(Throwable error) {
        if (error == null) return "Cierre de la app: sin excepción en sin marco";
        String exception = error.getClass().getSimpleName();
        List<StackTraceElement> frames = appFrames(error.getStackTrace(), 1);
        String frame = frames.isEmpty() ? "sin marco" : formatFrame(frames.get(0));
        return "Cierre de la app: " + exception + " en " + frame;
    }

    /** Título para ANR/cierre nativo: `Cierre de la app: ANR en <primer marco de main>`. */
    static String exitTitle(int reason, String mainTrace) {
        String label = reasonLabel(reason);
        if (reason == REASON_ANR) {
            return "Cierre de la app: ANR en " + firstTraceFrame(mainTrace);
        }
        return "Cierre de la app: " + label;
    }

    // ---- Título, firma y cuerpo desde el informe guardado en disco ----

    /** Título de un informe ya saneado, con el mismo formato que {@link #title(Throwable)}. */
    static String titleFromReport(String report) {
        if (report == null || report.isEmpty()) return "Cierre de la app: sin excepción en sin marco";
        String[] lines = report.split("\\r?\\n", -1);
        String motivo = headerValue(lines, "motivo=");
        if (motivo != null && !motivo.isEmpty()) {
            if ("ANR".equals(motivo)) {
                return "Cierre de la app: ANR en " + firstReportFrame(lines);
            }
            return "Cierre de la app: " + motivo;
        }
        String exception = simpleExceptionName(exceptionNameFromLine(firstContentLine(lines)));
        List<String> frames = firstReportFrames(lines, 1);
        String frame = frames.isEmpty() ? "sin marco" : frames.get(0);
        return "Cierre de la app: " + exception + " en " + frame;
    }

    /**
     * Firma de un informe guardado: excepción (o motivo) + primeros 5 marcos de la app, igual que
     * {@link #signature(Throwable)}, para que el mismo cierre firme igual leído del disco.
     */
    static String signatureFromReport(String report) {
        if (report == null || report.isEmpty()) return sha256("");
        String[] lines = report.split("\\r?\\n", -1);
        String motivo = headerValue(lines, "motivo=");
        String exception = motivo != null && !motivo.isEmpty() ? motivo
                : exceptionNameFromLine(firstContentLine(lines));
        StringBuilder material = new StringBuilder(exception);
        for (String frame : firstReportFrames(lines, 5)) {
            material.append('\n').append(frame);
        }
        return sha256(material.toString());
    }

    /** Cuerpo del issue: el informe saneado en un bloque de código y el pie con la versión. */
    static String issueBody(String report, String versionName) {
        String clean = limitBytes(sanitize(report), MAX_REPORT_BYTES).replace("```", "`` `");
        StringBuilder body = new StringBuilder("```\n").append(clean);
        if (!clean.endsWith("\n")) body.append('\n');
        body.append("```\n\nEnviado automáticamente por VibeM3U ")
                .append(oneLine(versionName)).append(".\n");
        return body.toString();
    }

    // ---- Reglas anti-spam del envío ----

    /** La firma ya se envió en los últimos 7 días; no se crea otro issue. */
    static boolean hasSentSignatureWithin(Map<String, Long> lastSentBySignature,
            String signature, long nowMillis) {
        if (lastSentBySignature == null || signature == null) return false;
        Long sentAt = lastSentBySignature.get(signature);
        return sentAt != null && sentAt.longValue() <= nowMillis
                && nowMillis - sentAt.longValue() < SIGNATURE_WINDOW_MS;
    }

    /** Ya van {@link #MAX_ISSUES_PER_DAY} issues en las últimas 24 horas. */
    static boolean dailyLimitReached(Iterable<Long> sentAtMillis, long nowMillis) {
        if (sentAtMillis == null) return false;
        int count = 0;
        for (Long sentAt : sentAtMillis) {
            if (sentAt != null && sentAt.longValue() <= nowMillis
                    && nowMillis - sentAt.longValue() < DAY_MS) {
                count++;
                if (count >= MAX_ISSUES_PER_DAY) return true;
            }
        }
        return false;
    }

    /** Un informe con este número de fallos de envío se borra en vez de reintentar para siempre. */
    static boolean shouldDiscardAfterFailures(int failures) {
        return failures >= MAX_SEND_FAILURES;
    }

    private static String headerValue(String[] lines, String prefix) {
        for (String line : lines) {
            if (line.startsWith(prefix)) return line.substring(prefix.length()).trim();
        }
        return null;
    }

    /** Primera línea que no es encabezado del informe: en un crash Java, la excepción. */
    private static String firstContentLine(String[] lines) {
        for (String line : lines) {
            if (line.isEmpty() || line.startsWith("VibeM3U ")
                    || line.startsWith("fabricante=") || line.startsWith("modelo=")
                    || line.startsWith("sdk=") || line.startsWith("hora=")
                    || line.startsWith("hilo=") || line.startsWith("motivo=")
                    || line.startsWith("estado=") || line.startsWith("descripcion=")) {
                continue;
            }
            return line;
        }
        return null;
    }

    private static String exceptionNameFromLine(String line) {
        if (line == null) return "sin excepción";
        String text = line.trim();
        int colon = text.indexOf(':');
        String candidate = colon > 0 ? text.substring(0, colon) : text;
        int space = candidate.indexOf(' ');
        if (space >= 0) candidate = candidate.substring(0, space);
        candidate = candidate.trim();
        return candidate.isEmpty() ? "sin excepción" : candidate;
    }

    private static String simpleExceptionName(String exceptionName) {
        int dot = exceptionName.lastIndexOf('.');
        return dot >= 0 && dot + 1 < exceptionName.length()
                ? exceptionName.substring(dot + 1) : exceptionName;
    }

    /** Marcos `at Clase.método(Archivo.java:línea)` normalizados a `Clase.método:línea`. */
    private static List<String> reportFrames(String[] lines) {
        List<String> frames = new ArrayList<>();
        for (String line : lines) {
            String trimmed = line.trim();
            if (!trimmed.startsWith("at ")) continue;
            String raw = trimmed.substring(3).trim();
            int paren = raw.indexOf('(');
            if (paren < 0) {
                frames.add(raw);
                continue;
            }
            String head = raw.substring(0, paren).trim();
            int end = raw.endsWith(")") ? raw.length() - 1 : raw.length();
            String inside = raw.substring(paren + 1, Math.max(paren + 1, end)).trim();
            int colon = inside.lastIndexOf(':');
            String number = colon >= 0 ? inside.substring(colon + 1).trim() : "";
            frames.add(head + ":" + (isLineNumber(number) ? number : "-1"));
        }
        return frames;
    }

    private static boolean isLineNumber(String text) {
        if (text == null || text.isEmpty()) return false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (i == 0 && c == '-' && text.length() > 1) continue;
            if (c < '0' || c > '9') return false;
        }
        return true;
    }

    /** Primeros marcos de la app del informe; si no tiene, los primeros a secas. */
    private static List<String> firstReportFrames(String[] lines, int limit) {
        List<String> picked = new ArrayList<>();
        for (String frame : reportFrames(lines)) {
            if (isAppFrame(frame)) {
                picked.add(frame);
                if (picked.size() >= limit) return picked;
            }
        }
        if (!picked.isEmpty()) return picked;
        for (String frame : reportFrames(lines)) {
            picked.add(frame);
            if (picked.size() >= limit) break;
        }
        return picked;
    }

    private static boolean isAppFrame(String normalizedFrame) {
        int colon = normalizedFrame.lastIndexOf(':');
        String head = colon >= 0 ? normalizedFrame.substring(0, colon) : normalizedFrame;
        int dot = head.lastIndexOf('.');
        String className = dot >= 0 ? head.substring(0, dot) : head;
        return className.startsWith(APP_PACKAGE);
    }

    private static String firstReportFrame(String[] lines) {
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.startsWith("at ")) return trimmed.substring(3).trim();
        }
        return "sin marco";
    }

    /** Primeros marcos de la app; si la excepción no tiene ninguno, los primeros a secas. */
    private static List<StackTraceElement> appFrames(StackTraceElement[] frames, int limit) {
        List<StackTraceElement> picked = new ArrayList<>();
        if (frames == null) return picked;
        for (StackTraceElement frame : frames) {
            if (frame != null && frame.getClassName().startsWith(APP_PACKAGE)) {
                picked.add(frame);
                if (picked.size() >= limit) return picked;
            }
        }
        if (!picked.isEmpty()) return picked;
        for (StackTraceElement frame : frames) {
            if (frame != null) {
                picked.add(frame);
                if (picked.size() >= limit) break;
            }
        }
        return picked;
    }

    private static String formatFrame(StackTraceElement frame) {
        return frame.getClassName() + "." + frame.getMethodName() + ":" + frame.getLineNumber();
    }

    private static String firstTraceFrame(String mainTrace) {
        if (mainTrace == null) return "sin marco";
        for (String line : mainTrace.split("\\r?\\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("at ")) return trimmed.substring(3).trim();
        }
        return "sin marco";
    }

    private static String sha256(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            return Integer.toHexString(text.hashCode());
        }
    }

    // ---- Pendientes en disco ----

    /** Carpeta de informes pendientes bajo {@code filesDir}. */
    static File pendingDir(File filesDir) {
        return new File(filesDir, "crash");
    }

    /**
     * Escribe el informe como {@code pending-<millis>.txt}, saneado y cortado, y deja a lo
     * más {@link #MAX_PENDING} pendientes borrando el más viejo. Devuelve el archivo escrito.
     */
    static File writePending(File crashDir, String report, long timestampMillis) throws IOException {
        if (crashDir == null) throw new IOException("Sin carpeta de informes");
        if (!crashDir.isDirectory() && !crashDir.mkdirs() && !crashDir.isDirectory()) {
            throw new IOException("No se pudo crear la carpeta de informes");
        }
        String content = limitBytes(sanitize(report), MAX_REPORT_BYTES);
        long millis = timestampMillis;
        File target = pendingFile(crashDir, millis);
        while (target.exists()) {
            millis++;
            target = pendingFile(crashDir, millis);
        }
        try (OutputStream out = new FileOutputStream(target)) {
            out.write(content.getBytes(StandardCharsets.UTF_8));
            out.flush();
        }
        prunePending(crashDir);
        return target;
    }

    /** Lee un pendiente acotado a {@link #MAX_REPORT_BYTES}; el archivo ya viene saneado. */
    static String readReport(File file) throws IOException {
        if (file == null) throw new IOException("Sin informe de cierre");
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (InputStream input = new FileInputStream(file)) {
            byte[] chunk = new byte[8192];
            int remaining = MAX_REPORT_BYTES;
            while (remaining > 0) {
                int read = input.read(chunk, 0, Math.min(chunk.length, remaining));
                if (read < 0) break;
                buffer.write(chunk, 0, read);
                remaining -= read;
            }
        }
        return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
    }

    private static File pendingFile(File crashDir, long millis) {
        return new File(crashDir, "pending-" + millis + ".txt");
    }

    /** Borra los pendientes más viejos hasta quedar en {@link #MAX_PENDING}. */
    static void prunePending(File crashDir) {
        List<File> pending = listPending(crashDir);
        while (pending.size() > MAX_PENDING) {
            File oldest = pending.remove(0);
            if (!oldest.delete()) break;
        }
    }

    /** Pendientes válidos, del más viejo al más nuevo según la hora del nombre. */
    static List<File> listPending(File crashDir) {
        List<File> pending = new ArrayList<>();
        if (crashDir == null) return pending;
        File[] files = crashDir.listFiles();
        if (files == null) return pending;
        for (File file : files) {
            if (file.isFile() && pendingMillis(file) >= 0L) pending.add(file);
        }
        Collections.sort(pending, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return Long.compare(pendingMillis(a), pendingMillis(b));
            }
        });
        return pending;
    }

    /** Hora de un nombre `pending-<millis>.txt`; -1 si el nombre no calza. */
    static long pendingMillis(File file) {
        if (file == null) return -1L;
        String name = file.getName();
        if (!name.startsWith("pending-") || !name.endsWith(".txt")) return -1L;
        try {
            return Long.parseLong(name.substring("pending-".length(), name.length() - ".txt".length()));
        } catch (NumberFormatException | IndexOutOfBoundsException e) {
            return -1L;
        }
    }

    /** Hay un pendiente Java a ±{@link #NEARBY_MS} de la hora dada (es el mismo cierre). */
    static boolean hasNearbyPending(File crashDir, long timestampMillis) {
        return hasNearbyPending(listPending(crashDir), timestampMillis);
    }

    static boolean hasNearbyPending(List<File> pending, long timestampMillis) {
        if (pending == null) return false;
        for (File file : pending) {
            long millis = pendingMillis(file);
            if (millis >= 0L && Math.abs(millis - timestampMillis) <= NEARBY_MS) return true;
        }
        return false;
    }

    // ---- Cierres que no pasan por Java ----

    /** Solo ANR, cierre nativo y crash Java cuentan; el resto (salir, matar, etc.) no. */
    static boolean isTrackedExitReason(int reason) {
        return reason == REASON_ANR || reason == REASON_CRASH_NATIVE || reason == REASON_CRASH;
    }

    static String reasonLabel(int reason) {
        switch (reason) {
            case REASON_ANR:
                return "ANR";
            case REASON_CRASH_NATIVE:
                return "CRASH_NATIVE";
            case REASON_CRASH:
                return "CRASH";
            default:
                return "OTRO_" + reason;
        }
    }

    /** Solo la sección del hilo {@code "main"} de una traza ANR; "" si no viene. */
    static String extractMainThreadSection(String traceText) {
        if (traceText == null || traceText.isEmpty()) return "";
        String[] lines = traceText.split("\\r?\\n", -1);
        int start = -1;
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].trim().startsWith("\"main\"")) {
                start = i;
                break;
            }
        }
        if (start < 0) return "";
        StringBuilder section = new StringBuilder(lines[start]);
        for (int i = start + 1; i < lines.length; i++) {
            String trimmed = lines[i].trim();
            if (trimmed.startsWith("\"") || trimmed.isEmpty()) break;
            section.append('\n').append(lines[i]);
        }
        return section.toString();
    }

    /** Lee la traza acotada, se queda con {@code main}, sana y corta a 8 KB. */
    static String readMainSection(InputStream input, int maxRawBytes) throws IOException {
        if (input == null) return "";
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int remaining = Math.max(0, maxRawBytes);
        while (remaining > 0) {
            int read = input.read(chunk, 0, Math.min(chunk.length, remaining));
            if (read < 0) break;
            buffer.write(chunk, 0, read);
            remaining -= read;
        }
        String trace = new String(buffer.toByteArray(), StandardCharsets.UTF_8);
        return limitBytes(sanitize(extractMainThreadSection(trace)), MAX_ANR_TRACE_BYTES);
    }

    /** Corta cada línea a lo más {@code maxLineBytes} bytes; los marcos cortos quedan intactos. */
    private static String capLongLines(String text, int maxLineBytes) {
        if (text == null || text.isEmpty()) return "";
        StringBuilder out = new StringBuilder(text.length());
        String[] lines = text.split("\\r?\\n", -1);
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) out.append('\n');
            out.append(limitBytes(lines[i], maxLineBytes));
        }
        return out.toString();
    }

    private static String oneLine(String value) {
        if (value == null) return "";
        return value.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim();
    }
}
