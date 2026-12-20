package Model.Database.Store;

import Model.Database.Source.BuiltCard;
import Model.Database.Source.SourceCard;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

/**
 * The rows of the derived index as plain data, shared by the in-memory and the SQL store, so that both rebuild the same
 * {@link StoredCardIndex} from the same rows.
 */
record IndexRows(List<String> languages, List<CardRow> cards, List<ArtworkRow> artworks, List<KonamiRow> konamis,
                 List<NameRow> names, List<SetRow> sets, List<FactRow> facts) {

    private static final Logger logger = LoggerFactory.getLogger(IndexRows.class);

    static IndexRows from(IndexInput input) {
        Map<String, SourceCard> sourceByPasscode = new HashMap<>();
        for (SourceCard card : input.sourceCards()) {
            sourceByPasscode.putIfAbsent(card.passcode(), card);
        }
        List<CardRow> cardRows = new ArrayList<>();
        List<ArtworkRow> artworkRows = new ArrayList<>();
        List<KonamiRow> konamiRows = new ArrayList<>();
        List<NameRow> nameRows = new ArrayList<>();
        List<SetRow> setRows = new ArrayList<>();
        List<FactRow> factRows = new ArrayList<>();
        for (BuiltCard card : input.result().cards()) {
            SourceCard source = sourceByPasscode.get(card.passcode());
            Long passcode = toLong(card.passcode());
            if (source == null || passcode == null) {
                logger.warn("Card {} is not stored: it has no usable pass code or no entry in the card file", card.passcode());
                continue;
            }
            Map<String, String> names = input.namesByPasscode().getOrDefault(card.passcode(), Map.of());
            String english = names.get("en");
            cardRows.add(new CardRow(passcode, english != null ? english : source.name(), JoinCodes.code(card.joinKind())));
            for (int position = 0; position < source.imageIds().size(); position++) {
                Long imageId = toLong(source.imageIds().get(position));
                if (imageId != null) {
                    artworkRows.add(new ArtworkRow(imageId, passcode, position + 1));
                }
            }
            for (int position = 0; position < card.konamiIds().size(); position++) {
                konamiRows.add(new KonamiRow(card.konamiIds().get(position), passcode, position));
            }
            for (Map.Entry<String, String> name : names.entrySet()) {
                nameRows.add(new NameRow(passcode, name.getKey(), name.getValue()));
            }
            for (String setCode : source.setCodes()) {
                setRows.add(new SetRow(passcode, setCode));
            }
            for (Map.Entry<String, String> fact : source.facts().entrySet()) {
                factRows.add(new FactRow(passcode, fact.getKey(), fact.getValue()));
            }
        }
        return new IndexRows(input.languages(), cardRows, artworkRows, konamiRows, nameRows, setRows, factRows);
    }

    private static Long toLong(String text) {
        try {
            return Long.valueOf(text.trim());
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    /**
     * Rebuilds the in-memory index from the rows (the same code serves SQLite and the in-memory store).
     */
    StoredCardIndex toIndex() {
        Map<Long, List<ArtworkRow>> artworksByPasscode = new HashMap<>();
        for (ArtworkRow row : artworks) {
            artworksByPasscode.computeIfAbsent(row.passcode(), key -> new ArrayList<>()).add(row);
        }
        Map<Long, List<KonamiRow>> konamisByPasscode = new HashMap<>();
        for (KonamiRow row : konamis) {
            konamisByPasscode.computeIfAbsent(row.passcode(), key -> new ArrayList<>()).add(row);
        }
        Map<Long, Map<String, String>> namesByPasscode = new HashMap<>();
        for (NameRow row : names) {
            namesByPasscode.computeIfAbsent(row.passcode(), key -> new LinkedHashMap<>()).put(row.language(), row.name());
        }
        Map<Long, List<String>> setsByPasscode = new HashMap<>();
        for (SetRow row : sets) {
            setsByPasscode.computeIfAbsent(row.passcode(), key -> new ArrayList<>()).add(row.setCode());
        }
        Map<String, StoredCard> cardsByPasscode = new LinkedHashMap<>();
        Map<String, String> passcodeByImageId = new HashMap<>();
        Map<Integer, String> passcodeByKonamiId = new HashMap<>();
        for (CardRow row : cards) {
            String passcode = Long.toString(row.passcode());
            List<ArtworkRow> images = new ArrayList<>(artworksByPasscode.getOrDefault(row.passcode(), List.of()));
            images.sort(Comparator.comparingInt(ArtworkRow::number));
            List<KonamiRow> konami = new ArrayList<>(konamisByPasscode.getOrDefault(row.passcode(), List.of()));
            konami.sort(Comparator.comparingInt(KonamiRow::position));
            List<String> imageIds = new ArrayList<>();
            for (ArtworkRow image : images) {
                String imageId = Long.toString(image.imageId());
                imageIds.add(imageId);
                passcodeByImageId.putIfAbsent(imageId, passcode);
            }
            List<Integer> konamiIds = new ArrayList<>();
            for (KonamiRow konamiRow : konami) {
                konamiIds.add(konamiRow.konamiId());
                passcodeByKonamiId.put(konamiRow.konamiId(), passcode);
            }
            cardsByPasscode.put(passcode, new StoredCard(passcode,
                    namesByPasscode.getOrDefault(row.passcode(), Map.of()), imageIds, konamiIds,
                    JoinCodes.kind(row.joinKind()), setsByPasscode.getOrDefault(row.passcode(), List.of())));
        }
        return new StoredCardIndex(languages, cardsByPasscode, passcodeByKonamiId, passcodeByImageId);
    }

    record CardRow(long passcode, String nameEnglish, int joinKind) {
    }

    record ArtworkRow(long imageId, long passcode, int number) {
    }

    record KonamiRow(int konamiId, long passcode, int position) {
    }

    record NameRow(long passcode, String language, String name) {
    }

    record SetRow(long passcode, String setCode) {
    }

    record FactRow(long passcode, String key, String value) {
    }
}
