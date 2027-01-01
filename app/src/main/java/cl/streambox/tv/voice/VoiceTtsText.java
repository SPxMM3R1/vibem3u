package cl.streambox.tv.voice;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Trocea el texto que se envía al respaldo de voz en línea. Es lógica pura (sin Android) para
 * poder probarla en la JVM. Cada trozo queda por debajo del límite de caracteres de Google
 * Translate TTS y, cuando es posible, corta por palabras para no partir la locución.
 */
public final class VoiceTtsText {
    private VoiceTtsText() {
    }

    public static List<String> split(String text, int maxChars) {
        if (text == null || maxChars < 1) return Collections.emptyList();
        String clean = text.trim().replaceAll("\\s+", " ");
        if (clean.isEmpty()) return Collections.emptyList();
        List<String> chunks = new ArrayList<>();
        if (clean.length() <= maxChars) {
            chunks.add(clean);
            return chunks;
        }
        StringBuilder current = new StringBuilder();
        int cursor = 0;
        while (cursor < clean.length()) {
            int space = clean.indexOf(' ', cursor);
            int end = space < 0 ? clean.length() : space;
            String word = clean.substring(cursor, end);
            cursor = end + 1;
            // Una palabra más larga que el límite se parte en trozos duros para no superarlo.
            while (word.length() > maxChars) {
                if (current.length() > 0) {
                    chunks.add(current.toString());
                    current.setLength(0);
                }
                int cut = maxChars;
                if (cut > 1 && Character.isHighSurrogate(word.charAt(cut - 1))) cut--;
                chunks.add(word.substring(0, cut));
                word = word.substring(cut);
            }
            if (word.isEmpty()) continue;
            if (current.length() == 0) {
                current.append(word);
            } else if (current.length() + 1 + word.length() <= maxChars) {
                current.append(' ').append(word);
            } else {
                chunks.add(current.toString());
                current.setLength(0);
                current.append(word);
            }
        }
        if (current.length() > 0) chunks.add(current.toString());
        return chunks;
    }
}
