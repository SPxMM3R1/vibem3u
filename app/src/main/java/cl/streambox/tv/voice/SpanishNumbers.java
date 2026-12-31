package cl.streambox.tv.voice;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Números hablados en español, de 0 a 999, y secuencias de dígitos.
 *
 * <p>Acepta texto normalizado o crudo (usa {@link VoiceText#normalize(String)}):
 * <ul>
 *   <li>Palabras: «cero», «uno»/«un», «quince», «veintidós», «treinta y cinco»,
 *       «cien», «ciento cuatro», «doscientos treinta y cinco», «novecientos noventa y nueve».</li>
 *   <li>Dígitos: «104», «1 0 4», «uno cero cuatro», «cero cero cinco» → 104, 104, 104, 5.
 *       Una secuencia de palabras de un dígito se lee como dígitos, no como suma: «uno dos»
 *       es 12 y «cero cuatro» es 4.</li>
 *   <li>Tolerancias de ASR: «veintidos» sin tilde, «veinte y dos», «treinta cinco» (sin «y»),
 *       «cien cuatro», «ciento y cuatro», «diez y seis», «dos cientos», «veinti dos»,
 *       «dieci seis».</li>
 * </ul>
 *
 * <p>Devuelve {@code -1} si el texto no es un número completo válido en 0–999: «mil», «1000»,
 * «-3», «canal 5», «veinte treinta», «ciento ciento», texto vacío o {@code null}. No interpreta
 * decimales ni negativos. No es un extractor: para «canal 104» el llamador debe pasar solo
 * «104» (o quitar el prefijo antes).
 */
public final class SpanishNumbers {
    private static final Map<String, Integer> DIGIT_WORDS = new HashMap<>();
    private static final Map<String, Integer> UNITS = new HashMap<>();
    private static final Map<String, Integer> TENS = new HashMap<>();
    private static final Map<String, Integer> BELOW_THIRTY = new HashMap<>();
    private static final Map<String, Integer> HUNDREDS = new HashMap<>();
    private static final Map<String, String> SPLIT_HUNDREDS = new HashMap<>();

    static {
        String[] units = {"cero", "uno", "dos", "tres", "cuatro", "cinco", "seis", "siete",
                "ocho", "nueve"};
        for (int i = 0; i < units.length; i++) {
            DIGIT_WORDS.put(units[i], i);
            if (i > 0) UNITS.put(units[i], i);
        }
        UNITS.put("un", 1);
        DIGIT_WORDS.put("un", 1);

        BELOW_THIRTY.putAll(DIGIT_WORDS);
        String[][] teensAndTwenties = {
                {"diez", "10"}, {"once", "11"}, {"doce", "12"}, {"trece", "13"},
                {"catorce", "14"}, {"quince", "15"}, {"dieciseis", "16"},
                {"diecisiete", "17"}, {"dieciocho", "18"}, {"diecinueve", "19"},
                {"veintiuno", "21"}, {"veintiun", "21"}, {"veintidos", "22"},
                {"veintitres", "23"}, {"veinticuatro", "24"}, {"veinticinco", "25"},
                {"veintiseis", "26"}, {"veintisiete", "27"}, {"veintiocho", "28"},
                {"veintinueve", "29"}
        };
        for (String[] pair : teensAndTwenties) {
            BELOW_THIRTY.put(pair[0], Integer.parseInt(pair[1]));
        }

        TENS.put("veinte", 20);
        TENS.put("treinta", 30);
        TENS.put("cuarenta", 40);
        TENS.put("cincuenta", 50);
        TENS.put("sesenta", 60);
        TENS.put("setenta", 70);
        TENS.put("ochenta", 80);
        TENS.put("noventa", 90);

        HUNDREDS.put("cien", 100);
        HUNDREDS.put("ciento", 100);
        HUNDREDS.put("doscientos", 200);
        HUNDREDS.put("trescientos", 300);
        HUNDREDS.put("cuatrocientos", 400);
        HUNDREDS.put("quinientos", 500);
        HUNDREDS.put("seiscientos", 600);
        HUNDREDS.put("setecientos", 700);
        HUNDREDS.put("ochocientos", 800);
        HUNDREDS.put("novecientos", 900);

        SPLIT_HUNDREDS.put("dos", "doscientos");
        SPLIT_HUNDREDS.put("tres", "trescientos");
        SPLIT_HUNDREDS.put("cuatro", "cuatrocientos");
        SPLIT_HUNDREDS.put("cinco", "quinientos");
        SPLIT_HUNDREDS.put("seis", "seiscientos");
        SPLIT_HUNDREDS.put("sete", "setecientos");
        SPLIT_HUNDREDS.put("ocho", "ochocientos");
        SPLIT_HUNDREDS.put("nueve", "novecientos");
        SPLIT_HUNDREDS.put("un", "ciento");
        SPLIT_HUNDREDS.put("uno", "ciento");
    }

    private SpanishNumbers() {
    }

    /**
     * Convierte el texto completo a un entero entre 0 y 999, o devuelve {@code -1}.
     * No ignora palabras sobrantes: «canal 5» o «104 hd» son inválidos (use
     * {@link VoiceText#stripQualitySuffix(String)} antes si corresponde).
     */
    public static int parse(String text) {
        if (text != null) {
            String trimmed = text.trim();
            // El signo menos no forma parte de la normalización: «-3» no es un número válido.
            if (trimmed.startsWith("-") || trimmed.startsWith("\u2212")) return -1;
        }
        String normalized = VoiceText.normalize(text);
        if (normalized.isEmpty()) return -1;
        String[] raw = normalized.split(" ");
        if (allDigitLike(raw)) return parseDigitLike(raw);
        return parseWords(mergeSpokenSplits(raw));
    }

    /** {@code true} si {@link #parse(String)} devuelve un número en 0–999. */
    public static boolean isNumber(String text) {
        return parse(text) >= 0;
    }

    private static boolean allDigitLike(String[] tokens) {
        for (String token : tokens) {
            if (DIGIT_WORDS.containsKey(token)) continue;
            if (!isDigits(token)) return false;
        }
        return tokens.length > 0;
    }

    private static int parseDigitLike(String[] tokens) {
        StringBuilder digits = new StringBuilder();
        for (String token : tokens) {
            Integer digit = DIGIT_WORDS.get(token);
            if (digit != null) {
                digits.append(digit);
            } else {
                digits.append(token);
            }
        }
        if (digits.length() == 0 || digits.length() > 4) return -1;
        try {
            int value = Integer.parseInt(digits.toString());
            return value <= 999 ? value : -1;
        } catch (NumberFormatException error) {
            return -1;
        }
    }

    /** Une separaciones raras del ASR: «dos cientos» → «doscientos», «veinti dos» → «veintidos». */
    private static List<String> mergeSpokenSplits(String[] raw) {
        List<String> result = new ArrayList<>(raw.length);
        int index = 0;
        while (index < raw.length) {
            if (index + 1 < raw.length) {
                String merged = mergePair(raw[index], raw[index + 1]);
                if (merged != null) {
                    result.add(merged);
                    index += 2;
                    continue;
                }
            }
            result.add(raw[index]);
            index++;
        }
        return result;
    }

    private static String mergePair(String first, String second) {
        if ("cientos".equals(second)) {
            String merged = SPLIT_HUNDREDS.get(first);
            if (merged != null) return merged;
        }
        if ("veinti".equals(first) && (UNITS.containsKey(second) || "un".equals(second))) {
            return "veinti" + second;
        }
        if ("dieci".equals(first)) {
            if ("seis".equals(second)) return "dieciseis";
            if ("siete".equals(second)) return "diecisiete";
            if ("ocho".equals(second)) return "dieciocho";
            if ("nueve".equals(second)) return "diecinueve";
        }
        return null;
    }

    private static int parseWords(List<String> tokens) {
        if (tokens.isEmpty()) return -1;
        int total = 0;
        int index = 0;
        Integer hundred = HUNDREDS.get(tokens.get(0));
        if (hundred != null) {
            total = hundred;
            index = 1;
            // «ciento y cuatro» (tolerancia); «ciento y» colgado es inválido.
            if (index < tokens.size() && "y".equals(tokens.get(index))) {
                index++;
                if (index >= tokens.size()) return -1;
            }
        }
        if (index < tokens.size()) {
            int[] consumed = new int[1];
            int remainder = parseBelowHundred(tokens, index, consumed);
            if (remainder < 0) return -1;
            total += remainder;
            index += consumed[0];
        }
        if (index != tokens.size()) return -1;
        return total >= 0 && total <= 999 ? total : -1;
    }

    /**
     * Interpreta 0–99 desde {@code start} y exige consumir todo el resto. Los cientos ya se
     * sumaron aparte.
     */
    private static int parseBelowHundred(List<String> tokens, int start, int[] consumed) {
        int size = tokens.size();
        String first = tokens.get(start);

        // «diez y seis» → 16 (tolerancia de ASR).
        if ("diez".equals(first) && start + 2 < size && "y".equals(tokens.get(start + 1))) {
            Integer unit = UNITS.get(tokens.get(start + 2));
            if (unit == null) return -1;
            if (start + 3 != size) return -1;
            consumed[0] = 3;
            return 10 + unit;
        }

        Integer tens = TENS.get(first);
        if (tens != null) {
            int index = start + 1;
            int value = tens;
            boolean hasY = false;
            if (index < size && "y".equals(tokens.get(index))) {
                hasY = true;
                index++;
                if (index >= size) return -1;
            }
            if (index < size) {
                Integer unit = UNITS.get(tokens.get(index));
                if (unit == null) return -1;
                value += unit;
                index++;
            } else if (hasY) {
                return -1;
            }
            if (index != size) return -1;
            consumed[0] = index - start;
            return value;
        }

        Integer direct = BELOW_THIRTY.get(first);
        if (direct != null) {
            if (start + 1 != size) return -1;
            consumed[0] = 1;
            return direct;
        }
        return -1;
    }

    private static boolean isDigits(String token) {
        if (token.isEmpty()) return false;
        for (int i = 0; i < token.length(); i++) {
            char value = token.charAt(i);
            if (value < '0' || value > '9') return false;
        }
        return true;
    }
}
