package cl.streambox.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;

import org.junit.Test;

public final class EpgCategoriesTest {
    private static void assertSingleTag(String expected, String... labels) {
        for (String label : labels) {
            assertEquals(label, Collections.singleton(expected), EpgCategories.tagsForLabel(label));
        }
    }

    private static void assertTags(String label, String... expected) {
        assertEquals(label,
                new LinkedHashSet<>(Arrays.asList(expected)),
                new LinkedHashSet<>(EpgCategories.tagsForLabel(label)));
    }

    @Test
    public void normalizesLabelsAndDeduplicatesThem() {
        List<String> normalized = EpgCategories.normalize(Arrays.asList(
                "  Acción  ",
                "acción",
                " Película\tde\nacción ",
                "ACCION",
                "",
                "   ",
                null,
                "Ciencia\u00A0ficción",
                "Drama",
                "drama",
                "  Película de acción  "
        ));

        assertEquals(
                Arrays.asList("Acción", "Película de acción", "Ciencia ficción", "Drama"),
                normalized
        );
        assertEquals("a b c", EpgCategories.normalizeLabel("  a \n\tb   c "));
        assertEquals("", EpgCategories.normalizeLabel(null));
        assertEquals("", EpgCategories.normalizeLabel("   "));
        assertTrue(EpgCategories.normalize(null).isEmpty());
        assertTrue(EpgCategories.normalize(Collections.emptyList()).isEmpty());
    }

    @Test
    public void capsCountAndLengthAndKeepsOrder() {
        List<String> many = new ArrayList<>();
        for (int index = 0; index < 25; index++) many.add("Género " + index);

        List<String> normalized = EpgCategories.normalize(many);

        assertEquals(EpgCategories.MAX_CATEGORIES_PER_PROGRAMME, normalized.size());
        assertEquals("Género 0", normalized.get(0));
        assertEquals("Género 15", normalized.get(15));
        assertEquals(EpgCategories.MAX_CATEGORY_CHARS,
                EpgCategories.normalizeLabel("x".repeat(200)).length());
        assertThrows(UnsupportedOperationException.class, () -> normalized.add("Género 99"));
    }

    @Test
    public void storesNormalizedCategoriesInProgrammeImmutably() {
        EpgProgramme programme = new EpgProgramme(
                "c",
                "t",
                1L,
                2L,
                "desc",
                Arrays.asList(" Acción ", "acción", "Película")
        );

        assertEquals(Arrays.asList("Acción", "Película"), programme.getCategories());
        assertThrows(UnsupportedOperationException.class,
                () -> programme.getCategories().add("Drama"));
        assertTrue(new EpgProgramme("c", "t", 1L, 2L).getCategories().isEmpty());
        assertTrue(new EpgProgramme("c", "t", 1L, 2L, "desc").getCategories().isEmpty());
    }

    @Test
    public void mapsEquivalentLabelsAcrossLanguages() {
        assertSingleTag(EpgCategories.ACTION, "Acción", "Action");
        assertSingleTag(EpgCategories.MOVIE, "Película", "Pelicula", "Películas", "Cine", "Movie",
                "Film");
        assertSingleTag(EpgCategories.ADVENTURE, "Aventura", "Adventure");
        assertSingleTag(EpgCategories.SCIENCE_FICTION, "Ciencia ficción", "Ciencia ficcion",
                "Sci-Fi", "Science fiction", "C.Ficción", "C. Ficción");
        assertSingleTag(EpgCategories.COMEDY, "Comedia", "Comedy");
        assertSingleTag(EpgCategories.DRAMA, "Drama");
        assertSingleTag(EpgCategories.THRILLER, "Suspenso", "Thriller");
        assertSingleTag(EpgCategories.HORROR, "Terror", "Horror");
        assertSingleTag(EpgCategories.CRIME, "Crimen", "Crime");
        assertSingleTag(EpgCategories.FAMILY, "Infantil", "Familia", "Children", "Family");
        assertSingleTag(EpgCategories.DOCUMENTARY, "Documental", "Documentary", "Documentaire");
        assertSingleTag(EpgCategories.SPORTS, "Deporte", "Sports");
        assertSingleTag(EpgCategories.NEWS, "Noticias", "News", "Journal");
        assertSingleTag(EpgCategories.ANIMATION, "Animación", "Animated");
        assertSingleTag(EpgCategories.MYSTERY, "Misterio", "Mystery");
        assertSingleTag(EpgCategories.ROMANCE, "Romance", "Romántica");
        assertSingleTag(EpgCategories.WESTERN, "Western", "Oeste");
        assertSingleTag(EpgCategories.FANTASY, "Fantasía", "Fantasy");
        assertSingleTag(EpgCategories.REALITY, "Reality Show");
        assertSingleTag(EpgCategories.MUSIC, "Música", "Music");
        assertSingleTag(EpgCategories.ADULT, "Erotic", "Erotiek", "Adults only");
        assertSingleTag(EpgCategories.MARTIAL_ARTS, "Martial arts");
    }

    @Test
    public void mapsSportsSubgenresAndCompositeLabels() {
        assertTags("Fútbol", EpgCategories.SPORTS, EpgCategories.FOOTBALL);
        assertTags("Fútbol Americano", EpgCategories.SPORTS, EpgCategories.AMERICAN_FOOTBALL);
        assertTags("NFL", EpgCategories.SPORTS, EpgCategories.AMERICAN_FOOTBALL);
        assertTags("NBA", EpgCategories.SPORTS, EpgCategories.BASKETBALL);
        assertTags("MLB", EpgCategories.SPORTS, EpgCategories.BASEBALL);
        assertTags("Anime", EpgCategories.ANIMATION, EpgCategories.ANIME);
        assertTags("Sports talk", EpgCategories.SPORTS, EpgCategories.TALK);
        assertTags("Comedy drama", EpgCategories.COMEDY, EpgCategories.DRAMA);
        assertTags("Crime drama", EpgCategories.CRIME, EpgCategories.DRAMA);
        assertTags("Historical drama", EpgCategories.DRAMA, EpgCategories.HISTORY);
        assertTags("Cine de acción", EpgCategories.MOVIE, EpgCategories.ACTION);
        assertTags("Action movie", EpgCategories.MOVIE, EpgCategories.ACTION);
        assertTags("Series de drama", EpgCategories.SERIES, EpgCategories.DRAMA);
        assertTags("Acción y Aventura", EpgCategories.ACTION, EpgCategories.ADVENTURE);
        assertTags("Documental de naturaleza", EpgCategories.DOCUMENTARY, EpgCategories.NATURE);
        assertTags("Documental de la naturaleza", EpgCategories.DOCUMENTARY, EpgCategories.NATURE);
        assertTags("La película de acción", EpgCategories.MOVIE, EpgCategories.ACTION);
        assertTags("The action movie", EpgCategories.MOVIE, EpgCategories.ACTION);
        assertTags("['documentary', 'food']", EpgCategories.DOCUMENTARY, EpgCategories.COOKING);
        assertTags("Nature + Travels", EpgCategories.NATURE, EpgCategories.TRAVEL);
        assertTags("Books & literature", EpgCategories.LITERATURE);
        assertTags("Bus./financial", EpgCategories.BUSINESS);

        assertTags("Action sports", EpgCategories.SPORTS);
        assertFalse(EpgCategories.tagsForLabel("Action sports").contains(EpgCategories.ACTION));
        assertFalse(EpgCategories.tagsForLabel("Fútbol Americano").contains(EpgCategories.FOOTBALL));
        assertFalse(EpgCategories.tagsForLabel("Animated").contains(EpgCategories.ANIME));
        assertTrue(EpgCategories.tagsForLabel("XYZ").isEmpty());
        assertTrue(EpgCategories.tagsForLabel("Info").isEmpty());
        assertTrue(EpgCategories.tagsForLabel("[]").isEmpty());
        assertTrue(EpgCategories.tagsForLabel(null).isEmpty());

        assertEquals(
                new LinkedHashSet<>(Arrays.asList(EpgCategories.MOVIE, EpgCategories.ACTION)),
                EpgCategories.tagsForCategories(Arrays.asList(" Acción ", "Película"))
        );
        assertTrue(EpgCategories.tagsForCategories(null).isEmpty());
    }

    @Test
    public void parsesNaturalLanguageQueries() {
        EpgCategories.Query movieAction = EpgCategories.Query.parse("¿Qué películas de acción hay?");
        assertEquals(Collections.singleton(EpgCategories.MOVIE), movieAction.getTypes());
        assertEquals(Collections.singleton(EpgCategories.ACTION), movieAction.getGenres());
        assertFalse(movieAction.isEmpty());
        EpgCategories.Query unaccented = EpgCategories.Query.parse("QUE PELICULAS DE ACCION HAY");
        assertEquals(movieAction.getTypes(), unaccented.getTypes());
        assertEquals(movieAction.getGenres(), unaccented.getGenres());

        EpgCategories.Query seriesDrama = EpgCategories.Query.parse("series de drama");
        assertEquals(Collections.singleton(EpgCategories.SERIES), seriesDrama.getTypes());
        assertEquals(Collections.singleton(EpgCategories.DRAMA), seriesDrama.getGenres());

        EpgCategories.Query action = EpgCategories.Query.parse("¿qué hay de acción?");
        assertTrue(action.getTypes().isEmpty());
        assertEquals(Collections.singleton(EpgCategories.ACTION), action.getGenres());

        EpgCategories.Query sports = EpgCategories.Query.parse("deportes");
        assertTrue(sports.getTypes().isEmpty());
        assertEquals(Collections.singleton(EpgCategories.SPORTS), sports.getGenres());

        EpgCategories.Query football = EpgCategories.Query.parse("fútbol");
        assertEquals(Collections.singleton(EpgCategories.FOOTBALL), football.getGenres());

        EpgCategories.Query americanFootball = EpgCategories.Query.parse("fútbol americano");
        assertEquals(Collections.singleton(EpgCategories.AMERICAN_FOOTBALL),
                americanFootball.getGenres());

        EpgCategories.Query actionSports = EpgCategories.Query.parse("deportes de acción");
        assertEquals(Collections.singleton(EpgCategories.SPORTS), actionSports.getGenres());
        assertFalse(actionSports.getGenres().contains(EpgCategories.ACTION));
        EpgCategories.Query singularActionSport = EpgCategories.Query.parse("deporte de acción");
        assertEquals(Collections.singleton(EpgCategories.SPORTS),
                singularActionSport.getGenres());

        EpgCategories.Query movieOnly = EpgCategories.Query.parse("película");
        assertEquals(Collections.singleton(EpgCategories.MOVIE), movieOnly.getTypes());
        assertTrue(movieOnly.getGenres().isEmpty());

        EpgCategories.Query news = EpgCategories.Query.parse("noticias");
        assertTrue(news.getTypes().isEmpty());
        assertEquals(Collections.singleton(EpgCategories.NEWS), news.getGenres());

        EpgCategories.Query horrorMovie = EpgCategories.Query.parse("películas de terror");
        assertEquals(Collections.singleton(EpgCategories.MOVIE), horrorMovie.getTypes());
        assertEquals(Collections.singleton(EpgCategories.HORROR), horrorMovie.getGenres());

        assertTrue(EpgCategories.Query.parse("XYZ").isEmpty());
        assertTrue(EpgCategories.Query.parse("").isEmpty());
        assertTrue(EpgCategories.Query.parse((CharSequence) null).isEmpty());

        EpgCategories.Query built = EpgCategories.Query.of(
                EpgCategories.MOVIE, EpgCategories.ACTION);
        assertEquals(movieAction.getTypes(), built.getTypes());
        assertEquals(movieAction.getGenres(), built.getGenres());
        assertEquals(movieAction.getGenres(),
                EpgCategories.Query.of("Película", "Acción").getGenres());
        assertEquals(Collections.singleton(EpgCategories.FOOTBALL),
                EpgCategories.Query.of(null, "Fútbol").getGenres());
    }

    @Test
    public void movieActionQueryRejectsSportsAndDescriptionFalsePositives() {
        EpgCategories.Query query = EpgCategories.Query.parse("¿qué películas de acción hay?");

        assertTrue(query.matchesCategories(Arrays.asList("Acción", "Película")));
        assertTrue(query.matchesCategories(Arrays.asList("Action", "Movie")));
        assertTrue(query.matchesCategories(Arrays.asList("Película", "Acción", "Drama")));
        assertTrue(query.matchesCategories(Collections.singletonList("Cine de acción")));
        assertTrue(query.matchesCategories(Arrays.asList("Movie", "Action", "Adventure")));

        assertFalse(query.matchesCategories(Collections.singletonList("Acción")));
        assertFalse(query.matchesCategories(Collections.singletonList("Película")));
        assertFalse(query.matchesCategories(Arrays.asList("Deporte", "Fútbol")));
        assertFalse(query.matchesCategories(Collections.singletonList("Action sports")));
        assertFalse(query.matchesCategories(Arrays.asList("Series", "Action", "Anime")));
        assertFalse(query.matchesCategories(Arrays.asList("Anime", "Action", "Series")));
        assertFalse(query.matchesCategories(Collections.emptyList()));
        assertFalse(query.matchesCategories(null));

        EpgProgramme sportsWithActionDescription = new EpgProgramme(
                "c",
                "Partido de fútbol",
                0L,
                1L,
                "Una película de acción llena de deporte y emoción.",
                Arrays.asList("Deporte", "Fútbol")
        );
        assertFalse(query.matches(sportsWithActionDescription));

        EpgProgramme titleAndDescriptionOnly = new EpgProgramme(
                "c",
                "Película de acción",
                0L,
                1L,
                "Película de acción",
                Collections.emptyList()
        );
        assertFalse(query.matches(titleAndDescriptionOnly));

        EpgProgramme documentary = new EpgProgramme(
                "c",
                "Acción por el clima",
                0L,
                1L,
                "",
                Collections.singletonList("Documental")
        );
        assertFalse(query.matches(documentary));
    }

    @Test
    public void genreAndTypeQueriesKeepSportsSpecificity() {
        EpgCategories.Query movies = EpgCategories.Query.parse("películas");
        assertTrue(movies.matchesCategories(Collections.singletonList("Película")));
        assertTrue(movies.matchesCategories(Collections.singletonList("Cine de acción")));
        assertFalse(movies.matchesCategories(Collections.singletonList("Acción")));
        assertFalse(movies.matchesCategories(Arrays.asList("Series", "Anime")));

        EpgCategories.Query seriesAction = EpgCategories.Query.parse("series de acción");
        assertTrue(seriesAction.matchesCategories(Arrays.asList("Series", "Action")));
        assertFalse(seriesAction.matchesCategories(Arrays.asList("Película", "Acción")));
        assertFalse(seriesAction.matchesCategories(Arrays.asList("Series", "Drama")));

        EpgCategories.Query action = EpgCategories.Query.parse("acción");
        assertTrue(action.matchesCategories(Arrays.asList("Acción", "Película")));
        assertTrue(action.matchesCategories(Arrays.asList("Series", "Action")));
        assertFalse(action.matchesCategories(Collections.singletonList("Action sports")));

        EpgCategories.Query sports = EpgCategories.Query.parse("deportes");
        assertTrue(sports.matchesCategories(Collections.singletonList("Deporte")));
        assertTrue(sports.matchesCategories(Arrays.asList("Action sports")));
        assertTrue(sports.matchesCategories(Arrays.asList("Deporte", "Fútbol")));
        assertFalse(sports.matchesCategories(Arrays.asList("Acción", "Película")));

        EpgCategories.Query football = EpgCategories.Query.parse("fútbol");
        assertTrue(football.matchesCategories(Arrays.asList("Deporte", "Fútbol")));
        assertTrue(football.matchesCategories(Arrays.asList("Fútbol Español")));
        assertFalse(football.matchesCategories(Collections.singletonList("Deporte")));
        assertFalse(football.matchesCategories(Arrays.asList("Fútbol Americano")));

        EpgCategories.Query nfl = EpgCategories.Query.parse("NFL");
        assertTrue(nfl.matchesCategories(Arrays.asList("Fútbol Americano")));
        assertTrue(nfl.matchesCategories(Arrays.asList("NFL")));

        EpgCategories.Query anime = EpgCategories.Query.parse("anime");
        EpgCategories.Query animation = EpgCategories.Query.parse("animación");
        assertTrue(anime.matchesCategories(Collections.singletonList("Anime")));
        assertFalse(anime.matchesCategories(Collections.singletonList("Animated")));
        assertTrue(animation.matchesCategories(Collections.singletonList("Anime")));
        assertTrue(animation.matchesCategories(Collections.singletonList("Animated")));

        EpgCategories.Query news = EpgCategories.Query.parse("noticias");
        assertTrue(news.matchesCategories(Collections.singletonList("News")));
        assertFalse(news.matchesCategories(Collections.singletonList("Info")));
        assertFalse(news.matchesCategories(Collections.singletonList("Deporte")));
    }
}
