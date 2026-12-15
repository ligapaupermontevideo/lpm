package com.liga.mazos;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MoxfieldDeckServiceTest {

    @Test
    void parseDecksOnlyIncludesPublicDecks() throws Exception {
        MoxfieldDeckService service = new MoxfieldDeckService();
        String json = """
                {"data": [
                    {"publicId": "abc123", "name": "Esper Affinity", "format": "pauper",
                     "publicUrl": "https://moxfield.com/decks/abc123", "visibility": "public",
                     "colors": ["W", "U", "B"]},
                    {"publicId": "def456", "name": "Secret Tech", "format": "pauper",
                     "publicUrl": "https://moxfield.com/decks/def456", "visibility": "private",
                     "colors": ["U"]}
                ]}
                """;

        List<Deck> decks = service.parseDecks(json);

        assertThat(decks).extracting(Deck::name).containsExactly("Esper Affinity");
    }

    @Test
    void parseDecksOnlyIncludesPauperDecks() throws Exception {
        MoxfieldDeckService service = new MoxfieldDeckService();
        String json = """
                {"data": [
                    {"publicId": "abc123", "name": "Esper Affinity", "format": "pauper",
                     "publicUrl": "https://moxfield.com/decks/abc123", "visibility": "public",
                     "colors": ["W", "U", "B"]},
                    {"publicId": "ghi789", "name": "Z-Faltantes totales", "format": "none",
                     "publicUrl": "https://moxfield.com/decks/ghi789", "visibility": "public",
                     "colors": ["W", "U", "B", "R", "G"]},
                    {"publicId": "jkl012", "name": "Some Modern Deck", "format": "modern",
                     "publicUrl": "https://moxfield.com/decks/jkl012", "visibility": "public",
                     "colors": ["R"]}
                ]}
                """;

        List<Deck> decks = service.parseDecks(json);

        assertThat(decks).extracting(Deck::name).containsExactly("Esper Affinity");
    }

    @Test
    void parseDecksExcludesPrivateAndUnlistedPauperDecks() throws Exception {
        MoxfieldDeckService service = new MoxfieldDeckService();
        String json = """
                {"data": [
                    {"publicId": "abc123", "name": "Esper Affinity", "format": "pauper",
                     "publicUrl": "https://moxfield.com/decks/abc123", "visibility": "public",
                     "colors": ["W", "U", "B"]},
                    {"publicId": "def456", "name": "Secret Tech", "format": "pauper",
                     "publicUrl": "https://moxfield.com/decks/def456", "visibility": "private",
                     "colors": ["U"]},
                    {"publicId": "mno345", "name": "Hidden Brew", "format": "pauper",
                     "publicUrl": "https://moxfield.com/decks/mno345", "visibility": "unlisted",
                     "colors": ["B"]}
                ]}
                """;

        List<Deck> decks = service.parseDecks(json);

        assertThat(decks).extracting(Deck::name).containsExactly("Esper Affinity");
    }

    @Test
    void parseDecksKeepsTheMainCardIdForTheDecksArt() throws Exception {
        MoxfieldDeckService service = new MoxfieldDeckService();
        String json = """
                {"data": [
                    {"publicId": "abc123", "name": "Esper Affinity", "format": "pauper",
                     "publicUrl": "https://moxfield.com/decks/abc123", "visibility": "public",
                     "colors": ["W", "U", "B"], "mainCardId": "kp3Z1"}
                ]}
                """;

        Deck deck = service.parseDecks(json).get(0);

        assertThat(deck.mainCardId()).isEqualTo("kp3Z1");
        assertThat(deck.artUrl()).isEqualTo("https://assets.moxfield.net/cards/card-kp3Z1-art_crop.webp");
    }

    // A double-faced featured card's id is a face id, served from a
    // different image path than card ids (and the same id can name an
    // unrelated card there) — this is what showed the wrong art for
    // Orzhov Blade.
    @Test
    void parseDecksUsesTheCardFaceArtWhenTheMainCardIsAFace() throws Exception {
        MoxfieldDeckService service = new MoxfieldDeckService();
        String json = """
                {"data": [
                    {"publicId": "abc123", "name": "Orzhov Blade", "format": "pauper",
                     "publicUrl": "https://moxfield.com/decks/abc123", "visibility": "public",
                     "colors": ["W", "B"], "mainCardId": "Y8qoO", "mainCardIdIsCardFace": true}
                ]}
                """;

        Deck deck = service.parseDecks(json).get(0);

        assertThat(deck.mainCardIsFace()).isTrue();
        assertThat(deck.artUrl()).isEqualTo("https://assets.moxfield.net/cards/card-face-Y8qoO-art_crop.webp");
    }

    @Test
    void parseDecksMapsEveryField() throws Exception {
        MoxfieldDeckService service = new MoxfieldDeckService();
        String json = """
                {"data": [
                    {"publicId": "abc123", "name": "Esper Affinity", "format": "pauper",
                     "publicUrl": "https://moxfield.com/decks/abc123", "visibility": "public",
                     "colors": ["W", "U", "B"]}
                ]}
                """;

        List<Deck> decks = service.parseDecks(json);

        assertThat(decks).containsExactly(
                new Deck("abc123", "Esper Affinity", "pauper", "https://moxfield.com/decks/abc123", List.of("W", "U", "B")));
    }

    @Test
    void getDecksFetchesFreshOnEveryCallInsteadOfCaching() {
        TestableService service = new TestableService();
        List<Deck> first = List.of(new Deck("1", "Esper Affinity", "pauper", "https://moxfield.com/decks/1", List.of("W")));
        List<Deck> second = List.of(new Deck("2", "Dimir Control", "pauper", "https://moxfield.com/decks/2", List.of("U", "B")));

        service.nextResult = first;
        assertThat(service.getDecks()).isEqualTo(first);

        service.nextResult = second;
        assertThat(service.getDecks()).isEqualTo(second);
        assertThat(service.fetchCount).isEqualTo(2);
    }

    @Test
    void getDecksFallsBackToTheLastGoodResultWhenARefreshFails() {
        TestableService service = new TestableService();
        List<Deck> good = List.of(new Deck("1", "Esper Affinity", "pauper", "https://moxfield.com/decks/1", List.of("W")));

        service.nextResult = good;
        assertThat(service.getDecks()).isEqualTo(good);

        service.nextResult = null;
        assertThat(service.getDecks()).isEqualTo(good);
    }

    @Test
    void getDecksFallsBackToTheBundledSnapshotWhenNothingHasEverSucceeded() {
        TestableService service = new TestableService();
        service.nextResult = null;

        assertThat(service.getDecks()).isEqualTo(DeckCatalog.ALL);
    }

    private static final class TestableService extends MoxfieldDeckService {
        List<Deck> nextResult;
        int fetchCount = 0;

        @Override
        List<Deck> fetchFromMoxfield() {
            fetchCount++;
            return nextResult;
        }
    }

}
