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
        assertTrue(GuideWeather.forecastUrl(place).contains("latitude=-33.40&longitude=-70.70&"));
    }

    @Test
    public void searchedCitiesPutTheOwnCountryFirstAndSurviveSaving() throws Exception {
        String json = "{\"results\":["
                + "{\"name\":\"Los Ángeles\",\"latitude\":34.05,\"longitude\":-118.24,"
                + "\"country_code\":\"US\",\"admin1\":\"California\",\"country\":\"Estados Unidos\"},"
                + "{\"name\":\"Los Ángeles\",\"latitude\":-37.47,\"longitude\":-72.35,"
                + "\"country_code\":\"CL\",\"admin1\":\"Biobío\",\"country\":\"Chile\"}]}";
        java.util.List<WeatherCity> cities = WeatherCity.parseResults(json, "CL");
        assertEquals(2, cities.size());
        assertEquals("Biobío, Chile", cities.get(0).region);
        WeatherCity saved = WeatherCity.fromJson(cities.get(0).toJson());
        assertEquals("Los Ángeles", saved.place.city);
        assertEquals("Biobío, Chile", saved.region);
        assertTrue(GuideWeather.forecastUrl(saved.place).contains("latitude=-37.47&longitude=-72.35&"));
    }

    @Test
    public void aSearchWithoutMatchesIsEmptyAndNothingSavedIsAutomatic() throws Exception {
        assertTrue(WeatherCity.parseResults("{\"generationtime_ms\":0.5}", "CL").isEmpty());
        assertEquals(null, WeatherCity.fromJson(""));
        assertTrue(WeatherCity.searchUrl("Viña del Mar").endsWith("name=Vi%C3%B1a+del+Mar"));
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
    public void presetsAreTheFiveChileanCitiesInOrderAndSurviveSaving() throws Exception {
        String[] names = {"La Ligua", "San Antonio", "Coyhaique", "Santiago", "Viña del Mar"};

        assertEquals(names.length, WeatherCity.PRESETS.size());
        assertThrows(UnsupportedOperationException.class,
                () -> WeatherCity.PRESETS.add(WeatherCity.PRESETS.get(0)));
        for (int index = 0; index < names.length; index++) {
            WeatherCity preset = WeatherCity.PRESETS.get(index);
            assertEquals(names[index], preset.place.city);
            assertTrue(names[index] + " latitude in Chile",
                    preset.place.latitude >= -56 && preset.place.latitude <= -17);
            assertTrue(names[index] + " longitude in Chile",
                    preset.place.longitude >= -76 && preset.place.longitude <= -66);
            WeatherCity saved = WeatherCity.fromJson(preset.toJson());
            assertEquals(preset.place.city, saved.place.city);
            assertEquals(preset.region, saved.region);
            assertEquals(preset.place.latitude, saved.place.latitude, 0.00001);
            assertEquals(preset.place.longitude, saved.place.longitude, 0.00001);
        }
    }

    @Test
    public void samePlaceMatchesTheSavedPresetButNotAnotherPlaceWithTheSameName() throws Exception {
        WeatherCity sanAntonio = WeatherCity.PRESETS.get(1);
        WeatherCity saved = WeatherCity.fromJson(sanAntonio.toJson());

        assertTrue(sanAntonio.samePlace(saved));
        WeatherCity handWritten = WeatherCity.fromJson(
                "{\"city\":\"La Ligua\",\"region\":\"Valparaíso, Chile\","
                        + "\"latitude\":-32.45,\"longitude\":-71.23}");
        assertTrue(WeatherCity.PRESETS.get(0).samePlace(handWritten));
        WeatherCity texas = WeatherCity.fromJson(
                "{\"city\":\"San Antonio\",\"region\":\"Texas, Estados Unidos\","
                        + "\"latitude\":29.42,\"longitude\":-98.49}");
        assertFalse(sanAntonio.samePlace(texas));
        assertFalse(sanAntonio.samePlace(null));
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
