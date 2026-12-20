package Model.Database.Source;

import java.util.*;

/**
 * ygoprodeck answers a request with {@code format=genesys} (or {@code genesys ocg}) with the cards of that format and
 * adds the points to {@code misc_info} ({@code genesys_points}, {@code genesys_ocg_points}). A second {@code format}
 * replaces the first, so each format is a separate request ({@code cardinfo.php?misc=yes&format=genesys}). The base
 * file stays the reference for everything; an overlay only adds facts ({@code desktop_database_changes.md} B7).
 */
public final class CardInfoOverlay {

    /**
     * Facts that belong to the base file: an overlay is asked at another time and must not add a second price or rarity list.
     */
    private static final java.util.Set<String> BASE_ONLY_FACTS = java.util.Set.of("price_cardmarket", "rarity_codes");

    private CardInfoOverlay() {
    }

    /**
     * For every card of the overlay: {@code overlay.<format> = true}; each fact the base does not have is added under its
     * own key (the Genesys points have keys of their own, so they stay {@code misc_info.genesys_points}); a fact the base
     * has with another value is added as {@code <format>.<key>} so that neither is lost. Cards of the overlay that the
     * base does not know are counted in {@code unknown} (not added). {@code format} is {@code genesys} or
     * {@code genesys_ocg}. The base is not modified.
     */
    public static OverlayResult merge(CardInfoResult base, CardInfoResult overlay, String format) {
        Map<String, SourceCard> overlayByPasscode = new HashMap<>();
        for (SourceCard card : overlay.cards()) {
            overlayByPasscode.put(card.passcode(), card);
        }
        List<SourceCard> merged = new ArrayList<>(base.cards().size());
        int matched = 0;
        for (SourceCard card : base.cards()) {
            SourceCard extra = overlayByPasscode.remove(card.passcode());
            if (extra == null) {
                merged.add(card);
                continue;
            }
            matched++;
            Map<String, String> facts = new LinkedHashMap<>(card.facts());
            facts.put("overlay." + format, "true");
            for (Map.Entry<String, String> entry : extra.facts().entrySet()) {
                if (BASE_ONLY_FACTS.contains(entry.getKey())) {
                    continue;
                }
                String existing = card.facts().get(entry.getKey());
                if (existing == null) {
                    facts.put(entry.getKey(), entry.getValue());
                } else if (!existing.equals(entry.getValue())) {
                    facts.put(format + "." + entry.getKey(), entry.getValue());
                }
            }
            merged.add(new SourceCard(card.passcode(), card.name(), card.imageIds(), card.imageUrls(), card.setCodes(),
                    card.konamiId(), card.rarityCodes(), facts));
        }
        return new OverlayResult(new CardInfoResult(merged, base.skipped()), matched, overlayByPasscode.size());
    }
}
