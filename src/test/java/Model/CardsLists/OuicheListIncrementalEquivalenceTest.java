package Model.CardsLists;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Checks that the synchronised OuicheList equals a full recompute, over a partition of the input space
 * (ouichelist.md, "Synchronisation"), and that it still mirrors the Decks and Collections.
 * <p>
 * Each test is one operation on one kind of container and runs every combination of: section, competing
 * container, number of owned copies against the demand, required condition, owned conditions, "don't remove"
 * flag, artwork request and, for owned cards, the name of their category.
 * <p>
 * The reference is the generation as it is today, not the specification: where the generation itself differs from
 * it ([S4-44]: a specific artwork accepts another artwork outside Global Collections), so does the reference.
 */
class OuicheListIncrementalEquivalenceTest {

    static Stream<Arguments> operationsAndContainers() {
        List<Arguments> arguments = new ArrayList<>();
        for (Operation operation : Operation.values()) {
            for (Container container : Container.values()) {
                if (operation == Operation.DECK_DELETE && !container.isDeck()) {
                    continue;
                }
                arguments.add(Arguments.of(operation, container));
            }
        }
        return arguments.stream();
    }

    private static List<Scenario> scenarios(Operation operation, Container container) {
        boolean ownedOperation = operation.name().startsWith("OWNED");
        List<String> sections = container.isDeck() ? List.of("main", "extra", "side") : List.of("cards");
        List<Scenario> scenarios = new ArrayList<>();
        for (String section : sections) {
            for (Competitor competitor : Competitor.values()) {
                for (Supply supply : Supply.values()) {
                    for (boolean conditionRequired : new boolean[]{false, true}) {
                        for (OwnedQuality quality : OwnedQuality.values()) {
                            for (boolean dontRemove : new boolean[]{false, true}) {
                                for (Artwork artwork : Artwork.values()) {
                                    scenarios.add(new Scenario(section, competitor, supply, conditionRequired,
                                            quality, dontRemove, artwork, false));
                                    if (ownedOperation) {
                                        scenarios.add(new Scenario(section, competitor, supply, conditionRequired,
                                                quality, dontRemove, artwork, true));
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        return scenarios;
    }

    private static CardElement copyOfCard(String identifier, String imagePath) {
        Card card = new Card();
        card.setKonamiId(identifier);
        card.setPassCode(identifier);
        card.setName_EN("Card " + identifier);
        card.setImagePath(imagePath);
        return new CardElement(card);
    }

    private static CardElement wantedSlot(Scenario scenario) {
        CardElement slot = copyOfCard("1000", scenario.artwork() == Artwork.SPECIFIC_NOT_OWNED ? "art2" : "art1");
        if (scenario.artwork() != Artwork.ANY) {
            slot.setSpecificArtwork(true);
            slot.setArtwork(scenario.artwork() == Artwork.SPECIFIC_NOT_OWNED ? 2 : 1);
        }
        if (scenario.conditionRequired()) {
            slot.setCondition(CardCondition.NEAR_MINT);
        }
        slot.setDontRemove(scenario.dontRemove());
        return slot;
    }

    private static CardElement ownedCopy(Scenario scenario, int position) {
        CardElement copy = copyOfCard("1000", "art1");
        OwnedQuality quality = scenario.ownedQuality();
        if (quality == OwnedQuality.GOOD_ENOUGH || (quality == OwnedQuality.MIXED && position % 2 == 1)) {
            copy.setCondition(CardCondition.MINT);
        } else if (quality != OwnedQuality.UNSET) {
            copy.setCondition(CardCondition.PLAYED);
        }
        return copy;
    }

    private static List<CardElement> section(Deck deck, String section) {
        return switch (section) {
            case "extra" -> deck.getExtraDeck();
            case "side" -> deck.getSideDeck();
            default -> deck.getMainDeck();
        };
    }

    private static Deck deckNamed(String name) {
        Deck deck = new Deck();
        deck.setName(name);
        return deck;
    }

    private static World build(Scenario scenario, Container container) {
        World world = new World(scenario.categoryNamedAfterDeck() ? "Target" : "Binder");
        if (scenario.competitor() == Competitor.COLLECTION) {
            ThemeCollection other = new ThemeCollection();
            other.setName("Other");
            other.getCardsList().add(wantedSlot(scenario));
            world.wanted.addCollection(other);
        }
        if (container == Container.STANDALONE_DECK) {
            world.deck = deckNamed("Target");
            world.wanted.addDeck(world.deck);
        } else {
            world.collection = new ThemeCollection();
            world.collection.setName(container.isDeck() ? "Holder" : "Target");
            world.collection.setGlobal(container == Container.GLOBAL_CARDS || container == Container.GLOBAL_DECK);
            if (container.isDeck()) {
                world.deck = deckNamed("Target");
                world.collection.addDeck(world.deck);
                if (container == Container.LINKED_DECK_GROUP) {
                    Deck sibling = deckNamed("Sibling");
                    section(sibling, scenario.section()).add(wantedSlot(scenario));
                    world.collection.addDeckToExistingUnit(sibling, 0);
                }
            }
            world.wanted.addCollection(world.collection);
        }
        if (scenario.competitor() == Competitor.STANDALONE_DECK) {
            Deck other = deckNamed("Rival");
            other.getMainDeck().add(wantedSlot(scenario));
            world.wanted.addDeck(other);
        }
        world.target = world.deck != null ? section(world.deck, scenario.section()) : world.collection.getCardsList();
        world.target.add(wantedSlot(scenario));
        world.target.add(copyOfCard("2000", "other"));
        world.target.add(wantedSlot(scenario));
        int supply = switch (scenario.supply()) {
            case NONE -> 0;
            case ONE_SHORT -> 1;
            case EXACT -> 2;
            case SURPLUS -> 3;
        };
        for (int i = 0; i < supply; i++) {
            world.category.getCardList().add(ownedCopy(scenario, i));
        }
        return world;
    }

    private static void recompute(World world) {
        OuicheList.setMyCardsCollection(world.owned);
        OuicheList.setDetailedOuicheList(OuicheList.createDetailedOuicheList(world.owned, world.wanted));
        OuicheList.startTracking(world.owned, world.wanted);
    }

    /**
     * Edits the source model, then calls the same OuicheList entry point as the application, when there is one.
     */
    private static void apply(Operation operation, World world, Scenario scenario) {
        List<CardElement> ownedCards = world.category.getCardList();
        String deckName = world.deck == null ? null : world.deck.getName();
        String collectionName = world.collection == null ? null : world.collection.getName();
        String section = world.deck == null ? null : scenario.section();
        switch (operation) {
            case OWNED_ADD -> {
                CardElement added = ownedCopy(scenario, ownedCards.size());
                ownedCards.add(added);
                OuicheList.onOwnedCardAdded(added);
            }
            case OWNED_REMOVE -> {
                if (!ownedCards.isEmpty()) {
                    OuicheList.onOwnedCardRemoved(ownedCards.remove(0));
                }
            }
            case OWNED_CONDITION_EDIT -> {
                if (!ownedCards.isEmpty()) {
                    CardElement edited = ownedCards.get(0);
                    edited.setCondition(edited.getCondition() == CardCondition.PLAYED
                            ? CardCondition.MINT : CardCondition.PLAYED);
                    OuicheList.requestSynchronisation();
                }
            }
            case WANTED_ADD_AT_END, WANTED_ADD_AT_FRONT -> {
                int index = operation == Operation.WANTED_ADD_AT_FRONT ? 0 : world.target.size();
                CardElement added = wantedSlot(scenario);
                world.target.add(index, added);
                OuicheList.onDeckCardAdded(added, deckName, section, collectionName, index);
            }
            case WANTED_REMOVE -> {
                CardElement removed = world.target.remove(0);
                OuicheList.onDeckCardRemoved(removed, deckName, section, collectionName, 0);
            }
            case WANTED_REORDER -> {
                CardElement moved = world.target.remove(0);
                world.target.add(moved);
                OuicheList.onDeckCardMoved(moved, deckName, section, collectionName, world.target.size() - 1, 0);
            }
            case WANTED_CONDITION_EDIT -> {
                CardElement edited = world.target.get(0);
                edited.setCondition(edited.getCondition() == null ? CardCondition.NEAR_MINT : null);
                OuicheList.requestSynchronisation();
            }
            case DECK_DELETE -> {
                if (world.collection == null) {
                    world.wanted.getDecks().remove(world.deck);
                } else {
                    world.collection.getLinkedDecks().forEach(unit -> unit.remove(world.deck));
                    world.collection.getLinkedDecks().removeIf(List::isEmpty);
                }
                OuicheList.requestSynchronisation();
            }
            case WANTED_ARTWORK_EDIT -> {
                CardElement edited = world.target.get(0);
                boolean specific = !Boolean.TRUE.equals(edited.getSpecificArtwork());
                edited.setSpecificArtwork(specific);
                edited.setArtwork(specific ? 1 : 0);
                OuicheList.requestSynchronisation();
            }
            case WANTED_DONT_REMOVE_TOGGLE -> {
                CardElement edited = world.target.get(0);
                edited.setDontRemove(!Boolean.TRUE.equals(edited.getDontRemove()));
                OuicheList.requestSynchronisation();
            }
            case WANTED_MOVE_TO_OTHER_DECK -> {
                Deck other = deckNamed("Elsewhere");
                world.wanted.addDeck(other);
                other.getMainDeck().add(world.target.remove(0));
                OuicheList.requestSynchronisation();
            }
            case CONTAINER_ADD -> {
                ThemeCollection added = new ThemeCollection();
                added.setName("Added");
                added.getCardsList().add(wantedSlot(scenario));
                world.wanted.getCollections().add(0, added);
                OuicheList.requestSynchronisation();
            }
            case CONTAINER_RENAME -> {
                if (world.deck != null) {
                    world.deck.setName("Renamed");
                } else {
                    world.collection.setName("Renamed");
                }
                OuicheList.requestSynchronisation();
            }
            case OWNED_LOAD_AGAIN -> {
                OwnedCardsCollection reloaded = new OwnedCardsCollection();
                Box box = new Box("Box");
                CardsGroup group = new CardsGroup("Binder");
                if (!ownedCards.isEmpty()) {
                    group.getCardList().addAll(ownedCards.subList(1, ownedCards.size()));
                }
                group.getCardList().add(ownedCopy(scenario, 1));
                box.getContent().add(group);
                reloaded.getOwnedCollection().add(box);
                world.owned = reloaded;
                OuicheList.setMyCardsCollection(reloaded);
                OuicheList.requestSynchronisation();
            }
        }
    }

    /**
     * Everything the OuicheList says: each slot in order with its status, then the available cards.
     */
    private static String snapshot() {
        StringBuilder text = new StringBuilder();
        DecksAndCollectionsList list = OuicheList.getDetailedOuicheList();
        for (ThemeCollection collection : list.getCollections()) {
            text.append('[').append(collection.getName()).append(' ');
            for (List<Deck> unit : collection.getLinkedDecks()) {
                unit.forEach(deck -> appendDeck(text, deck));
            }
            appendSlots(text, collection.getCardsList());
            text.append(']');
        }
        list.getDecks().forEach(deck -> appendDeck(text, deck));
        List<String> available = new ArrayList<>();
        for (CardElement card : OuicheList.getUnusedCards()) {
            available.add(card.getCard().getImagePath() + '/' + card.getCondition());
        }
        Collections.sort(available);
        return text.append(" available=").append(available).toString();
    }

    private static void appendDeck(StringBuilder text, Deck deck) {
        text.append('{').append(deck.getName()).append(' ');
        appendSlots(text, deck.getMainDeck());
        text.append('|');
        appendSlots(text, deck.getExtraDeck());
        text.append('|');
        appendSlots(text, deck.getSideDeck());
        text.append('}');
    }

    private static void appendSlots(StringBuilder text, List<CardElement> slots) {
        for (CardElement slot : slots) {
            text.append(slot.getCard().getImagePath()).append(':').append(slot.getOwnershipStatus());
            if (slot.getCondition() != null) {
                text.append('/').append(slot.getCondition());
            }
            text.append(' ');
        }
    }

    /**
     * Where each wanted card sits, which is what an edit made on the OuicheList tab relies on to find the real
     * card. Global Collections come last in the OuicheList.
     */
    private static String shape(DecksAndCollectionsList list) {
        StringBuilder text = new StringBuilder();
        for (boolean global : new boolean[]{false, true}) {
            for (ThemeCollection collection : list.getCollections()) {
                if (collection.isGlobal() != global) {
                    continue;
                }
                text.append('[').append(collection.getName()).append(' ');
                collection.getLinkedDecks().forEach(unit -> unit.forEach(deck -> appendShape(text, deck)));
                collection.getCardsList().forEach(slot -> text.append(slot.getCard().getKonamiId()).append(' '));
                text.append(']');
            }
        }
        list.getDecks().forEach(deck -> appendShape(text, deck));
        return text.toString();
    }

    private static void appendShape(StringBuilder text, Deck deck) {
        text.append('{').append(deck.getName()).append(' ');
        for (List<CardElement> cards : List.of(deck.getMainDeck(), deck.getExtraDeck(), deck.getSideDeck())) {
            cards.forEach(slot -> text.append(slot.getCard().getKonamiId()).append(' '));
            text.append('|');
        }
        text.append('}');
    }

    @BeforeEach
    void runSynchronisationsAtOnce() {
        OuicheList.setSynchronisationScheduler(null);
    }

    @AfterEach
    void resetStaticState() {
        OuicheList.setDetailedOuicheList(null);
        OuicheList.setUnusedCards(null);
        OuicheList.setMyCardsCollection(null);
        OuicheList.stopTracking();
    }

    @ParameterizedTest(name = "{0} on {1}")
    @MethodSource("operationsAndContainers")
    void incrementalUpdateEqualsFullRecompute(Operation operation, Container container) {
        for (Scenario scenario : scenarios(operation, container)) {
            World world = build(scenario, container);
            recompute(world);
            apply(operation, world, scenario);
            String incremental = snapshot();
            assertEquals(shape(world.wanted), shape(OuicheList.getDetailedOuicheList()),
                    () -> "The list does not mirror the Decks and Collections: " + scenario);
            recompute(world);
            assertEquals(snapshot(), incremental, () -> operation + " " + container + " " + scenario);
        }
    }

    private enum Operation {
        OWNED_ADD, OWNED_REMOVE, OWNED_CONDITION_EDIT,
        WANTED_ADD_AT_END, WANTED_ADD_AT_FRONT, WANTED_REMOVE, WANTED_REORDER, WANTED_CONDITION_EDIT,
        WANTED_ARTWORK_EDIT, WANTED_DONT_REMOVE_TOGGLE, WANTED_MOVE_TO_OTHER_DECK, CONTAINER_ADD, CONTAINER_RENAME,
        OWNED_LOAD_AGAIN, DECK_DELETE
    }

    private enum Container {
        COLLECTION_CARDS, LINKED_DECK, LINKED_DECK_GROUP, STANDALONE_DECK, GLOBAL_CARDS, GLOBAL_DECK;

        boolean isDeck() {
            return this != COLLECTION_CARDS && this != GLOBAL_CARDS;
        }
    }

    private enum Competitor {NONE, STANDALONE_DECK, COLLECTION}

    private enum Supply {NONE, ONE_SHORT, EXACT, SURPLUS}

    private enum OwnedQuality {UNSET, GOOD_ENOUGH, TOO_WORN, MIXED}

    private enum Artwork {ANY, SPECIFIC_OWNED, SPECIFIC_NOT_OWNED}

    private record Scenario(String section, Competitor competitor, Supply supply, boolean conditionRequired,
                            OwnedQuality ownedQuality, boolean dontRemove, Artwork artwork,
                            boolean categoryNamedAfterDeck) {
    }

    /**
     * The source model and the places the operations act on.
     */
    private static final class World {
        OwnedCardsCollection owned = new OwnedCardsCollection();
        final DecksAndCollectionsList wanted = new DecksAndCollectionsList();
        final CardsGroup category;
        List<CardElement> target;
        ThemeCollection collection;
        Deck deck;

        World(String categoryName) {
            Box box = new Box("Box");
            category = new CardsGroup(categoryName);
            box.getContent().add(category);
            owned.getOwnedCollection().add(box);
        }
    }
}
