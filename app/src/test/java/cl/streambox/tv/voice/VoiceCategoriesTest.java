package cl.streambox.tv.voice;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

public final class VoiceCategoriesTest {
    @Test
    public void lookupAcceptsSlugsAliasesAndPhrases() {
        assertEquals("musica", VoiceCategories.lookup("Música"));
        assertEquals("musica", VoiceCategories.lookup("canal de música"));
        assertEquals("musica", VoiceCategories.lookup("canales de musica"));
        assertEquals("peliculas", VoiceCategories.lookup("Cine"));
        assertEquals("peliculas", VoiceCategories.lookup("películas"));
        assertEquals("deportes", VoiceCategories.lookup("Deportes"));
        assertEquals("deportes", VoiceCategories.lookup("solo canales de deportes"));
        assertEquals("series", VoiceCategories.lookup("series"));
        assertEquals("documentales", VoiceCategories.lookup("documentales"));
        assertEquals("infantil", VoiceCategories.lookup("Infantil"));
        assertEquals("infantil", VoiceCategories.lookup("canales para niños"));
        assertEquals("nacionales", VoiceCategories.lookup("canales nacionales"));
        assertEquals("internacional", VoiceCategories.lookup("canales internacionales"));
        assertEquals("noticias", VoiceCategories.lookup("noticias"));
        assertEquals("noticias nacionales", VoiceCategories.lookup("Noticias nacionales"));
        assertEquals("noticias nacionales",
                VoiceCategories.lookup("canales de noticias nacionales"));
        assertEquals("noticias internacionales",
                VoiceCategories.lookup("canales de noticias internacionales"));
        assertEquals("religion", VoiceCategories.lookup("canales religiosos"));
        assertEquals("cultura", VoiceCategories.lookup("cultural"));
        assertEquals("entretenimiento", VoiceCategories.lookup("variedades"));
        assertEquals("relajacion", VoiceCategories.lookup("relajación"));
        assertEquals("adultos", VoiceCategories.lookup("adultos"));
        assertEquals("general", VoiceCategories.lookup("general"));
    }

    @Test
    public void lookupRejectsUnknownOrEmptyText() {
        assertNull(VoiceCategories.lookup("fútbol"));
        assertNull(VoiceCategories.lookup("ESPN"));
        assertNull(VoiceCategories.lookup("deportes extremos"));
        assertNull(VoiceCategories.lookup("canal"));
        assertNull(VoiceCategories.lookup(""));
        assertNull(VoiceCategories.lookup(null));
    }

    @Test
    public void groupsFromTheRealLayoutResolveToCanonicalCategories() {
        assertEquals("peliculas", VoiceCategories.forGroup("Cine"));
        assertEquals("deportes", VoiceCategories.forGroup("Deportes"));
        assertEquals("documentales", VoiceCategories.forGroup("Documentales"));
        assertEquals("infantil", VoiceCategories.forGroup("Infantil"));
        assertEquals("musica", VoiceCategories.forGroup("Música"));
        assertEquals("nacionales", VoiceCategories.forGroup("Nacionales"));
        assertEquals("noticias nacionales", VoiceCategories.forGroup("Noticias nacionales"));
        assertEquals("noticias internacionales",
                VoiceCategories.forGroup("Noticias internacionales"));
        assertEquals("internacional", VoiceCategories.forGroup("Internacional"));
        assertEquals("series", VoiceCategories.forGroup("Series"));
        assertEquals("adultos", VoiceCategories.forGroup("Adultos"));
        assertNull(VoiceCategories.forGroup("Promociones"));
        assertNull(VoiceCategories.forGroup(""));
    }

    @Test
    public void broadNewsIncludesBothNewsGroupsButNationalDoesNot() {
        assertTrue(VoiceCategories.matchesGroup("noticias", "Noticias nacionales"));
        assertTrue(VoiceCategories.matchesGroup("noticias", "Noticias internacionales"));
        assertTrue(VoiceCategories.matchesGroup("noticias", "Noticias"));
        assertTrue(VoiceCategories.matchesGroup("noticias nacionales", "Noticias nacionales"));
        assertFalse(VoiceCategories.matchesGroup("noticias nacionales", "Noticias internacionales"));
        assertFalse(VoiceCategories.matchesGroup("nacionales", "Noticias nacionales"));
        assertFalse(VoiceCategories.matchesGroup("internacional", "Noticias internacionales"));
        assertTrue(VoiceCategories.matchesGroup("peliculas", "Cine"));
        assertTrue(VoiceCategories.matchesGroup("cine", "peliculas"));
        assertTrue(VoiceCategories.matchesGroup("deportes", "Deportes"));
        assertFalse(VoiceCategories.matchesGroup("musica", "Deportes"));
        assertFalse(VoiceCategories.matchesGroup("desconocida", "Deportes"));
        assertFalse(VoiceCategories.matchesGroup("deportes", ""));
    }

    @Test
    public void canonicalListIsStableAndUnmodifiable() {
        List<String> canonical = VoiceCategories.canonicalCategories();
        assertTrue(canonical.contains("musica"));
        assertTrue(canonical.contains("noticias"));
        assertTrue(canonical.contains("noticias nacionales"));
        assertTrue(canonical.contains("noticias internacionales"));
        assertTrue(canonical.contains("peliculas"));
        assertTrue(canonical.contains("deportes"));
        assertTrue(canonical.contains("adultos"));
        boolean rejected = false;
        try {
            canonical.add("otra");
        } catch (UnsupportedOperationException expected) {
            rejected = true;
        }
        assertTrue(rejected);
    }
}
