package cl.streambox.tv.voice;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

import cl.streambox.tv.voice.VoiceChannelIndex.Candidate;
import cl.streambox.tv.voice.VoiceChannelIndex.Match;

public final class VoiceChannelIndexTest {
    // --- Nombres --------------------------------------------------------------------------

    @Test
    public void espnReturnsExactThenOrderedCandidates() {
        VoiceChannelIndex index = index(
                candidate("ESPN", "Deportes", 1),
                candidate("ESPN 2", "Deportes", 2),
                candidate("ESPN Premium", "Deportes", 3),
                candidate("HBO", "Cine", 4));

        List<Match> matches = index.search("ESPN");

        assertEquals(List.of("ESPN", "ESPN 2", "ESPN Premium"), names(matches));
        assertTrue(matches.get(0).score() > matches.get(1).score());
        assertTrue(matches.get(1).score() > matches.get(2).score());
        assertEquals(0, matches.get(0).index());
        assertEquals(1, matches.get(1).index());
        assertEquals(2, matches.get(2).index());
    }

    @Test
    public void espn2AndEspnTwoAreTheSameName() {
        VoiceChannelIndex index = index(
                candidate("ESPN 2", "Deportes", 2),
                candidate("ESPN 10", "Deportes", 10),
                candidate("ESPN 2 Chile", "Deportes", 3));

        assertEquals(List.of("ESPN 2", "ESPN 2 Chile"), names(index.search("ESPN2")));
        assertEquals(List.of("ESPN 2", "ESPN 2 Chile"), names(index.search("ESPN 2")));
        assertFalse(names(index.search("ESPN 2")).contains("ESPN 10"));
    }

    @Test
    public void tvnExactTvn3AndTvnThree() {
        VoiceChannelIndex spaced = index(
                candidate("TVN 3", "Nacionales", 2),
                candidate("TVN", "Nacionales", 1));
        assertEquals(List.of("TVN", "TVN 3"), names(spaced.search("TVN")));
        assertEquals(List.of("TVN 3"), names(spaced.search("TVN 3")));
        assertEquals(List.of("TVN 3"), names(spaced.search("TVN3")));

        VoiceChannelIndex joined = index(
                candidate("TVN", "Nacionales", 1),
                candidate("TVN3", "Nacionales", 2));
        assertEquals(List.of("TVN", "TVN3"), names(joined.search("TVN")));
        assertEquals(List.of("TVN3"), names(joined.search("TVN 3")));
        assertEquals(List.of("TVN3"), names(joined.search("TVN3")));
    }

    @Test
    public void natGeoResolvesThroughAliasWithoutAliasTableOnly() {
        VoiceChannelIndex index = index(
                candidate("National Geographic Wild", "Documentales", 2),
                candidate("National Geographic", "Documentales", 1));

        assertEquals(List.of("National Geographic", "National Geographic Wild"),
                names(index.search("NatGeo")));
        assertEquals(List.of("National Geographic", "National Geographic Wild"),
                names(index.search("nat geo")));
        assertEquals(List.of("National Geographic Wild"), names(index.search("NatGeo Wild")));
        assertEquals(List.of("National Geographic", "National Geographic Wild"),
                names(index.search("national geo")));
        assertEquals("National Geographic", names(index.search("geographic")).get(0));
        assertEquals("National Geographic", names(index.search("NatGeo")).get(0));
        assertTrue(index.search("NatGeo").get(0).score() > index.search("NatGeo").get(1).score());
    }

    @Test
    public void exactNatGeoNameBeatsTheExpandedAlias() {
        VoiceChannelIndex index = index(
                candidate("NatGeo", "Documentales", 5),
                candidate("National Geographic", "Documentales", 1));

        List<Match> matches = index.search("NatGeo");

        assertEquals(List.of("NatGeo", "National Geographic"), names(matches));
        assertEquals(5, matches.get(0).candidate().number());
        assertEquals(1, matches.get(1).candidate().number());
        assertTrue(matches.get(0).score() > matches.get(1).score());
    }

    @Test
    public void qualitySuffixOnlyBreaksTies() {
        VoiceChannelIndex index = index(
                candidate("Love Nature", "Documentales", 1),
                candidate("Love Nature 4K", "Documentales", 2),
                candidate("TVN", "Nacionales", 3));

        assertEquals(List.of("Love Nature", "Love Nature 4K"), names(index.search("Love Nature")));
        assertEquals(List.of("Love Nature 4K", "Love Nature"), names(index.search("Love Nature 4K")));
        assertEquals(List.of("TVN"), names(index.search("TVN HD")));
        assertEquals(List.of("TVN"), names(index.search("TVN Full HD")));
        assertEquals(List.of("TVN"), names(index.search("TVN UHD")));
    }

    @Test
    public void punctuationSpacesAndCaseDoNotMatter() {
        VoiceChannelIndex index = index(
                candidate("TNT-Sports 1", "Deportes", 1),
                candidate("Canal-13", "Nacionales", 4),
                candidate("ESPN2", "Deportes", 2));

        assertEquals(List.of("TNT-Sports 1"), names(index.search("TNT Sports 1")));
        assertEquals(List.of("TNT-Sports 1"), names(index.search("tnt sports 1")));
        assertEquals(List.of("Canal-13"), names(index.search("Canal 13")));
        assertEquals(List.of("ESPN2"), names(index.search("ESPN 2")));
    }

    @Test
    public void wordPrefixAndContiguousSubsequenceCandidates() {
        VoiceChannelIndex index = index(
                candidate("ESPN Chile", "Deportes", 1),
                candidate("Sky Sports F1", "Deportes", 2),
                candidate("National Geographic", "Documentales", 3));

        assertEquals(List.of("ESPN Chile"), names(index.search("espn chi")));
        assertEquals(List.of("Sky Sports F1"), names(index.search("sports")));
        assertEquals(List.of("National Geographic"), names(index.search("geographic")));
    }

    @Test
    public void articlesArePreservedForExactNames() {
        VoiceChannelIndex index = index(
                candidate("Red", "Nacionales", 1),
                candidate("La Red", "Nacionales", 2));

        assertEquals(List.of("La Red", "Red"), names(index.search("la red")));
        assertEquals(List.of("Red", "La Red"), names(index.search("red")));
    }

    @Test
    public void stableOrderOnEqualScores() {
        VoiceChannelIndex index = index(
                candidate("Deportes Dos", "Deportes", 2),
                candidate("Deportes Uno", "Deportes", 1));

        List<Match> matches = index.search("deportes");

        assertEquals(List.of("Deportes Dos", "Deportes Uno"), names(matches));
        assertEquals(matches.get(0).score(), matches.get(1).score());
        assertEquals(0, matches.get(0).index());
        assertEquals(1, matches.get(1).index());
    }

    // --- Números --------------------------------------------------------------------------

    @Test
    public void canalOneNeverPicksCanalTenOrCanalOneHundred() {
        VoiceChannelIndex index = index(
                candidate("Canal 10", "Nacionales", 10),
                candidate("Canal 1", "Nacionales", 1),
                candidate("Canal 100", "Nacionales", 100));

        List<Match> one = index.search("canal 1");
        assertEquals(List.of("Canal 1"), names(one));
        assertEquals(1, one.get(0).candidate().number());
        assertEquals(1, one.get(0).index());
        assertFalse(names(one).contains("Canal 10"));
        assertFalse(names(one).contains("Canal 100"));

        assertEquals(List.of("Canal 10"), names(index.search("canal 10")));
        assertEquals(List.of("Canal 100"), names(index.search("canal 100")));
    }

    @Test
    public void canalOneFallsBackToTheExactNumber() {
        VoiceChannelIndex index = index(
                candidate("Canal 10", "Nacionales", 10),
                candidate("TVN", "Nacionales", 1),
                candidate("Canal 100", "Nacionales", 100));

        List<Match> matches = index.search("canal 1");

        assertEquals(List.of("TVN"), names(matches));
        assertEquals(1, matches.get(0).candidate().number());
        assertFalse(names(matches).contains("Canal 10"));
    }

    @Test
    public void exactCanalNameWinsOverNumberInSearchButMatchNumberIsStrict() {
        VoiceChannelIndex index = index(
                candidate("Canal 13", "Nacionales", 4),
                candidate("Noticiero", "Noticias nacionales", 13));

        List<Match> search = index.search("canal 13");
        assertEquals(List.of("Canal 13", "Noticiero"), names(search));
        assertEquals(4, search.get(0).candidate().number());
        assertEquals(13, search.get(1).candidate().number());
        assertTrue(search.get(0).score() > search.get(1).score());

        List<Match> byNumber = index.matchNumber(13);
        assertEquals(List.of("Noticiero"), names(byNumber));
        assertEquals(13, byNumber.get(0).candidate().number());
        assertEquals(980, byNumber.get(0).score());

        // «canal trece» se escribe como el nombre de la marca; «trece» a secas es número.
        assertEquals(List.of("Canal 13", "Noticiero"), names(index.search("canal trece")));
        List<Match> bare = index.search("trece");
        assertEquals("Noticiero", bare.get(0).candidate().name());
        assertEquals(13, bare.get(0).candidate().number());

        List<Match> digits = index.search("13");
        assertEquals("Noticiero", digits.get(0).candidate().name());
        assertEquals(13, digits.get(0).candidate().number());
    }

    @Test
    public void numberWordsAndDigitSequencesResolveToTheChannelNumber() {
        VoiceChannelIndex index = index(
                candidate("Canal 104", "Nacionales", 104),
                candidate("Canal 10", "Nacionales", 10),
                candidate("Canal 1", "Nacionales", 1));

        assertEquals("Canal 104", names(index.search("canal ciento cuatro")).get(0));
        assertEquals("Canal 104", names(index.search("canal uno cero cuatro")).get(0));
        assertEquals("Canal 104", names(index.search("canal uno cero cuatro hd")).get(0));
        assertEquals("Canal 104", names(index.search("canal 104")).get(0));
        assertEquals("Canal 104", names(index.search("104")).get(0));

        List<Match> one = index.search("canal 1");
        assertEquals(List.of("Canal 1"), names(one));
    }

    @Test
    public void matchNumberIsExactAndKeepsInputOrder() {
        VoiceChannelIndex index = index(
                candidate("Uno", "Nacionales", 1),
                candidate("Otro Uno", "Nacionales", 1),
                candidate("Diez", "Nacionales", 10),
                candidate("Cero", "Nacionales", 0));

        assertEquals(List.of("Uno", "Otro Uno"), names(index.matchNumber(1)));
        assertEquals(List.of("Diez"), names(index.matchNumber(10)));
        assertEquals(List.of("Cero"), names(index.matchNumber(0)));
        assertTrue(index.matchNumber(2).isEmpty());
        assertTrue(index.matchNumber(-1).isEmpty());
        assertTrue(index.matchNumber(99).isEmpty());
    }

    // --- Categorías -----------------------------------------------------------------------

    @Test
    public void categoriesUseGroupsNotChannelNames() {
        VoiceChannelIndex index = index(
                candidate("Música Uno", "Música", 1),
                candidate("Noticias Nacional", "Noticias nacionales", 2),
                candidate("Noticias Mundo", "Noticias internacionales", 3),
                candidate("Cine Uno", "Cine", 4),
                candidate("Deportes Uno", "Deportes", 5),
                candidate("Promo", "Promociones", 6),
                candidate("Internacional Uno", "Internacional", 7),
                candidate("Nacional Uno", "Nacionales", 8),
                candidate("Noticias", "Noticias", 9),
                candidate("Sin Grupo", "", 10),
                candidate("Música en Deportes", "Deportes", 11));

        assertEquals(List.of("Música Uno"), names(index.matchCategory("música")));
        assertEquals(List.of("Música Uno"), names(index.matchCategory("musica")));
        assertEquals(List.of("Música Uno"), names(index.matchCategory("canal de música")));
        assertEquals(List.of("Deportes Uno", "Música en Deportes"),
                names(index.matchCategory("deportes")));
        assertEquals(List.of("Cine Uno"), names(index.matchCategory("cine")));
        assertEquals(List.of("Cine Uno"), names(index.matchCategory("peliculas")));
        assertEquals(List.of("Noticias", "Noticias Nacional", "Noticias Mundo"),
                names(index.matchCategory("noticias")));
        assertEquals(List.of("Noticias Nacional"),
                names(index.matchCategory("noticias nacionales")));
        assertEquals(List.of("Noticias Mundo"),
                names(index.matchCategory("noticias internacionales")));
        assertEquals(List.of("Nacional Uno"), names(index.matchCategory("nacionales")));
        assertEquals(List.of("Internacional Uno"), names(index.matchCategory("internacional")));
        assertEquals(List.of("Promo"), names(index.matchCategory("promociones")));
        assertEquals(List.of("Promo"), names(index.matchCategory("promo")));
        assertTrue(index.matchCategory("inexistente").isEmpty());
        assertTrue(index.matchCategory("").isEmpty());
        assertTrue(index.matchCategory(null).isEmpty());
    }

    @Test
    public void categoryOrderExactGroupBeforeChildrenAndIndexOnTies() {
        VoiceChannelIndex index = index(
                candidate("Nacional", "Noticias nacionales", 2),
                candidate("Mundo", "Noticias internacionales", 3),
                candidate("Todo", "Noticias", 9));

        assertEquals(List.of("Todo", "Nacional", "Mundo"), names(index.matchCategory("noticias")));
        assertTrue(index.matchCategory("noticias").get(0).score()
                > index.matchCategory("noticias").get(1).score());
        assertEquals(index.matchCategory("noticias").get(1).score(),
                index.matchCategory("noticias").get(2).score());
    }

    // --- Integración con VoiceIntent -------------------------------------------------------

    @Test
    public void resolveZapCategoryNameAndNumber() {
        VoiceChannelIndex index = index(
                candidate("Música Uno", "Música", 1),
                candidate("Música Dos", "Música", 2),
                candidate("Noticias Nacional", "Noticias nacionales", 3),
                candidate("Cine Uno", "Cine", 4),
                candidate("TVN", "Nacionales", 5),
                candidate("Promo", "Promociones", 6));

        assertEquals(List.of("Música Uno", "Música Dos"),
                names(index.resolve(VoiceCommandParser.parse("pon música"))));
        assertEquals(List.of("Música Uno", "Música Dos"),
                names(index.resolve(VoiceCommandParser.parse("pon el canal de música"))));
        assertEquals(List.of("TVN"),
                names(index.resolve(VoiceCommandParser.parse("pon TVN"))));
        assertEquals(List.of("TVN"),
                names(index.resolve(VoiceCommandParser.parse("canal 5"))));
        assertEquals(List.of("TVN"),
                names(index.resolve(VoiceCommandParser.parse("pon el canal 5"))));
        assertEquals(List.of("Música Uno", "Música Dos"),
                names(index.resolve(VoiceCommandParser.parse("ver música"))));
        assertEquals(List.of("Cine Uno"),
                names(index.resolve(VoiceCommandParser.parse("pon cine"))));
    }

    @Test
    public void resolveFilterCategoryAndIgnoresOtherActions() {
        VoiceChannelIndex index = index(
                candidate("Música Uno", "Música", 1),
                candidate("Música Dos", "Música", 2),
                candidate("Noticias Nacional", "Noticias nacionales", 3),
                candidate("Noticias Mundo", "Noticias internacionales", 4),
                candidate("Promo", "Promociones", 5));

        assertEquals(List.of("Música Uno", "Música Dos"),
                names(index.resolve(VoiceCommandParser.parse("solo canales de música"))));
        assertEquals(List.of("Noticias Nacional", "Noticias Mundo"),
                names(index.resolve(VoiceCommandParser.parse("muéstrame noticias"))));
        assertEquals(List.of("Promo"),
                names(index.resolve(VoiceCommandParser.parse("solo canales de promociones"))));
        assertTrue(index.resolve(VoiceCommandParser.parse("vuelve a todos")).isEmpty());
        assertTrue(index.resolve(VoiceCommandParser.parse("sube el volumen")).isEmpty());
        assertTrue(index.resolve(VoiceCommandParser.parse("abre la guía")).isEmpty());
        assertTrue(index.resolve(null).isEmpty());
        assertTrue(index.resolve(VoiceIntent.unknown()).isEmpty());
    }

    @Test
    public void resolveNumberVersusBrandFollowsTheQueryPhrase() {
        VoiceChannelIndex index = index(
                candidate("Canal 13", "Nacionales", 4),
                candidate("Noticiero", "Noticias nacionales", 13));

        // «pon el trece»: número 13 (query "13") gana por número; la marca queda como candidata.
        List<Match> bare = index.resolve(VoiceCommandParser.parse("pon el trece"));
        assertEquals("Noticiero", bare.get(0).candidate().name());
        assertEquals("Canal 13", bare.get(1).candidate().name());

        // «pon canal trece»: la consulta conserva «canal», así que gana la marca exacta.
        List<Match> named = index.resolve(VoiceCommandParser.parse("pon canal trece"));
        assertEquals("Canal 13", named.get(0).candidate().name());
        assertEquals("Noticiero", named.get(1).candidate().name());

        assertEquals(List.of("Canal 13", "Noticiero"),
                names(index.resolve(VoiceCommandParser.parse("canal 13"))));
    }

    @Test
    public void adultCandidatesAreOnlyAsVisibleAsTheCallerMakesThem() {
        VoiceChannelIndex withoutAdults = index(candidate("TVN", "Nacionales", 1));
        assertTrue(withoutAdults.resolve(VoiceCommandParser.parse("pon adultos")).isEmpty());

        VoiceChannelIndex withAdults = index(
                candidate("TVN", "Nacionales", 1),
                candidate("Adulto Uno", "Adultos", 2));
        List<Match> matches = withAdults.resolve(VoiceCommandParser.parse("pon adultos"));
        assertEquals(List.of("Adulto Uno"), names(matches));
    }

    // --- Robustez -------------------------------------------------------------------------

    @Test
    public void emptyIndexesQueriesAndNullsAreSafe() {
        VoiceChannelIndex empty = new VoiceChannelIndex(Collections.emptyList());
        assertEquals(0, empty.size());
        assertTrue(empty.search("ESPN").isEmpty());
        assertTrue(empty.matchNumber(1).isEmpty());
        assertTrue(empty.matchCategory("musica").isEmpty());
        assertTrue(empty.resolve(VoiceIntent.unknown()).isEmpty());
        assertEquals(0, new VoiceChannelIndex(null).size());

        VoiceChannelIndex index = index(candidate("TVN", "Nacionales", 1));
        assertTrue(index.search(null).isEmpty());
        assertTrue(index.search("").isEmpty());
        assertTrue(index.search("   ").isEmpty());
        assertTrue(index.search("¿?").isEmpty());
        assertTrue(index.search("zzz").isEmpty());
        assertTrue(index.matchNumber(-1).isEmpty());
        assertTrue(index.matchNumber(99).isEmpty());
        assertTrue(index.matchCategory(null).isEmpty());
        assertTrue(index.matchCategory("").isEmpty());
        assertTrue(index.matchCategory("inexistente").isEmpty());
        assertTrue(index.resolve(null).isEmpty());
        assertTrue(index.resolve(VoiceIntent.unknown()).isEmpty());
    }

    @Test
    public void copiesCandidatesAndPreservesIndexesWithNullEntries() {
        List<Candidate> source = new ArrayList<>(Arrays.asList(
                candidate("HBO", "Cine", 1),
                candidate("ESPN", "Deportes", 2),
                candidate("TVN", "Nacionales", 3)));
        VoiceChannelIndex index = new VoiceChannelIndex(source);
        source.clear();

        assertEquals(3, index.size());
        List<Match> tvn = index.search("TVN");
        assertEquals(1, tvn.size());
        assertEquals(2, tvn.get(0).index());
        assertEquals("TVN", tvn.get(0).candidate().name());
        assertEquals(3, tvn.get(0).candidate().number());
        assertEquals("HBO", index.search("hbo").get(0).candidate().name());
        assertEquals(0, index.search("hbo").get(0).index());

        VoiceChannelIndex withNull = new VoiceChannelIndex(
                Arrays.asList(null, candidate("TVN", "Nacionales", 1)));
        assertEquals(2, withNull.size());
        assertEquals(1, withNull.search("TVN").get(0).index());
    }

    // --- Ayudantes -------------------------------------------------------------------------

    private static VoiceChannelIndex index(Candidate... candidates) {
        return new VoiceChannelIndex(Arrays.asList(candidates));
    }

    private static Candidate candidate(String name, String group, int number) {
        return new Candidate(name, group, number);
    }

    private static List<String> names(List<Match> matches) {
        List<String> result = new ArrayList<>();
        for (Match match : matches) result.add(match.candidate().name());
        return result;
    }
}
