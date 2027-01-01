package cl.streambox.tv.voice;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class VoiceCommandParserTest {
    // --- Zapeo por nombre y categoría -----------------------------------------------------

    @Test
    public void zapsChannelsByName() {
        assertZap("pon TVN", "tvn", -1, null);
        assertZap("Ponme ESPN 2", "espn 2", -1, null);
        assertZap("pon el canal ESPN 2", "espn 2", -1, null);
        assertZap("canal ESPN", "espn", -1, null);
        assertZap("sintoniza NatGeo", "natgeo", -1, null);
        assertZap("ver ESPN", "espn", -1, null);
        assertZap("pon TVN HD", "tvn hd", -1, null);
    }

    @Test
    public void zapsChannelsByCategory() {
        assertZap("pon música", "musica", -1, "musica");
        assertZap("pon el canal de música", "musica", -1, "musica");
        assertZap("pon el canal de la música", "musica", -1, "musica");
        assertZap("pon el canal de deportes", "deportes", -1, "deportes");
        assertZap("pon cine", "cine", -1, "peliculas");
        assertZap("pon el canal de noticias internacionales",
                "noticias internacionales", -1, "noticias internacionales");
        assertZap("pon noticias", "noticias", -1, "noticias");
        assertZap("pon noticias nacionales", "noticias nacionales", -1,
                "noticias nacionales");
        assertZap("canal de música", "musica", -1, "musica");
        assertZap("pon canales de música", "musica", -1, "musica");
    }

    @Test
    public void zapsChannelsByNumberInWordsOrDigits() {
        assertZap("canal ciento cuatro", "canal 104", 104, null);
        assertZap("canal 104", "canal 104", 104, null);
        assertZap("canal uno cero cuatro", "canal 104", 104, null);
        assertZap("canal 104 HD", "canal 104", 104, null);
        assertZap("sintoniza el canal 104 hd", "canal 104", 104, null);
        assertZap("pon el canal 5", "canal 5", 5, null);
        assertZap("cambia al canal 5", "canal 5", 5, null);
        assertZap("pon el 5", "5", 5, null);
        assertZap("ponme el 104", "104", 104, null);
        assertZap("sintoniza 104", "104", 104, null);
        assertZap("ponme el trece", "13", 13, null);
        assertZap("pon el canal trece", "canal 13", 13, null);
        assertZap("Pon Canal 13", "canal 13", 13, null);
        assertZap("canal 13", "canal 13", 13, null);
        assertZap("el canal 5", "canal 5", 5, null);
    }

    @Test
    public void toleratesAsrWrappersAndFillers() {
        assertZap("poneme ESPN 2", "espn 2", -1, null);
        assertZap("me pones ESPN 2", "espn 2", -1, null);
        assertZap("oye, por favor, ponme ESPN 2", "espn 2", -1, null);
        assertZap("puedes poner TVN", "tvn", -1, null);
        assertZap("a ver TVN", "tvn", -1, null);
        assertZap("a ver, pon TVN", "tvn", -1, null);
        assertZap("quiero ESPN", "espn", -1, null);
        assertZap("quiero ver ESPN", "espn", -1, null);
        assertZap("me gustaría ver HBO", "hbo", -1, null);
        assertZap("necesito que pongas ESPN", "espn", -1, null);
        assertZap("quiero que veas ESPN", "espn", -1, null);
    }

    @Test
    public void doesNotZapOnDoubtfulOrIncompletePhrases() {
        assertUnknown("pon");
        assertUnknown("pon el");
        assertUnknown("canal");
        assertUnknown("canal de");
        assertUnknown("abre TVN");
        assertUnknown("hola");
        assertUnknown("gracias");
        assertUnknown("no pongas TVN");
        assertUnknown("no quiero ver tvn");
        assertUnknown("¿qué canal es ESPN?");
    }

    // --- Navegación entre canales ---------------------------------------------------------

    @Test
    public void navigatesToNextAndPreviousChannel() {
        assertSimple("canal siguiente", VoiceIntent.Action.CHANNEL_NEXT);
        assertSimple("siguiente canal", VoiceIntent.Action.CHANNEL_NEXT);
        assertSimple("el siguiente canal", VoiceIntent.Action.CHANNEL_NEXT);
        assertSimple("siguiente", VoiceIntent.Action.CHANNEL_NEXT);
        assertSimple("canal siguiente por favor", VoiceIntent.Action.CHANNEL_NEXT);
        assertSimple("pasa al siguiente", VoiceIntent.Action.CHANNEL_NEXT);
        assertSimple("pon el siguiente canal", VoiceIntent.Action.CHANNEL_NEXT);
        assertSimple("pon el canal siguiente", VoiceIntent.Action.CHANNEL_NEXT);
        assertSimple("próximo canal", VoiceIntent.Action.CHANNEL_NEXT);
        assertSimple("sube de canal", VoiceIntent.Action.CHANNEL_NEXT);

        assertSimple("canal anterior", VoiceIntent.Action.CHANNEL_PREVIOUS);
        assertSimple("anterior canal", VoiceIntent.Action.CHANNEL_PREVIOUS);
        assertSimple("anterior", VoiceIntent.Action.CHANNEL_PREVIOUS);
        assertSimple("vuelve al anterior", VoiceIntent.Action.CHANNEL_PREVIOUS);
        assertSimple("pon el canal anterior", VoiceIntent.Action.CHANNEL_PREVIOUS);
        assertSimple("regresa al anterior", VoiceIntent.Action.CHANNEL_PREVIOUS);
        assertSimple("canal previo", VoiceIntent.Action.CHANNEL_PREVIOUS);
        assertSimple("baja de canal", VoiceIntent.Action.CHANNEL_PREVIOUS);
    }

    // --- Volumen --------------------------------------------------------------------------

    @Test
    public void changesAndMutesVolume() {
        assertSimple("sube el volumen", VoiceIntent.Action.VOLUME_UP);
        assertSimple("sube el sonido", VoiceIntent.Action.VOLUME_UP);
        assertSimple("sube el audio", VoiceIntent.Action.VOLUME_UP);
        assertSimple("subele al volumen", VoiceIntent.Action.VOLUME_UP);
        assertSimple("subo el volumen", VoiceIntent.Action.VOLUME_UP);
        assertSimple("más volumen", VoiceIntent.Action.VOLUME_UP);
        assertSimple("volumen más alto", VoiceIntent.Action.VOLUME_UP);
        assertSimple("volumen alto", VoiceIntent.Action.VOLUME_UP);
        assertSimple("volumen al máximo", VoiceIntent.Action.VOLUME_UP);

        assertSimple("baja el volumen", VoiceIntent.Action.VOLUME_DOWN);
        assertSimple("baja el sonido", VoiceIntent.Action.VOLUME_DOWN);
        assertSimple("baja el audio", VoiceIntent.Action.VOLUME_DOWN);
        assertSimple("bajale al volumen", VoiceIntent.Action.VOLUME_DOWN);
        assertSimple("menos volumen", VoiceIntent.Action.VOLUME_DOWN);
        assertSimple("volumen más bajo", VoiceIntent.Action.VOLUME_DOWN);
        assertSimple("volumen bajo", VoiceIntent.Action.VOLUME_DOWN);
        assertSimple("volumen al mínimo", VoiceIntent.Action.VOLUME_DOWN);

        assertSimple("silencia", VoiceIntent.Action.VOLUME_MUTE);
        assertSimple("silencio", VoiceIntent.Action.VOLUME_MUTE);
        assertSimple("mute", VoiceIntent.Action.VOLUME_MUTE);
        assertSimple("silencia el volumen", VoiceIntent.Action.VOLUME_MUTE);
        assertSimple("quita el sonido", VoiceIntent.Action.VOLUME_MUTE);
        assertSimple("apaga el audio", VoiceIntent.Action.VOLUME_MUTE);
        assertSimple("apago el sonido", VoiceIntent.Action.VOLUME_MUTE);
        assertSimple("sin sonido", VoiceIntent.Action.VOLUME_MUTE);
        assertSimple("pon el silencio", VoiceIntent.Action.VOLUME_MUTE);
    }

    @Test
    public void volumeAmbiguitiesAndOppositesAreNotGuessed() {
        assertUnknown("sube y baja el volumen");
        assertUnknown("volumen");
        assertUnknown("pon el volumen");
        assertUnknown("no subas el volumen");
        assertUnknown("quita el silencio");
        assertUnknown("activa el sonido");
    }

    // --- Guía, subtítulos, ajustes, fuentes -----------------------------------------------

    @Test
    public void opensAndClosesTheGuide() {
        assertSimple("abre la guía", VoiceIntent.Action.GUIDE_OPEN);
        assertSimple("pon la guía", VoiceIntent.Action.GUIDE_OPEN);
        assertSimple("muéstrame la guía", VoiceIntent.Action.GUIDE_OPEN);
        assertSimple("guía", VoiceIntent.Action.GUIDE_OPEN);
        assertSimple("la guía", VoiceIntent.Action.GUIDE_OPEN);
        assertSimple("abre la programación", VoiceIntent.Action.GUIDE_OPEN);
        assertSimple("programación", VoiceIntent.Action.GUIDE_OPEN);

        assertSimple("cierra la guía", VoiceIntent.Action.GUIDE_CLOSE);
        assertSimple("cierro la guía", VoiceIntent.Action.GUIDE_CLOSE);
        assertSimple("quita la guía", VoiceIntent.Action.GUIDE_CLOSE);
        assertSimple("oculta la guía", VoiceIntent.Action.GUIDE_CLOSE);
        assertSimple("saca la guía", VoiceIntent.Action.GUIDE_CLOSE);
        assertSimple("cierra la programación", VoiceIntent.Action.GUIDE_CLOSE);
    }

    @Test
    public void turnsSubtitlesOnAndOffOnlyWhenExplicit() {
        assertSimple("activa los subtítulos", VoiceIntent.Action.SUBTITLES_ON);
        assertSimple("pon los subtítulos", VoiceIntent.Action.SUBTITLES_ON);
        assertSimple("subtítulos on", VoiceIntent.Action.SUBTITLES_ON);
        assertSimple("habilita los subtítulos", VoiceIntent.Action.SUBTITLES_ON);
        assertSimple("activa los subtítulos en español", VoiceIntent.Action.SUBTITLES_ON);

        assertSimple("desactiva los subtítulos", VoiceIntent.Action.SUBTITLES_OFF);
        assertSimple("quita los subtítulos", VoiceIntent.Action.SUBTITLES_OFF);
        assertSimple("apaga los subtítulos", VoiceIntent.Action.SUBTITLES_OFF);
        assertSimple("subtítulos off", VoiceIntent.Action.SUBTITLES_OFF);
        assertSimple("sin subtítulos", VoiceIntent.Action.SUBTITLES_OFF);

        assertUnknown("subtítulos");
        assertUnknown("no actives los subtítulos");
        assertSimple("abre las opciones de subtítulos", VoiceIntent.Action.SETTINGS_OPEN);
    }

    @Test
    public void opensSettingsAndSources() {
        assertSimple("abre opciones", VoiceIntent.Action.SETTINGS_OPEN);
        assertSimple("abre ajustes", VoiceIntent.Action.SETTINGS_OPEN);
        assertSimple("abre la configuración", VoiceIntent.Action.SETTINGS_OPEN);
        assertSimple("configuración", VoiceIntent.Action.SETTINGS_OPEN);
        assertSimple("preferencias", VoiceIntent.Action.SETTINGS_OPEN);

        assertSimple("abre las fuentes", VoiceIntent.Action.SOURCES_OPEN);
        assertSimple("abre fuentes y calidades", VoiceIntent.Action.SOURCES_OPEN);
        assertSimple("cambia de fuente", VoiceIntent.Action.SOURCES_OPEN);
        assertSimple("fuentes", VoiceIntent.Action.SOURCES_OPEN);
        assertSimple("abre las calidades", VoiceIntent.Action.SOURCES_OPEN);
        assertSimple("abre las opciones de fuentes", VoiceIntent.Action.SOURCES_OPEN);
    }

    @Test
    public void closingSettingsOrSourcesIsUnknown() {
        assertUnknown("cierra las fuentes");
        assertUnknown("quita las fuentes");
        assertUnknown("cierra opciones");
        assertUnknown("quita los ajustes");
        assertUnknown("abre la puerta");
    }

    // --- Filtros --------------------------------------------------------------------------

    @Test
    public void filtersByCategory() {
        assertFilter("solo canales de música", "musica", "musica");
        assertFilter("solo música", "musica", "musica");
        assertFilter("muéstrame noticias", "noticias", "noticias");
        assertFilter("muéstrame los canales de música", "musica", "musica");
        assertFilter("muéstrame canales de música", "musica", "musica");
        assertFilter("filtra por deportes", "deportes", "deportes");
        assertFilter("filtra los canales de noticias", "noticias", "noticias");
        assertFilter("pon el filtro de música", "musica", "musica");
        assertFilter("aplica el filtro de noticias", "noticias", "noticias");
        assertFilter("canales de música", "musica", "musica");
        assertFilter("canales nacionales", "nacionales", "nacionales");
        assertFilter("canales de noticias internacionales",
                "noticias internacionales", "noticias internacionales");
        assertFilter("muéstrame noticias nacionales",
                "noticias nacionales", "noticias nacionales");
        assertFilter("vamos a ver canales de deportes", "deportes", "deportes");
        assertFilter("ver canales de música", "musica", "musica");
        assertFilter("solo canales de promociones", null, "promociones");
        assertFilter("muéstrame canales de ESPN", null, "espn");
    }

    @Test
    public void returnsToAllChannels() {
        assertSimple("vuelve a todos", VoiceIntent.Action.FILTER_ALL);
        assertSimple("vuelve a todas las categorías", VoiceIntent.Action.FILTER_ALL);
        assertSimple("volver a todos los canales", VoiceIntent.Action.FILTER_ALL);
        assertSimple("regresa a todos", VoiceIntent.Action.FILTER_ALL);
        assertSimple("muéstrame todos", VoiceIntent.Action.FILTER_ALL);
        assertSimple("ver todos", VoiceIntent.Action.FILTER_ALL);
        assertSimple("todos los canales", VoiceIntent.Action.FILTER_ALL);
        assertSimple("quita el filtro", VoiceIntent.Action.FILTER_ALL);
        assertSimple("quitar los filtros", VoiceIntent.Action.FILTER_ALL);
        assertSimple("quita el filtro de música", VoiceIntent.Action.FILTER_ALL);
        assertSimple("sin filtro", VoiceIntent.Action.FILTER_ALL);
        assertSimple("ningún filtro", VoiceIntent.Action.FILTER_ALL);
        assertSimple("pon todos los canales", VoiceIntent.Action.FILTER_ALL);
    }

    @Test
    public void distinguishesFilterFromZap() {
        assertZap("muéstrame ESPN", "espn", -1, null);
        assertZap("muéstrame el canal 5", "canal 5", 5, null);
        assertZap("muéstrame el canal de música", "musica", -1, "musica");
        assertZap("ver ESPN", "espn", -1, null);
        assertZap("ver música", "musica", -1, "musica");
        assertZap("pon canales de música", "musica", -1, "musica");
        assertUnknown("solo canales");
        assertUnknown("abre el filtro de música");
    }

    // --- EPG: solo clasificación ----------------------------------------------------------

    @Test
    public void genreQueryForActionMoviesUsesThreeHourDefaultWindow() {
        VoiceIntent intent = parse("¿qué películas de acción hay?");
        assertEquals(VoiceIntent.Action.EPG_GENRE, intent.action());
        assertEquals("action", intent.genre());
        assertTrue(intent.filmsOnly());
        assertFalse(intent.seriesOnly());
        assertNull(intent.query());
        assertEquals(-1, intent.channelNumber());
        assertFalse(intent.later());
        assertEquals(-1, intent.seconds());
        assertEquals(3, intent.hours());
        assertNull(intent.category());
    }

    @Test
    public void genreQueryWorksWithoutPunctuationAccentsOrUppercase() {
        VoiceIntent expected = parse("¿qué películas de acción hay?");
        assertEquals(expected, parse("que peliculas de accion hay"));
        assertEquals(expected, parse("QUE PELICULAS DE ACCION HAY"));
        assertEquals(expected, parse("hay peliculas de accion"));
        assertEquals(expected, parse("¿hay películas de acción?"));
    }

    @Test
    public void sportsNowOnlyLooksAtCurrentProgrammes() {
        VoiceIntent intent = parse("¿qué deportes hay ahora?");
        assertEquals(VoiceIntent.Action.EPG_GENRE, intent.action());
        assertEquals("sports", intent.genre());
        assertFalse(intent.filmsOnly());
        assertFalse(intent.seriesOnly());
        assertFalse(intent.later());
        assertEquals(-1, intent.seconds());
        assertEquals(0, intent.hours());
    }

    @Test
    public void channelQuestionNowAndLater() {
        VoiceIntent now = parse("¿qué dan ahora en TVN?");
        assertEquals(VoiceIntent.Action.EPG_CHANNEL, now.action());
        assertEquals("tvn", now.query());
        assertEquals(-1, now.channelNumber());
        assertNull(now.genre());
        assertFalse(now.filmsOnly());
        assertFalse(now.later());
        assertEquals(-1, now.seconds());
        assertEquals(0, now.hours());

        VoiceIntent later = parse("¿qué dan después en HBO?");
        assertEquals(VoiceIntent.Action.EPG_CHANNEL, later.action());
        assertEquals("hbo", later.query());
        assertTrue(later.later());
        assertEquals(-1, later.seconds());
        assertEquals(3, later.hours());
    }

    @Test
    public void channelQuestionAlsoWorksWithoutQuestionMarks() {
        assertEquals(parse("¿qué dan ahora en TVN?"), parse("que dan ahora en tvn"));
        assertEquals(parse("¿qué dan después en HBO?"), parse("que dan despues en hbo"));
    }

    @Test
    public void genericNowQuestionWithoutChannelOrGenre() {
        VoiceIntent now = parse("¿qué hay ahora?");
        assertEquals(VoiceIntent.Action.EPG_NOW, now.action());
        assertNull(now.query());
        assertEquals(-1, now.channelNumber());
        assertNull(now.genre());
        assertFalse(now.later());
        assertEquals(-1, now.seconds());
        assertEquals(0, now.hours());

        VoiceIntent broad = parse("¿qué hay?");
        assertEquals(VoiceIntent.Action.EPG_NOW, broad.action());
        assertFalse(broad.later());
        assertEquals(-1, broad.seconds());
        assertEquals(3, broad.hours());
    }

    @Test
    public void movieQuestionWithoutGenreIsMoviesOnly() {
        VoiceIntent intent = parse("¿qué películas hay?");
        assertEquals(VoiceIntent.Action.EPG_GENRE, intent.action());
        assertTrue(intent.filmsOnly());
        assertFalse(intent.seriesOnly());
        assertNull(intent.genre());
        assertNull(intent.query());
        assertFalse(intent.later());
        assertEquals(-1, intent.seconds());
        assertEquals(3, intent.hours());
    }

    @Test
    public void seriesAndGenreCombinations() {
        VoiceIntent series = parse("que series de comedia hay");
        assertEquals(VoiceIntent.Action.EPG_GENRE, series.action());
        assertTrue(series.seriesOnly());
        assertFalse(series.filmsOnly());
        assertEquals("comedy", series.genre());
        assertEquals(3, series.hours());

        VoiceIntent docs = parse("que documentales hay");
        assertEquals(VoiceIntent.Action.EPG_GENRE, docs.action());
        assertEquals("documentary", docs.genre());
        assertFalse(docs.filmsOnly());
        assertFalse(docs.seriesOnly());

        VoiceIntent news = parse("que noticias hay");
        assertEquals(VoiceIntent.Action.EPG_GENRE, news.action());
        assertEquals("news", news.genre());

        VoiceIntent horror = parse("que peliculas de terror hay");
        assertEquals(VoiceIntent.Action.EPG_GENRE, horror.action());
        assertEquals("horror", horror.genre());
        assertTrue(horror.filmsOnly());

        VoiceIntent thriller = parse("que hay de suspenso");
        assertEquals(VoiceIntent.Action.EPG_GENRE, thriller.action());
        assertEquals("thriller", thriller.genre());

        VoiceIntent family = parse("que hay de infantil");
        assertEquals(VoiceIntent.Action.EPG_GENRE, family.action());
        assertEquals("family", family.genre());

        VoiceIntent football = parse("que hay de fútbol");
        assertEquals(VoiceIntent.Action.EPG_GENRE, football.action());
        assertEquals("football", football.genre());

        VoiceIntent actionOnly = parse("que hay de accion");
        assertEquals(VoiceIntent.Action.EPG_GENRE, actionOnly.action());
        assertEquals("action", actionOnly.genre());
        assertFalse(actionOnly.filmsOnly());
        assertFalse(actionOnly.seriesOnly());
        assertEquals(3, actionOnly.hours());
    }

    @Test
    public void epgCanFilterByChannel() {
        VoiceIntent moviesOnHbo = parse("que peliculas de accion hay en hbo");
        assertEquals(VoiceIntent.Action.EPG_GENRE, moviesOnHbo.action());
        assertEquals("action", moviesOnHbo.genre());
        assertTrue(moviesOnHbo.filmsOnly());
        assertEquals("hbo", moviesOnHbo.query());
        assertEquals(-1, moviesOnHbo.channelNumber());
        assertEquals(3, moviesOnHbo.hours());

        VoiceIntent seriesOnHbo = parse("que series de comedia hay en hbo");
        assertEquals(VoiceIntent.Action.EPG_GENRE, seriesOnHbo.action());
        assertTrue(seriesOnHbo.seriesOnly());
        assertEquals("comedy", seriesOnHbo.genre());
        assertEquals("hbo", seriesOnHbo.query());

        VoiceIntent channel = parse("que hay en hbo");
        assertEquals(VoiceIntent.Action.EPG_CHANNEL, channel.action());
        assertEquals("hbo", channel.query());
        assertNull(channel.genre());

        VoiceIntent channelByNumber = parse("que hay en el canal 5");
        assertEquals(VoiceIntent.Action.EPG_CHANNEL, channelByNumber.action());
        assertEquals("canal 5", channelByNumber.query());
        assertEquals(5, channelByNumber.channelNumber());

        VoiceIntent bareNumber = parse("que hay en 13");
        assertEquals(VoiceIntent.Action.EPG_CHANNEL, bareNumber.action());
        assertEquals("13", bareNumber.query());
        assertEquals(13, bareNumber.channelNumber());

        VoiceIntent wordNumber = parse("que hay en el canal trece");
        assertEquals(VoiceIntent.Action.EPG_CHANNEL, wordNumber.action());
        assertEquals("canal 13", wordNumber.query());
        assertEquals(13, wordNumber.channelNumber());

        VoiceIntent namedCanal = parse("que hay en el canal de ESPN");
        assertEquals(VoiceIntent.Action.EPG_CHANNEL, namedCanal.action());
        assertEquals("espn", namedCanal.query());
    }

    @Test
    public void explicitWindowsAndFutureOffsets() {
        VoiceIntent window = parse("que peliculas hay en las proximas 2 horas");
        assertEquals(VoiceIntent.Action.EPG_GENRE, window.action());
        assertTrue(window.filmsOnly());
        assertFalse(window.later());
        assertEquals(-1, window.seconds());
        assertEquals(2, window.hours());

        VoiceIntent genericWindow = parse("que hay en las proximas 3 horas");
        assertEquals(VoiceIntent.Action.EPG_NOW, genericWindow.action());
        assertFalse(genericWindow.later());
        assertEquals(-1, genericWindow.seconds());
        assertEquals(3, genericWindow.hours());

        VoiceIntent offset = parse("que hay en 2 horas");
        assertEquals(VoiceIntent.Action.EPG_NOW, offset.action());
        assertTrue(offset.later());
        assertEquals(7200, offset.seconds());
        assertEquals(3, offset.hours());

        VoiceIntent halfHour = parse("que hay dentro de media hora");
        assertEquals(VoiceIntent.Action.EPG_NOW, halfHour.action());
        assertTrue(halfHour.later());
        assertEquals(1800, halfHour.seconds());
        assertEquals(3, halfHour.hours());

        VoiceIntent later = parse("que hay despues");
        assertEquals(VoiceIntent.Action.EPG_NOW, later.action());
        assertTrue(later.later());
        assertEquals(-1, later.seconds());
        assertEquals(3, later.hours());

        // Abreviaturas que el ASR puede devolver: «2 h», «2 hrs», «30 min».
        VoiceIntent shortHours = parse("que peliculas hay en las proximas 2 h");
        assertEquals(VoiceIntent.Action.EPG_GENRE, shortHours.action());
        assertTrue(shortHours.filmsOnly());
        assertEquals(2, shortHours.hours());
        assertFalse(shortHours.later());

        VoiceIntent shortOffset = parse("que hay en 2 hrs");
        assertEquals(VoiceIntent.Action.EPG_NOW, shortOffset.action());
        assertTrue(shortOffset.later());
        assertEquals(7200, shortOffset.seconds());

        VoiceIntent offsetMinutes = parse("que hay en 30 min");
        assertEquals(VoiceIntent.Action.EPG_NOW, offsetMinutes.action());
        assertTrue(offsetMinutes.later());
        assertEquals(1800, offsetMinutes.seconds());
    }

    @Test
    public void nowOverridesTheDefaultWindow() {
        VoiceIntent moviesNow = parse("que peliculas hay ahora");
        assertEquals(VoiceIntent.Action.EPG_GENRE, moviesNow.action());
        assertTrue(moviesNow.filmsOnly());
        assertFalse(moviesNow.later());
        assertEquals(-1, moviesNow.seconds());
        assertEquals(0, moviesNow.hours());

        VoiceIntent nowSame = parse("que hay ahora mismo");
        assertEquals(VoiceIntent.Action.EPG_NOW, nowSame.action());
        assertEquals(0, nowSame.hours());
    }

    @Test
    public void nonChannelReferencesAndTimeOfDayDoNotBecomeChannelQueries() {
        VoiceIntent television = parse("que hay en la tele");
        assertEquals(VoiceIntent.Action.EPG_NOW, television.action());
        assertNull(television.query());

        VoiceIntent guide = parse("que dan en la guía");
        assertEquals(VoiceIntent.Action.EPG_NOW, guide.action());
        assertNull(guide.query());

        VoiceIntent live = parse("que hay en vivo");
        assertEquals(VoiceIntent.Action.EPG_NOW, live.action());
        assertNull(live.query());

        // Documentado: las frases de momento del día se ignoran para la ventana.
        VoiceIntent tonight = parse("que peliculas hay esta noche");
        assertEquals(VoiceIntent.Action.EPG_GENRE, tonight.action());
        assertTrue(tonight.filmsOnly());
        assertFalse(tonight.later());
        assertEquals(3, tonight.hours());
    }

    // --- Contrato del objeto -----------------------------------------------------------------

    @Test
    public void unknownIntentIsAllDefaults() {
        VoiceIntent unknown = VoiceIntent.unknown();
        assertEquals(VoiceIntent.Action.UNKNOWN, unknown.action());
        assertNull(unknown.query());
        assertEquals(-1, unknown.channelNumber());
        assertNull(unknown.category());
        assertNull(unknown.genre());
        assertFalse(unknown.filmsOnly());
        assertFalse(unknown.seriesOnly());
        assertFalse(unknown.later());
        assertEquals(-1, unknown.seconds());
        assertEquals(0, unknown.hours());
        assertEquals(unknown, parse("hola"));
        assertEquals(unknown, VoiceCommandParser.parse(null));
        assertEquals(unknown, VoiceCommandParser.parse(""));
    }

    @Test
    public void intentsAreValueObjects() {
        VoiceIntent first = parse("por favor, pon TVN");
        VoiceIntent second = parse("Pon TVN");
        assertEquals(first, second);
        assertEquals(first.hashCode(), second.hashCode());
        assertEquals("tvn", first.query());
        assertFalse(first.equals(parse("pon Mega")));
        assertTrue(first.toString().contains("ZAP_CHANNEL"));
        assertTrue(first.toString().contains("query=tvn"));
    }

    // --- Ayudantes -------------------------------------------------------------------------

    @Test
    public void recognizesAsrMergedQueDanAsGuideQuestion() {
        VoiceIntent intent = parse("Quedan ahora en TVN.");
        assertEquals(VoiceIntent.Action.EPG_CHANNEL, intent.action());
        assertEquals("tvn", intent.query());
        assertEquals(0, intent.hours());
        assertEquals(-1, intent.channelNumber());
        assertFalse(intent.later());
    }

    @Test
    public void doesNotRewriteQuedanOutsideGuideContext() {
        assertUnknown("quedan pocos canales");
    }

    private static VoiceIntent parse(String text) {
        return VoiceCommandParser.parse(text);
    }

    private static void assertUnknown(String text) {
        VoiceIntent intent = parse(text);
        assertEquals("frase: " + text, VoiceIntent.Action.UNKNOWN, intent.action());
        assertEquals("frase: " + text, VoiceIntent.unknown(), intent);
    }

    private static void assertSimple(String text, VoiceIntent.Action action) {
        VoiceIntent intent = parse(text);
        assertEquals("frase: " + text, action, intent.action());
        assertNull(intent.query());
        assertEquals(-1, intent.channelNumber());
        assertNull(intent.category());
        assertNull(intent.genre());
        assertFalse(intent.filmsOnly());
        assertFalse(intent.seriesOnly());
        assertFalse(intent.later());
        assertEquals(-1, intent.seconds());
        assertEquals(0, intent.hours());
    }

    private static void assertZap(String text, String query, int number, String category) {
        VoiceIntent intent = parse(text);
        assertEquals("frase: " + text, VoiceIntent.Action.ZAP_CHANNEL, intent.action());
        assertEquals("frase: " + text, query, intent.query());
        assertEquals("frase: " + text, number, intent.channelNumber());
        assertEquals("frase: " + text, category, intent.category());
        assertNull(intent.genre());
        assertFalse(intent.filmsOnly());
        assertFalse(intent.seriesOnly());
        assertFalse(intent.later());
        assertEquals(-1, intent.seconds());
        assertEquals(0, intent.hours());
    }

    private static void assertFilter(String text, String category, String query) {
        VoiceIntent intent = parse(text);
        assertEquals("frase: " + text, VoiceIntent.Action.FILTER_CATEGORY, intent.action());
        assertEquals("frase: " + text, category, intent.category());
        assertEquals("frase: " + text, query, intent.query());
        assertEquals(-1, intent.channelNumber());
        assertNull(intent.genre());
        assertFalse(intent.filmsOnly());
        assertFalse(intent.seriesOnly());
        assertFalse(intent.later());
        assertEquals(-1, intent.seconds());
        assertEquals(0, intent.hours());
    }
}
