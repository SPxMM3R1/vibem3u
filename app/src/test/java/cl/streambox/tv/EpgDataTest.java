package cl.streambox.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;

public final class EpgDataTest {
    @Test
    public void immutableSnapshotSortsProgramsBeforeIndexing() {
        List<EpgProgramme> source = new ArrayList<>(Arrays.asList(
                new EpgProgramme("b", "B tarde", 2_000L, 3_000L),
                new EpgProgramme("a", "A tarde", 2_000L, 3_000L),
                new EpgProgramme("a", "A ahora", 1_000L, 2_000L)
        ));

        EpgData snapshot = new EpgData(source);
        source.clear();

        assertEquals(3, snapshot.getProgrammeCount());
        assertEquals("A ahora", snapshot.findCurrent("a", 1_500L).getTitle());
        assertEquals("A tarde", snapshot.findNext("a", 1_500L).getTitle());
    }

    @Test
    public void upcomingStartsAtTheRunningProgrammeAndKeepsStartOrder() {
        EpgData snapshot = new EpgData(List.of(
                new EpgProgramme("a", "Anterior", 0L, 1_000L),
                new EpgProgramme("a", "Ahora", 1_000L, 2_000L),
                new EpgProgramme("a", "Siguiente", 2_000L, 3_000L),
                new EpgProgramme("a", "Después", 3_000L, 4_000L),
                new EpgProgramme("b", "Otro canal", 1_000L, 2_000L)
        ));

        List<EpgProgramme> upcoming = snapshot.findUpcoming("a", 1_500L, 3);
        assertEquals(
                List.of("Ahora", "Siguiente", "Después"),
                List.of(upcoming.get(0).getTitle(), upcoming.get(1).getTitle(), upcoming.get(2).getTitle())
        );
        assertEquals(3, upcoming.size());

        List<EpgProgramme> gap = snapshot.findUpcoming("a", 500L, 2);
        assertEquals("Anterior", gap.get(0).getTitle());
        assertEquals("Ahora", gap.get(1).getTitle());

        assertEquals(0, snapshot.findUpcoming("a", 1_500L, 0).size());
        assertEquals(0, snapshot.findUpcoming("missing", 1_500L, 3).size());
        assertEquals(0, snapshot.findUpcoming("a", 9_999L, 3).size());
    }

    @Test
    public void mergingOneSnapshotAvoidsASecondCopy() {
        EpgData original = new EpgData(List.of(
                new EpgProgramme("a", "A", 1_000L, 2_000L)
        ));

        assertSame(original, EpgData.merge(List.of(original)));

        LinkedHashMap<String, EpgData> byUrl = new LinkedHashMap<>();
        byUrl.put("https://guide.example/a.xml", original);
        String firstSignature = EpgData.mergeSignature(byUrl);
        byUrl.put("https://guide.example/a.xml", original);
        assertEquals(firstSignature, EpgData.mergeSignature(byUrl));
    }

    @Test
    public void mergeIgnoresEmptySnapshotsAndAvoidsReindexing() {
        EpgData one = new EpgData(List.of(
                new EpgProgramme("a", "A", 1_000L, 2_000L, "", List.of("Acción"))
        ));
        EpgData empty = new EpgData(Collections.emptyList());

        assertSame(one, EpgData.merge(Arrays.asList(empty, one)));
        assertSame(one, EpgData.merge(Arrays.asList(one, empty)));
        assertSame(EpgData.empty(), EpgData.merge(Arrays.asList(
                empty, new EpgData(Collections.emptyList()))));
        assertEquals(1, EpgData.merge(Arrays.asList(one, empty)).getProgrammeCount());
    }

    @Test
    public void programmeMergeReusesSharedCategoriesWhenOnlyOneSideHasThem() {
        EpgProgramme withCategories = new EpgProgramme(
                "a", "Título", 1_000L, 2_000L, "", Arrays.asList("Acción", "Drama"));
        EpgProgramme withoutCategories = new EpgProgramme(
                "a", "Título", 1_000L, 2_000L, "");

        EpgProgramme mergedFirst = EpgProgramme.merge(withCategories, withoutCategories);
        assertSame(withCategories.getCategories(), mergedFirst.getCategories());

        EpgProgramme mergedSecond = EpgProgramme.merge(withoutCategories, withCategories);
        assertSame(withCategories.getCategories(), mergedSecond.getCategories());

        EpgProgramme withSynopsis = new EpgProgramme(
                "a", "Título", 1_000L, 2_000L, "Sinopsis");
        assertEquals("Sinopsis", EpgProgramme.merge(withoutCategories, withSynopsis)
                .getDescription());
    }

    @Test
    public void mergeUnionsCategoriesOfIdenticalProgrammes() {
        EpgProgramme first = new EpgProgramme(
                "a", "Acción total", 1_000L, 2_000L, "",
                Arrays.asList("Acción", "Drama")
        );
        EpgProgramme second = new EpgProgramme(
                "a", "Acción total", 1_000L, 2_000L, "Sinopsis de la otra fuente",
                Arrays.asList("Drama", "Action", "Película")
        );
        EpgProgramme other = new EpgProgramme(
                "a", "Otro programa", 1_000L, 2_000L, "",
                Collections.singletonList("Comedia")
        );
        EpgData one = new EpgData(Arrays.asList(first, other));
        EpgData two = new EpgData(Collections.singletonList(second));

        EpgData merged = EpgData.merge(Arrays.asList(one, two));

        assertEquals(2, merged.getProgrammeCount());
        EpgProgramme movie = find(merged, "Acción total");
        assertNotNull(movie);
        assertEquals(
                Arrays.asList("Acción", "Drama", "Action", "Película"),
                movie.getCategories()
        );
        assertEquals("Sinopsis de la otra fuente", movie.getDescription());
        EpgProgramme otherProgramme = find(merged, "Otro programa");
        assertNotNull(otherProgramme);
        assertEquals(Collections.singletonList("Comedia"), otherProgramme.getCategories());
    }

    @Test
    public void programmeMergeKeepsFirstMetadataAndFillsMissingSynopsis() {
        EpgProgramme first = new EpgProgramme(
                "c", "Título", 1_000L, 2_000L, "",
                Arrays.asList("Acción", "Drama")
        );
        EpgProgramme second = new EpgProgramme(
                "otro", "Otro título", 9_000L, 9_500L, "Sinopsis de respaldo",
                Arrays.asList("Drama", "Action", "Película")
        );

        EpgProgramme merged = EpgProgramme.merge(first, second);

        assertEquals("c", merged.getChannelId());
        assertEquals("Título", merged.getTitle());
        assertEquals(1_000L, merged.getStartMillis());
        assertEquals(2_000L, merged.getStopMillis());
        assertEquals("Sinopsis de respaldo", merged.getDescription());
        assertEquals(
                Arrays.asList("Acción", "Drama", "Action", "Película"),
                merged.getCategories()
        );
        assertThrows(UnsupportedOperationException.class,
                () -> merged.getCategories().add("Comedia"));
    }

    @Test
    public void snapshotSignatureNoticesCategoryChanges() {
        EpgData plain = new EpgData(List.of(
                new EpgProgramme("a", "Mismo", 1_000L, 2_000L)
        ));
        EpgData withAction = new EpgData(List.of(
                new EpgProgramme("a", "Mismo", 1_000L, 2_000L, "", List.of("Acción"))
        ));
        Map<String, EpgData> byUrl = new LinkedHashMap<>();
        byUrl.put("https://guide.example/a.xml", plain);
        String plainSignature = EpgData.mergeSignature(byUrl);
        byUrl.put("https://guide.example/a.xml", withAction);

        assertNotEquals(plainSignature, EpgData.mergeSignature(byUrl));
    }

    @Test
    public void findProgrammesFiltersByGenreTypeAndTimeWindow() {
        long now = 10_000L;
        long hour = 3_600_000L;
        EpgData data = new EpgData(Arrays.asList(
                new EpgProgramme("a", "Película de acción", now - 1_000L, now + hour, "acción",
                        Arrays.asList("Acción", "Película")),
                new EpgProgramme("b", "Partido", now, now + hour,
                        "Una película de acción con mucho deporte.",
                        Arrays.asList("Deporte", "Fútbol")),
                new EpgProgramme("c", "Serie de acción", now + 10_000L, now + hour, "",
                        Arrays.asList("Series", "Action")),
                new EpgProgramme("d", "Deporte extremo", now + 20_000L, now + hour, "",
                        Collections.singletonList("Action sports")),
                new EpgProgramme("e", "Cine de acción", now + 30_000L, now + hour, "",
                        Collections.singletonList("Cine de acción")),
                new EpgProgramme("f", "Sin categorías", now + 40_000L, now + hour,
                        "Película de acción", Collections.emptyList()),
                new EpgProgramme("g", "Futura", now + 8 * hour, now + 9 * hour, "",
                        Arrays.asList("Movie", "Action")),
                new EpgProgramme("h", "Pasada", now - 3 * hour, now - 2 * hour, "",
                        Arrays.asList("Movie", "Action")),
                new EpgProgramme("i", "Acción sin tipo", now + 50_000L, now + hour, "",
                        Collections.singletonList("Acción")),
                new EpgProgramme("j", "Otra película", now + 60_000L, now + hour, "",
                        Collections.singletonList("Película"))
        ));
        EpgCategories.Query movieAction = EpgCategories.Query.parse(
                "¿Qué películas de acción hay?");

        List<EpgProgramme> matches = data.findProgrammes(movieAction, now, now + 2 * hour);

        assertEquals(List.of("Película de acción", "Cine de acción"), titles(matches));
        assertEquals("a", matches.get(0).getChannelId());
        assertEquals("e", matches.get(1).getChannelId());

        List<EpgProgramme> extended = data.findProgrammes(movieAction, now, now + 10 * hour);
        assertEquals(List.of("Película de acción", "Cine de acción", "Futura"), titles(extended));

        List<EpgProgramme> limited = data.findProgrammes(movieAction, now, now + 2 * hour, 1);
        assertEquals(1, limited.size());
        assertEquals("Película de acción", limited.get(0).getTitle());
        assertTrue(data.findProgrammes(movieAction, now, now + 2 * hour, 0).isEmpty());
        assertTrue(data.findProgrammes(movieAction, now, now).isEmpty());
        assertTrue(data.findProgrammes(null, now, now + hour).isEmpty());
        assertTrue(data.findProgrammes(EpgCategories.Query.parse("XYZ"), now, now + hour).isEmpty());

        List<EpgProgramme> sports = data.findProgrammes(
                EpgCategories.Query.parse("deportes"), now, now + 2 * hour);
        assertEquals(List.of("Partido", "Deporte extremo"), titles(sports));

        List<EpgProgramme> action = data.findProgrammes(
                EpgCategories.Query.parse("acción"), now, now + 2 * hour);
        assertEquals(
                List.of("Película de acción", "Serie de acción", "Cine de acción",
                        "Acción sin tipo"),
                titles(action)
        );

        List<EpgProgramme> series = data.findProgrammes(
                EpgCategories.Query.parse("series de acción"), now, now + 2 * hour);
        assertEquals(List.of("Serie de acción"), titles(series));

        assertEquals(10, data.getProgrammes().size());
        assertThrows(UnsupportedOperationException.class,
                () -> data.getProgrammes().add(new EpgProgramme("z", "Z", 0L, 1L)));
    }

    private static EpgProgramme find(EpgData data, String title) {
        for (EpgProgramme programme : data.getProgrammes()) {
            if (title.equals(programme.getTitle())) return programme;
        }
        return null;
    }

    private static List<String> titles(List<EpgProgramme> programmes) {
        List<String> result = new ArrayList<>();
        for (EpgProgramme programme : programmes) result.add(programme.getTitle());
        return result;
    }
}
