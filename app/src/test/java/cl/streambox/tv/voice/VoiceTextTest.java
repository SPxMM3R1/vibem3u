package cl.streambox.tv.voice;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class VoiceTextTest {
    @Test
    public void normalizeRemovesAccentsCaseAndPunctuation() {
        assertEquals("que dan en tvn", VoiceText.normalize("¿Qué DAN en TVN?"));
        assertEquals("musica", VoiceText.normalize("Música"));
        assertEquals("espn 2", VoiceText.normalize("ESPN-2"));
        assertEquals("natgeo", VoiceText.normalize("NatGeo."));
        assertEquals("nino", VoiceText.normalize("niño"));
        assertEquals("a b", VoiceText.normalize("  A   B  "));
        assertEquals("canal 13", VoiceText.normalize("¡Canal 13!"));
        assertEquals("", VoiceText.normalize(null));
        assertEquals("", VoiceText.normalize(""));
        assertEquals("", VoiceText.normalize("¿¡...?!"));
    }

    @Test
    public void stripFillersRemovesPolitenessButNotMeaning() {
        assertEquals("pon tvn", VoiceText.stripFillers("Por favor, pon TVN"));
        assertEquals("poner espn 2", VoiceText.stripFillers("Oye, ¿puedes poner ESPN 2?"));
        assertEquals("ver natgeo", VoiceText.stripFillers("Quiero ver NatGeo, por favor"));
        assertEquals("que dan ahora en tvn",
                VoiceText.stripFillers("A ver qué dan ahora en TVN"));
        assertEquals("ver hbo", VoiceText.stripFillers("Me gustaría ver HBO"));
        assertEquals("pongas tvn", VoiceText.stripFillers("Necesito que pongas TVN"));
        assertEquals("que dan en tvn", VoiceText.stripFillers("Dime qué dan en TVN"));
        assertEquals("pon tvn", VoiceText.stripFillers("Pon TVN gracias"));
        assertEquals("", VoiceText.stripFillers("por favor"));
        assertEquals("no quiero ver tvn", VoiceText.stripFillers("no quiero ver tvn"));
        assertEquals("ponerme musica", VoiceText.stripFillers("puedes ponerme música"));
        assertEquals("pon tvn", VoiceText.stripFillers("pon TVN"));
        assertEquals("", VoiceText.stripFillers(null));
        assertEquals("", VoiceText.stripFillers("   "));
    }

    @Test
    public void cleanIsNormalizePlusStripFillers() {
        assertEquals("pon tvn", VoiceText.clean("Oye, por favor: pon TVN"));
        assertEquals("", VoiceText.clean("gracias"));
    }

    @Test
    public void detectsGuideQuestionsWithoutQuestionMarks() {
        assertTrue(VoiceText.isGuideQuestion("¿Qué películas de acción hay?"));
        assertTrue(VoiceText.isGuideQuestion("que peliculas de accion hay"));
        assertTrue(VoiceText.isGuideQuestion("que deportes hay ahora"));
        assertTrue(VoiceText.isGuideQuestion("que dan ahora en TVN"));
        assertTrue(VoiceText.isGuideQuestion("que dan después en HBO"));
        assertTrue(VoiceText.isGuideQuestion("que hay ahora"));
        assertTrue(VoiceText.isGuideQuestion("que películas hay"));
        assertTrue(VoiceText.isGuideQuestion("que series de comedia hay"));
        assertTrue(VoiceText.isGuideQuestion("que hay de acción"));
        assertTrue(VoiceText.isGuideQuestion("dime que dan en hbo"));
        assertTrue(VoiceText.isGuideQuestion("A ver, ¿qué hay?"));
        assertTrue(VoiceText.isGuideQuestion("cual es la programacion"));
        assertTrue(VoiceText.isGuideQuestion("hay películas de acción"));
        assertTrue(VoiceText.isGuideQuestion("¿hay deportes?"));
        assertTrue(VoiceText.isGuideQuestion("¿películas de acción?"));
        assertTrue(VoiceText.isGuideQuestion("¿deportes?"));
    }

    @Test
    public void doesNotConfuseCommandsOrOtherQuestionsWithGuideQuestions() {
        assertFalse(VoiceText.isGuideQuestion("pon TVN"));
        assertFalse(VoiceText.isGuideQuestion("sube el volumen"));
        assertFalse(VoiceText.isGuideQuestion("abre la guía"));
        assertFalse(VoiceText.isGuideQuestion("cierra la guía"));
        assertFalse(VoiceText.isGuideQuestion("canal siguiente"));
        assertFalse(VoiceText.isGuideQuestion("pon música"));
        assertFalse(VoiceText.isGuideQuestion("vuelve a todos"));
        assertFalse(VoiceText.isGuideQuestion("sintoniza NatGeo"));
        assertFalse(VoiceText.isGuideQuestion("solo canales de música"));
        assertFalse(VoiceText.isGuideQuestion("¿qué canal es ESPN?"));
        assertFalse(VoiceText.isGuideQuestion("¿qué hora es?"));
        assertFalse(VoiceText.isGuideQuestion("hola"));
        assertFalse(VoiceText.isGuideQuestion(null));
    }

    @Test
    public void stripQualitySuffixOnlyTouchesKnownEndings() {
        assertEquals("tvn", VoiceText.stripQualitySuffix("TVN HD"));
        assertEquals("espn 2", VoiceText.stripQualitySuffix("ESPN 2 HD"));
        assertEquals("tvn", VoiceText.stripQualitySuffix("TVN Full HD"));
        assertEquals("tvn", VoiceText.stripQualitySuffix("TVN en HD"));
        assertEquals("tvn", VoiceText.stripQualitySuffix("TVN UHD"));
        assertEquals("tvn", VoiceText.stripQualitySuffix("TVN FHD"));
        assertEquals("tvn", VoiceText.stripQualitySuffix("TVN SD"));
        assertEquals("love nature", VoiceText.stripQualitySuffix("Love Nature 4K"));
        assertEquals("canal 13", VoiceText.stripQualitySuffix("Canal 13"));
        assertEquals("hbo 2", VoiceText.stripQualitySuffix("HBO 2"));
        assertEquals("tnt sports 4", VoiceText.stripQualitySuffix("TNT Sports 4"));
        assertEquals("", VoiceText.stripQualitySuffix(null));
    }
}
