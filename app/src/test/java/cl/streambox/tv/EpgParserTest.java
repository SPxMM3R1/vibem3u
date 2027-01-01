package cl.streambox.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

public class EpgParserTest {
    @Test
    public void parsesXmlTvAndFindsCurrentProgramme() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<tv><channel id=\"0104\"><display-name>TVN</display-name></channel>"
                + "<programme channel=\"0104\" start=\"20260719180000 -0400\" stop=\"20260719190000 -0400\">"
                + "<title lang=\"es\">Noticias Central</title></programme>"
                + "<programme channel=\"0104\" start=\"20260719190000 -0400\" stop=\"20260719200000 -0400\">"
                + "<title lang=\"es\">Programa siguiente</title></programme></tv>";

        EpgData data = EpgParser.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        long currentTime = EpgParser.parseXmlTvTime("20260719183000 -0400");

        assertEquals(2, data.getProgrammeCount());
        EpgProgramme current = data.findCurrent("0104", currentTime);
        assertNotNull(current);
        assertEquals("Noticias Central", current.getTitle());
        assertEquals(List.of(), current.getCategories());
        EpgProgramme next = data.findNext("0104", currentTime);
        assertNotNull(next);
        assertEquals("Programa siguiente", next.getTitle());
        assertNull(data.findCurrent("canal-inexistente", currentTime));
    }

    @Test
    public void parsesAllCategoriesAndKeepsDescriptionSeparate() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<tv><channel id=\"0104\"><display-name>TVN</display-name></channel>"
                + "<programme channel=\"0104\" start=\"20260719180000 -0400\" stop=\"20260719190000 -0400\">"
                + "<title>Acción total</title>"
                + "<category lang=\"es\">  Acción </category>"
                + "<desc lang=\"es\">Sinopsis con acción y deporte.</desc>"
                + "<category>Película</category>"
                + "<category>Acción</category>"
                + "<category>  </category>"
                + "<category lang=\"en\">Action</category>"
                + "</programme>"
                + "<programme channel=\"0104\" start=\"20260719190000 -0400\" stop=\"20260719200000 -0400\">"
                + "<title>Partido</title><desc>Deporte en vivo.</desc><category>Deporte</category>"
                + "<category>Fútbol</category></programme></tv>";

        EpgData data = EpgParser.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        long currentTime = EpgParser.parseXmlTvTime("20260719183000 -0400");
        EpgProgramme movie = data.findCurrent("0104", currentTime);

        assertNotNull(movie);
        assertEquals(
                Arrays.asList("Acción", "Película", "Action"),
                movie.getCategories()
        );
        assertEquals("Sinopsis con acción y deporte.", movie.getDescription());
        assertThrows(UnsupportedOperationException.class,
                () -> movie.getCategories().add("Drama"));

        EpgProgramme sports = data.findCurrent(
                "0104", EpgParser.parseXmlTvTime("20260719193000 -0400"));
        assertNotNull(sports);
        assertEquals(Arrays.asList("Deporte", "Fútbol"), sports.getCategories());
        assertEquals("Deporte en vivo.", sports.getDescription());
    }

    @Test
    public void capsCategoriesPerProgramme() throws Exception {
        StringBuilder xml = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?><tv>")
                .append("<programme channel=\"c\" start=\"20260719180000 -0400\" ")
                .append("stop=\"20260719190000 -0400\"><title>Muchas etiquetas</title>");
        for (int index = 0; index < 20; index++) {
            xml.append("<category>Género ").append(index).append("</category>");
        }
        xml.append("</programme></tv>");

        EpgData data = EpgParser.parse(
                new ByteArrayInputStream(xml.toString().getBytes(StandardCharsets.UTF_8)));
        EpgProgramme programme = data.findCurrent(
                "c", EpgParser.parseXmlTvTime("20260719183000 -0400"));

        assertNotNull(programme);
        assertEquals(EpgCategories.MAX_CATEGORIES_PER_PROGRAMME,
                programme.getCategories().size());
        assertEquals("Género 0", programme.getCategories().get(0));
        assertEquals("Género 15", programme.getCategories().get(15));
    }

    @Test
    public void sharesIdenticalCategoryListsAndDescriptionsBetweenProgrammes() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><tv>"
                + "<programme channel=\"c\" start=\"20260719180000 -0400\" stop=\"20260719190000 -0400\">"
                + "<title>Noticias</title><desc>  Boletín   informativo. </desc>"
                + "<category>Noticias</category><category>Actualidad</category></programme>"
                + "<programme channel=\"c\" start=\"20260719190000 -0400\" stop=\"20260719200000 -0400\">"
                + "<title>Noticias 2</title><desc>Boletín informativo.</desc>"
                + "<category>Noticias</category><category>Actualidad</category></programme>"
                + "<programme channel=\"c\" start=\"20260719200000 -0400\" stop=\"20260719210000 -0400\">"
                + "<title>Deportes</title><desc>Boletín informativo.</desc>"
                + "<category>Deportes</category></programme></tv>";

        EpgData data = EpgParser.parse(
                new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        EpgProgramme first = data.findCurrent(
                "c", EpgParser.parseXmlTvTime("20260719183000 -0400"));
        EpgProgramme second = data.findCurrent(
                "c", EpgParser.parseXmlTvTime("20260719193000 -0400"));
        EpgProgramme third = data.findCurrent(
                "c", EpgParser.parseXmlTvTime("20260719203000 -0400"));

        assertNotNull(first);
        assertNotNull(second);
        assertNotNull(third);
        assertEquals(Arrays.asList("Noticias", "Actualidad"), first.getCategories());
        assertSame(first.getCategories(), second.getCategories());
        assertEquals("Boletín informativo.", first.getDescription());
        assertSame(first.getDescription(), second.getDescription());
        assertSame(first.getDescription(), third.getDescription());
        assertEquals(Arrays.asList("Deportes"), third.getCategories());
        assertThrows(UnsupportedOperationException.class,
                () -> first.getCategories().add("Drama"));
    }

    @Test
    public void acceptsTimezoneWithColon() {
        assertEquals(
                EpgParser.parseXmlTvTime("20260719180000 -0400"),
                EpgParser.parseXmlTvTime("20260719180000 -04:00"));
    }
}
