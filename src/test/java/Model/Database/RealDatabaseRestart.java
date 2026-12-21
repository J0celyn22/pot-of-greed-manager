package Model.Database;

import Model.Database.Source.CardInfoResult;
import Model.Database.Source.PrintCodeLookup;
import Model.Database.Source.SourceCard;
import Model.Database.Store.CardStore;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Plays the start of the application twice on one store file ({@code card-database.md} section 11, "Start"): the first
 * start builds the index from the card file and the name indexes and saves it; the second start opens the file again, as
 * {@link CardStores} does when the application is launched, and must read the index from the store without parsing the
 * card file or a name index. The Konami IDs that no card reaches are not asked of the network: the resolver only counts them.
 */
final class RealDatabaseRestart {

    private RealDatabaseRestart() {
    }

    static Result run(Path storeFile, CardInfoResult cardInfo, Map<String, Map<String, List<Integer>>> nameIndexes,
                      PrintCodeLookup printCodes, String signature) {
        AtomicInteger unresolved = new AtomicInteger();
        CardStore firstStart = CardStores.open(storeFile);
        long begin = System.nanoTime();
        CardIndexSync.Prepared built = CardIndexSync.prepare(firstStart, () -> cardInfo, () -> nameIndexes, () -> signature,
                printCodes, (konamiId, target) -> unresolved.incrementAndGet());
        long buildMillis = (System.nanoTime() - begin) / 1_000_000;

        CardStore secondStart = CardStores.open(storeFile);
        begin = System.nanoTime();
        CardIndexSync.Prepared reloaded = readWithoutParsing(secondStart, signature, printCodes);
        long reloadMillis = (System.nanoTime() - begin) / 1_000_000;
        return new Result(built, reloaded, unresolved.get(), differences(built, reloaded, secondStart, signature),
                buildMillis, reloadMillis);
    }

    /**
     * Prepares the index of a store whose signature is {@code signature}; fails the test when the card file or a name index
     * would have to be read.
     */
    static CardIndexSync.Prepared readWithoutParsing(CardStore store, String signature, PrintCodeLookup printCodes) {
        return CardIndexSync.prepare(store, () -> {
            throw new AssertionError("the card file was parsed although the stored index is current");
        }, () -> {
            throw new AssertionError("a name index was parsed although the stored index is current");
        }, () -> signature, printCodes, (konamiId, target) -> {
            throw new AssertionError("the network was asked for Konami ID " + konamiId + " when the index was read");
        });
    }

    private static List<String> differences(CardIndexSync.Prepared built, CardIndexSync.Prepared reloaded, CardStore store,
                                            String signature) {
        List<String> problems = new ArrayList<>();
        if (!signature.equals(store.meta(CardIndexSync.SIGNATURE_KEY))) {
            problems.add("the signature of the held files was not saved with the index");
        }
        if (built.cards().size() != reloaded.cards().size()) {
            problems.add("cards: " + built.cards().size() + " built, " + reloaded.cards().size() + " read from the store");
        }
        Map<String, SourceCard> reloadedByPasscode = new HashMap<>();
        for (SourceCard card : reloaded.cards()) {
            reloadedByPasscode.put(card.passcode(), card);
        }
        int cardProblems = 0;
        for (SourceCard card : built.cards()) {
            SourceCard other = reloadedByPasscode.get(card.passcode());
            String problem = other == null ? "missing from the store" : differenceOf(card, other);
            if (problem != null) {
                cardProblems++;
                if (cardProblems <= 20) {
                    problems.add("card " + card.passcode() + ": " + problem);
                }
            }
        }
        if (cardProblems > 20) {
            problems.add((cardProblems - 20) + " more card(s) differ");
        }
        compareMap(problems, "passCodeToKonamiId", built.maps().passCodeToKonamiId(), reloaded.maps().passCodeToKonamiId());
        compareMap(problems, "konamiIdToPassCode", built.maps().konamiIdToPassCode(), reloaded.maps().konamiIdToPassCode());
        compareMap(problems, "passCodeToOtherPassCodes", built.maps().passCodeToOtherPassCodes(),
                reloaded.maps().passCodeToOtherPassCodes());
        compareMap(problems, "konamiIdToOtherKonamiIds", built.maps().konamiIdToOtherKonamiIds(),
                reloaded.maps().konamiIdToOtherKonamiIds());
        compareMap(problems, "konamiIdToArchetype", built.maps().konamiIdToArchetype(), reloaded.maps().konamiIdToArchetype());
        List<Integer> builtOrder = new ArrayList<>(built.maps().cardPasscodesList());
        List<Integer> reloadedOrder = new ArrayList<>(reloaded.maps().cardPasscodesList());
        builtOrder.sort(null);
        reloadedOrder.sort(null);
        if (!builtOrder.equals(reloadedOrder)) {
            problems.add("cardPasscodesList does not hold the same pass codes (" + builtOrder.size() + " built, "
                    + reloadedOrder.size() + " read from the store)");
        }
        return problems;
    }

    private static String differenceOf(SourceCard card, SourceCard other) {
        if (!card.imageIds().equals(other.imageIds())) {
            return "artworks " + card.imageIds() + " became " + other.imageIds();
        }
        if (!card.setCodes().stream().sorted().toList().equals(other.setCodes().stream().sorted().toList())) {
            return "set codes differ";
        }
        if (!card.rarityCodes().stream().sorted().toList().equals(other.rarityCodes().stream().sorted().toList())) {
            return "rarity codes differ";
        }
        if (!java.util.Objects.equals(card.konamiId(), other.konamiId())) {
            return "konami_id " + card.konamiId() + " became " + other.konamiId();
        }
        if (!card.facts().equals(other.facts())) {
            return "facts differ";
        }
        if (!card.name().equals(other.name())) {
            return "English name " + card.name() + " became " + other.name();
        }
        return null;
    }

    private static void compareMap(List<String> problems, String name, Map<?, ?> built, Map<?, ?> reloaded) {
        if (!built.equals(reloaded)) {
            int differing = 0;
            for (Map.Entry<?, ?> entry : built.entrySet()) {
                if (!java.util.Objects.equals(entry.getValue(), reloaded.get(entry.getKey()))) {
                    differing++;
                }
            }
            problems.add(name + ": " + built.size() + " entries built, " + reloaded.size() + " read from the store, "
                    + differing + " built entries differ or are absent");
        }
    }

    /**
     * @param built         the state of the first start
     * @param reloaded      the state of the second start, read from the store
     * @param unresolvedIds the Konami IDs that no card reaches, as the first start would have asked the network
     * @param problems      what differs between the two states; empty when the store gives back what was built
     * @param buildMillis   time of the first start (join and save)
     * @param reloadMillis  time of the second start (read from the store)
     */
    record Result(CardIndexSync.Prepared built, CardIndexSync.Prepared reloaded, int unresolvedIds,
                  List<String> problems,
                  long buildMillis, long reloadMillis) {
    }
}
