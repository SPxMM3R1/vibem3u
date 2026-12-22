package cl.streambox.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.json.JSONException;
import org.junit.Test;

public final class GuideWeatherTest {
    private static final long NOW = 1_800_000_000_000L;
    private static final String FORECAST = "{\"latitude\":-33.5,\"longitude\":-70.625,"
            + "\"timezone\":\"America/Santiago\",\"current\":{\"time\":\"2026-12-22T12:15\","
            + "\"interval\":900,\"temperature_2m\":26.6,\"weather_code\":2,\"is_day\":1},"
            + "\"daily\":{\"time\":[\"2026-12-22\"],\"temperature_2m_max\":[30.7],"
            + "\"temperature_2m_min\":[-0.4]}}";

    @Test
    public void readsThePlaceAndAsksTheForecastWithRoundedCoordinates() throws Exception {
        GuideWeather.Place place = GuideWeather.parsePlace(
                "{\"success\":true,\"city\":\"Santiago\",\"latitude\":-33.4489,\"longitude\":-70.6693}");

        assertEquals("Santiago", place.city);
        assertTrue(GuideWeather.forecastUrl(place).contains("latitude=-33.4&longitude=-70.7&"));
    }

    @Test
    public void rejectsFailedOrIncompletePlaces() {
        assertThrows(JSONException.class,
                () -> GuideWeather.parsePlace("{\"success\":false,\"message\":\"limit\"}"));
        assertThrows(JSONException.class, () -> GuideWeather.parsePlace(
                "{\"success\":true,\"city\":\"\",\"latitude\":1,\"longitude\":1}"));
        assertThrows(JSONException.class, () -> GuideWeather.parsePlace("<html>"));
    }

    @Test
    public void readsTheForecastRounded() throws Exception {
        GuideWeather weather = GuideWeather.parseForecast(FORECAST, "Santiago", NOW);

        assertEquals(27, weather.temperature);
        assertEquals(31, weather.max);
        assertEquals(0, weather.min);
        assertEquals(GuideWeather.Sky.PARTLY, weather.sky);
        assertTrue(weather.day);
    }

    @Test
    public void refreshesEveryHalfHourAndHidesOldData() throws Exception {
        GuideWeather weather = GuideWeather.parseForecast(FORECAST, "Santiago", NOW);

        assertFalse(weather.needsRefresh(NOW + GuideWeather.FORECAST_TTL_MS - 1L));
        assertTrue(weather.needsRefresh(NOW + GuideWeather.FORECAST_TTL_MS));
        assertTrue(weather.showable(NOW + GuideWeather.STALE_MS - 1L));
        assertFalse(weather.showable(NOW + GuideWeather.STALE_MS));
        assertFalse(weather.showable(NOW - 1L));
    }

    @Test
    public void groupsWmoCodes() {
        assertEquals(GuideWeather.Sky.CLEAR, GuideWeather.sky(1));
        assertEquals(GuideWeather.Sky.FOG, GuideWeather.sky(48));
        assertEquals(GuideWeather.Sky.DRIZZLE, GuideWeather.sky(55));
        assertEquals(GuideWeather.Sky.RAIN, GuideWeather.sky(81));
        assertEquals(GuideWeather.Sky.SNOW, GuideWeather.sky(86));
        assertEquals(GuideWeather.Sky.STORM, GuideWeather.sky(95));
        assertEquals(GuideWeather.Sky.CLOUDY, GuideWeather.sky(3));
    }
}
