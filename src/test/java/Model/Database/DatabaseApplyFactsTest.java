package Model.Database;

import Model.CardsLists.Card;
import Model.CardsLists.CardRarity;
import Model.Database.Source.CardInfoReader;
import Model.Database.Source.SourceCard;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.StringReader;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code desktop_database_changes.md} B8 and B9 ({@code [S4-93]}, {@code [S4-99]}): a {@link Card} is filled from the facts
 * the card file reader keeps, with the same values the card list had when it was built from the JSON tree: monster
 * numbers (0 when absent or not a number), link markers and type line split from their joined form, the Cardmarket price
 * from {@code price_cardmarket}, the rarities from the rarity codes, the artwork number from the image position.
 *
 * <p>Partitions. Card kind: monster, link monster, spell. Facts: all present; numbers missing; a question mark as attack;
 * no type; no type line (the race is used); no price.</p>
 */
class DatabaseApplyFactsTest {

    private static SourceCard sourceCard(String cardJson) throws IOException {
        String file = "{\"data\":[" + cardJson + "]}";
        return CardInfoReader.read(new StringReader(file), true).cards().get(0);
    }

    private static Card apply(String cardJson) throws IOException {
        SourceCard sourceCard = sourceCard(cardJson);
        Card card = new Card();
        Database.applyFacts(card, sourceCard, 0, Database.availableRaritiesOf(sourceCard));
        return card;
    }

    @Test
    @DisplayName("a monster gets its numbers, attribute, type line, price, rarities, archetype and the artwork number of its image")
    void monster() throws IOException {
        Card card = apply("{\"id\":46986414,\"name\":\"Dark Magician\",\"type\":\"Normal Monster\",\"desc\":\"text\","
                + "\"race\":\"Spellcaster\",\"atk\":2500,\"def\":2100,\"level\":7,\"attribute\":\"DARK\","
                + "\"archetype\":\"Dark Magician\",\"typeline\":[\"Spellcaster\",\"Normal\"],"
                + "\"card_images\":[{\"id\":46986414,\"image_url\":\"u\"},{\"id\":46986415,\"image_url\":\"v\"}],"
                + "\"card_sets\":[{\"set_code\":\"LOB-EN005\",\"set_rarity_code\":\"(UR)\"},{\"set_code\":\"SDY-006\",\"set_rarity_code\":\"(UR)\"}],"
                + "\"card_prices\":[{\"cardmarket_price\":\"0.35\"}]}");

        assertEquals("46986414", card.getPassCode());
        assertEquals("text", card.getDescription());
        assertEquals("Normal Monster", card.getCardType());
        assertEquals("Spellcaster", card.getMonsterType());
        assertEquals(2500, card.getAtk());
        assertEquals(2100, card.getDef());
        assertEquals(7, card.getLevel());
        assertEquals("DARK", card.getAttribute());
        assertEquals(List.of("Spellcaster", "Normal"), card.getCardProperties());
        assertEquals(List.of("Dark Magician"), card.getArchetypes());
        assertEquals("0.35", card.getPrice());
        assertEquals("1", card.getArtNumber());
        assertEquals(List.of(CardRarity.ULTRA_RARE), card.getAvailableRarities());
    }

    @Test
    @DisplayName("a link monster gets its markers and link value")
    void linkMonster() throws IOException {
        Card card = apply("{\"id\":1,\"name\":\"Link\",\"type\":\"Link Monster\",\"race\":\"Cyberse\",\"atk\":1800,"
                + "\"linkval\":2,\"linkmarkers\":[\"Top\",\"Bottom\"],\"card_images\":[{\"id\":1}]}");

        assertEquals(2, card.getLinkVal());
        assertEquals(List.of("Top", "Bottom"), card.getLinkMarker());
        assertEquals(0, card.getDef());
    }

    @Test
    @DisplayName("an attack written as a question mark is 0, as optInt gave before")
    void questionMarkAttack() throws IOException {
        Card card = apply("{\"id\":1,\"name\":\"Odd\",\"type\":\"Effect Monster\",\"atk\":\"?\",\"card_images\":[{\"id\":1}]}");

        assertEquals(0, card.getAtk());
    }

    @Test
    @DisplayName("a spell has no monster fact; without a type line the race is the only property")
    void spell() throws IOException {
        Card card = apply("{\"id\":2,\"name\":\"Spell\",\"type\":\"Spell Card\",\"race\":\"Quick-Play\",\"atk\":5,\"card_images\":[{\"id\":2}]}");

        assertEquals(List.of("Quick-Play"), card.getCardProperties());
        assertEquals(0, card.getAtk());
        assertTrue(card.getAvailableRarities() == null || card.getAvailableRarities().isEmpty());
    }

    @Test
    @DisplayName("a card without type is refused (the artwork is skipped by the caller)")
    void withoutType() throws IOException {
        SourceCard sourceCard = sourceCard("{\"id\":3,\"name\":\"No type\",\"card_images\":[{\"id\":3}]}");

        assertThrows(IllegalStateException.class,
                () -> Database.applyFacts(new Card(), sourceCard, 0, List.of()));
    }

    @Test
    @DisplayName("the artwork number is the position of the image plus one")
    void artworkNumber() throws IOException {
        SourceCard sourceCard = sourceCard("{\"id\":4,\"name\":\"Art\",\"type\":\"Spell Card\",\"card_images\":[{\"id\":4},{\"id\":5}]}");
        Card card = new Card();

        Database.applyFacts(card, sourceCard, 1, List.of());

        assertEquals("2", card.getArtNumber());
    }
}
