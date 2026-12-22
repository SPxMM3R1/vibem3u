package cl.streambox.tv;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Locale;

/**
 * Clima de la Guía: ciudad según la conexión (ipwho.is) y pronóstico de Open-Meteo, los dos sin
 * clave. A Open-Meteo solo van las coordenadas; las de la conexión, con un decimal (unos 10 km).
 *
 * <p>Clase pura, sin Android, para probarla en JVM ({@code GuideWeatherTest}).
 */
final class GuideWeather {
    static final String PLACE_URL = "https://ipwho.is/?fields=success,city,country_code,latitude,longitude";
    private static final String FORECAST_URL = "https://api.open-meteo.com/v1/forecast"
            + "?latitude=%.2f&longitude=%.2f&current=temperature_2m,weather_code,is_day"
            + "&daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=1";

    /** La ubicación se revisa una vez al día y el clima cada media hora. */
    static final long PLACE_TTL_MS = 24L * 60L * 60L * 1000L;
    static final long FORECAST_TTL_MS = 30L * 60L * 1000L;
    /** Pausa después de un fallo. */
    static final long RETRY_MS = 5L * 60L * 1000L;
    /** Sin poder actualizar, el último clima deja de mostrarse a las dos horas. */
    static final long STALE_MS = 2L * 60L * 60L * 1000L;

    enum Sky { CLEAR, PARTLY, CLOUDY, FOG, DRIZZLE, RAIN, SNOW, STORM }

    static final class Place {
        final String city;
        final double latitude;
        final double longitude;

        Place(String city, double latitude, double longitude) {
            this.city = city;
            this.latitude = latitude;
            this.longitude = longitude;
        }
    }

    final String city;
    final int temperature;
    final int max;
    final int min;
    final Sky sky;
    final boolean day;
    final long fetchedAtMillis;

    private GuideWeather(String city, int temperature, int max, int min, Sky sky, boolean day,
                         long fetchedAtMillis) {
        this.city = city;
        this.temperature = temperature;
        this.max = max;
        this.min = min;
        this.sky = sky;
        this.day = day;
        this.fetchedAtMillis = fetchedAtMillis;
    }

    static Place parsePlace(String json) throws JSONException {
        JSONObject root = new JSONObject(json);
        if (!root.optBoolean("success", false)) throw new JSONException("Ubicación no disponible.");
        String city = root.getString("city").trim();
        double latitude = root.getDouble("latitude");
        double longitude = root.getDouble("longitude");
        if (city.isEmpty() || Math.abs(latitude) > 90d || Math.abs(longitude) > 180d) {
            throw new JSONException("Ubicación incompleta.");
        }
        return new Place(city, Math.round(latitude * 10d) / 10d, Math.round(longitude * 10d) / 10d);
    }

    static String forecastUrl(Place place) {
        return String.format(Locale.ROOT, FORECAST_URL, place.latitude, place.longitude);
    }

    static GuideWeather parseForecast(String json, String city, long nowMillis) throws JSONException {
        JSONObject root = new JSONObject(json);
        JSONObject current = root.getJSONObject("current");
        JSONObject daily = root.getJSONObject("daily");
        JSONArray max = daily.getJSONArray("temperature_2m_max");
        JSONArray min = daily.getJSONArray("temperature_2m_min");
        return new GuideWeather(city,
                (int) Math.round(current.getDouble("temperature_2m")),
                (int) Math.round(max.getDouble(0)),
                (int) Math.round(min.getDouble(0)),
                sky(current.getInt("weather_code")),
                current.optInt("is_day", 1) != 0,
                nowMillis);
    }

    boolean needsRefresh(long nowMillis) {
        return age(nowMillis) >= FORECAST_TTL_MS;
    }

    boolean showable(long nowMillis) {
        return age(nowMillis) < STALE_MS;
    }

    /** Un reloj corregido hacia atrás cuenta como dato vencido. */
    private long age(long nowMillis) {
        return nowMillis < fetchedAtMillis ? Long.MAX_VALUE : nowMillis - fetchedAtMillis;
    }

    /** Códigos WMO que usa Open-Meteo, agrupados en los ocho íconos de la Guía. */
    static Sky sky(int code) {
        if (code <= 1) return Sky.CLEAR;
        if (code == 2) return Sky.PARTLY;
        if (code == 3) return Sky.CLOUDY;
        if (code == 45 || code == 48) return Sky.FOG;
        if (code >= 51 && code <= 57) return Sky.DRIZZLE;
        if ((code >= 61 && code <= 67) || (code >= 80 && code <= 82)) return Sky.RAIN;
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return Sky.SNOW;
        if (code >= 95) return Sky.STORM;
        return Sky.CLOUDY;
    }

    int label() {
        switch (sky) {
            case CLEAR: return R.string.weather_clear;
            case PARTLY: return R.string.weather_partly;
            case FOG: return R.string.weather_fog;
            case DRIZZLE: return R.string.weather_drizzle;
            case RAIN: return R.string.weather_rain;
            case SNOW: return R.string.weather_snow;
            case STORM: return R.string.weather_storm;
            default: return R.string.weather_cloudy;
        }
    }
}
