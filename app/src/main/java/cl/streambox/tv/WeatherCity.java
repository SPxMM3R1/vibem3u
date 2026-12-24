package cl.streambox.tv;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import okhttp3.OkHttpClient;

/**
 * Ciudad del clima de la Guía: automática (según la conexión) o una escrita en Opciones ›
 * Interfaz y buscada en Open-Meteo, sin clave. Solo se envía el nombre escrito.
 */
final class WeatherCity {
    /** Datos del clima, aparte de los ajustes: la ubicación detectada y cuándo se leyó. */
    static final String WEATHER_PREFS = "guide_weather";
    static final String KEY_PLACE = "place";
    static final String KEY_PLACE_AT = "place_at";
    private static final String KEY_CITY = "guide_weather_city";
    static final int MAX_RESULTS = 4;
    /** Ciudades fijas para elegir en Opciones › Interfaz (Chile, Open-Meteo). */
    static final List<WeatherCity> PRESETS = Collections.unmodifiableList(Arrays.asList(
            new WeatherCity(new GuideWeather.Place("La Ligua", -32.45242, -71.23106),
                    "Región de Valparaíso, Chile"),
            new WeatherCity(new GuideWeather.Place("San Antonio", -33.59473, -71.60746),
                    "Región de Valparaíso, Chile"),
            new WeatherCity(new GuideWeather.Place("Coyhaique", -45.57524, -72.06619),
                    "Región de Aysén, Chile"),
            new WeatherCity(new GuideWeather.Place("Santiago", -33.45694, -70.64827),
                    "Región Metropolitana, Chile"),
            new WeatherCity(new GuideWeather.Place("Viña del Mar", -33.02457, -71.55183),
                    "Región de Valparaíso, Chile")));

    final GuideWeather.Place place;
    /** «Araucanía, Chile»: distingue ciudades del mismo nombre. */
    final String region;

    private WeatherCity(GuideWeather.Place place, String region) {
        this.place = place;
        this.region = region;
    }

    /** Mismo nombre y coordenadas a menos de 0,05: una fija guardada a mano también marca. */
    boolean samePlace(WeatherCity other) {
        return other != null
                && Objects.equals(place.city, other.place.city)
                && Math.abs(place.latitude - other.place.latitude) < 0.05
                && Math.abs(place.longitude - other.place.longitude) < 0.05;
    }

    static String searchUrl(String name) {
        try {
            return "https://geocoding-api.open-meteo.com/v1/search?count=100&language=es&format=json&name="
                    + URLEncoder.encode(name, "UTF-8");
        } catch (UnsupportedEncodingException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /** Consulta de los servicios del clima; llamar fuera del hilo principal. */
    static String fetch(String url) throws IOException {
        OkHttpClient client = SharedHttpClient.get().newBuilder()
                .callTimeout(15_000L, java.util.concurrent.TimeUnit.MILLISECONDS)
                .build();
        okhttp3.Request request = new okhttp3.Request.Builder()
                .url(url)
                .header("User-Agent", AppUserAgent.VALUE)
                .header("Accept", "application/json")
                .build();
        try (okhttp3.Response response = client.newCall(request).execute()) {
            if (!response.isSuccessful()) throw new IOException("HTTP " + response.code());
            // Acotado; la búsqueda puede traer cientos de códigos postales por ciudad.
            return response.peekBody(512L * 1024L).string();
        }
    }

    /** Hasta {@link #MAX_RESULTS} ciudades, primero las del país {@code countryCode}. */
    static List<WeatherCity> parseResults(String json, String countryCode) throws JSONException {
        List<WeatherCity> local = new ArrayList<>();
        List<WeatherCity> others = new ArrayList<>();
        // Sin coincidencias, la respuesta no trae «results».
        JSONArray results = new JSONObject(json).optJSONArray("results");
        for (int index = 0; results != null && index < results.length(); index++) {
            JSONObject item = results.getJSONObject(index);
            String admin = item.optString("admin1");
            String country = item.optString("country");
            WeatherCity city = new WeatherCity(new GuideWeather.Place(item.getString("name"),
                    item.getDouble("latitude"), item.getDouble("longitude")),
                    admin.isEmpty() || country.isEmpty() ? admin + country : admin + ", " + country);
            boolean sameCountry = !countryCode.isEmpty()
                    && countryCode.equalsIgnoreCase(item.optString("country_code"));
            (sameCountry ? local : others).add(city);
        }
        local.addAll(others);
        return local.size() > MAX_RESULTS ? new ArrayList<>(local.subList(0, MAX_RESULTS)) : local;
    }

    String toJson() throws JSONException {
        return new JSONObject().put("city", place.city).put("region", region)
                .put("latitude", place.latitude).put("longitude", place.longitude).toString();
    }

    /** null si está vacía (automática) o no se entiende. */
    static WeatherCity fromJson(String json) {
        if (json == null || json.isEmpty()) return null;
        try {
            JSONObject root = new JSONObject(json);
            return new WeatherCity(new GuideWeather.Place(root.getString("city"),
                    root.getDouble("latitude"), root.getDouble("longitude")), root.optString("region"));
        } catch (JSONException invalid) {
            return null;
        }
    }

    /** Lo guardado, tal cual; vacío si es automática. */
    static String saved(Context context) {
        return context.getSharedPreferences(SettingsActivity.PREFS, Context.MODE_PRIVATE)
                .getString(KEY_CITY, "");
    }

    static void save(Context context, String json) {
        context.getSharedPreferences(SettingsActivity.PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY_CITY, json).apply();
    }

    /** Última ciudad detectada por la conexión; vacío si todavía no se consulta. */
    static String detectedCity(Context context) {
        return detected(context).optString("city").trim();
    }

    /**
     * País de la conexión; si no se sabe, el de la zona horaria de la tele, y recién después el del
     * idioma (una tele en Chile puede estar en inglés).
     */
    static String countryCode(Context context) {
        String code = detected(context).optString("country_code");
        if (!code.isEmpty()) return code;
        try {
            String region = android.icu.util.TimeZone.getRegion(
                    java.util.TimeZone.getDefault().getID());
            // «001» es una zona sin país, como UTC.
            if (region.length() == 2) return region;
        } catch (IllegalArgumentException unknownZone) {
            // Queda el idioma.
        }
        return Locale.getDefault().getCountry();
    }

    private static JSONObject detected(Context context) {
        SharedPreferences saved = context.getSharedPreferences(WEATHER_PREFS, Context.MODE_PRIVATE);
        try {
            return new JSONObject(saved.getString(KEY_PLACE, "{}"));
        } catch (JSONException invalid) {
            return new JSONObject();
        }
    }
}
