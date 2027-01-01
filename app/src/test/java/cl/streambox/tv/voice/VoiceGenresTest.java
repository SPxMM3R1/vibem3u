package cl.streambox.tv.voice;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

public final class VoiceGenresTest {
    @Test
    public void canonicalSlugsMatchEpgCategoriesVocabulary() {
        assertEquals("action", VoiceGenres.lookup("Acción"));
        assertEquals("adventure", VoiceGenres.lookup("aventura"));
        assertEquals("science_fiction", VoiceGenres.lookup("ciencia ficción"));
        assertEquals("science_fiction", VoiceGenres.lookup("sci-fi"));
        assertEquals("science_fiction", VoiceGenres.lookup("ficción científica"));
        assertEquals("comedy", VoiceGenres.lookup("comedia"));
        assertEquals("drama", VoiceGenres.lookup("drama"));
        assertEquals("thriller", VoiceGenres.lookup("suspenso"));
        assertEquals("thriller", VoiceGenres.lookup("thriller"));
        assertEquals("horror", VoiceGenres.lookup("terror"));
        assertEquals("horror", VoiceGenres.lookup("horror"));
        assertEquals("crime", VoiceGenres.lookup("crimen"));
        assertEquals("crime", VoiceGenres.lookup("policial"));
        assertEquals("family", VoiceGenres.lookup("infantil"));
        assertEquals("family", VoiceGenres.lookup("familia"));
        assertEquals("documentary", VoiceGenres.lookup("documental"));
        assertEquals("documentary", VoiceGenres.lookup("documentales"));
        assertEquals("sports", VoiceGenres.lookup("deportes"));
        assertEquals("sports", VoiceGenres.lookup("deporte"));
        assertEquals("sports", VoiceGenres.lookup("deportes de acción"));
        assertEquals("news", VoiceGenres.lookup("noticias"));
        assertEquals("music", VoiceGenres.lookup("música"));
        assertEquals("music", VoiceGenres.lookup("conciertos"));
        assertEquals("culture", VoiceGenres.lookup("cultura"));
        assertEquals("entertainment", VoiceGenres.lookup("variedades"));
        assertEquals("nature", VoiceGenres.lookup("naturaleza"));
        assertEquals("history", VoiceGenres.lookup("historia"));
        assertEquals("science", VoiceGenres.lookup("ciencia"));
        assertEquals("educational", VoiceGenres.lookup("educación"));
        assertEquals("animation", VoiceGenres.lookup("dibujos animados"));
        assertEquals("anime", VoiceGenres.lookup("anime"));
        assertEquals("fantasy", VoiceGenres.lookup("fantasía"));
        assertEquals("mystery", VoiceGenres.lookup("misterio"));
        assertEquals("romance", VoiceGenres.lookup("romance"));
        assertEquals("western", VoiceGenres.lookup("vaqueros"));
        assertEquals("biography", VoiceGenres.lookup("biografía"));
        assertEquals("cooking", VoiceGenres.lookup("cocina"));
        assertEquals("travel", VoiceGenres.lookup("viajes"));
        assertEquals("reality", VoiceGenres.lookup("reality show"));
        assertEquals("game_show", VoiceGenres.lookup("concurso"));
        assertEquals("talk", VoiceGenres.lookup("entrevista"));
        assertEquals("health", VoiceGenres.lookup("salud"));
        assertEquals("technology", VoiceGenres.lookup("tecnología"));
        assertEquals("business", VoiceGenres.lookup("economía"));
        assertEquals("politics", VoiceGenres.lookup("política"));
        assertEquals("arts", VoiceGenres.lookup("arte"));
        assertEquals("fashion", VoiceGenres.lookup("moda"));
        assertEquals("martial_arts", VoiceGenres.lookup("artes marciales"));
        assertEquals("religion", VoiceGenres.lookup("religión"));
        assertEquals("war", VoiceGenres.lookup("guerra"));
        assertEquals("adult", VoiceGenres.lookup("adultos"));
    }

    @Test
    public void sportsSubgenresUseTheirOwnTags() {
        assertEquals("football", VoiceGenres.lookup("fútbol"));
        assertEquals("football", VoiceGenres.lookup("soccer"));
        assertEquals("american_football", VoiceGenres.lookup("fútbol americano"));
        assertEquals("american_football", VoiceGenres.lookup("NFL"));
        assertEquals("baseball", VoiceGenres.lookup("béisbol"));
        assertEquals("basketball", VoiceGenres.lookup("básquetbol"));
        assertEquals("tennis", VoiceGenres.lookup("tenis"));
        assertEquals("motorsport", VoiceGenres.lookup("fórmula 1"));
        assertEquals("motorsport", VoiceGenres.lookup("motociclismo"));
        assertEquals("boxing", VoiceGenres.lookup("boxeo"));
        assertEquals("cycling", VoiceGenres.lookup("ciclismo"));
        assertEquals("esports", VoiceGenres.lookup("videojuegos competitivos"));
        assertEquals("rugby", VoiceGenres.lookup("rugby"));
        assertEquals("hockey", VoiceGenres.lookup("hockey"));
        assertEquals("volleyball", VoiceGenres.lookup("voleibol"));
    }

    @Test
    public void findInChoosesFirstMentionedThenLongest() {
        assertEquals("action", VoiceGenres.findIn("acción y aventura"));
        assertEquals("adventure", VoiceGenres.findIn("aventura y acción"));
        assertEquals("science_fiction", VoiceGenres.findIn("ciencia ficción"));
        assertEquals("science", VoiceGenres.findIn("ciencia"));
        assertEquals("sports", VoiceGenres.findIn("deporte de acción"));
        assertEquals("documentary", VoiceGenres.findIn("documental de naturaleza"));
        assertEquals("comedy", VoiceGenres.findIn("comedia romántica"));
        assertEquals("drama", VoiceGenres.findIn("drama histórico"));
        assertEquals("news", VoiceGenres.findIn("las noticias de la mañana"));
        assertEquals("family", VoiceGenres.findIn("programa para niños"));
        assertEquals("action", VoiceGenres.lookup("películas de acción"));
        assertEquals("comedy", VoiceGenres.lookup("series de comedia"));
    }

    @Test
    public void typesAreNotGenresAndUnknownIsNotGuessed() {
        assertNull(VoiceGenres.lookup("películas"));
        assertNull(VoiceGenres.lookup("series"));
        assertNull(VoiceGenres.lookup("telenovelas"));
        assertNull(VoiceGenres.lookup("accionista"));
        // findIn busca la etiqueta aunque haya palabras alrededor; no se inventa un género nuevo.
        assertEquals("sports", VoiceGenres.lookup("deportes raros"));
        assertNull(VoiceGenres.lookup("coches"));
        assertNull(VoiceGenres.lookup(""));
        assertNull(VoiceGenres.lookup(null));
    }

    @Test
    public void canonicalListContainsExpectedTagsButNotTypes() {
        List<String> all = VoiceGenres.canonicalGenres();
        assertTrue(all.contains("action"));
        assertTrue(all.contains("adventure"));
        assertTrue(all.contains("science_fiction"));
        assertTrue(all.contains("comedy"));
        assertTrue(all.contains("drama"));
        assertTrue(all.contains("thriller"));
        assertTrue(all.contains("horror"));
        assertTrue(all.contains("family"));
        assertTrue(all.contains("documentary"));
        assertTrue(all.contains("sports"));
        assertTrue(all.contains("football"));
        assertTrue(all.contains("news"));
        assertTrue(all.contains("music"));
        assertTrue(all.contains("religion"));
        assertTrue(all.contains("war"));
        assertFalse(all.contains("movie"));
        assertFalse(all.contains("series"));
        boolean rejected = false;
        try {
            all.add("otro");
        } catch (UnsupportedOperationException expected) {
            rejected = true;
        }
        assertTrue(rejected);
    }
}
