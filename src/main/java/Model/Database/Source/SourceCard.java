package Model.Database.Source;

import java.util.List;
import java.util.Map;

/**
 * One card of {@code cardinfo.json}.
 *
 * @param passcode    the {@code id} of the card (its main pass code), without leading zeros
 * @param name        the English name
 * @param imageIds    the {@code id} of each entry of {@code card_images}, in file order (artwork N is {@code imageIds[N - 1]})
 * @param imageUrls   the {@code image_url} of each entry of {@code card_images}, same order and size as {@code imageIds}
 * @param setCodes    the distinct {@code set_code} of {@code card_sets}
 * @param konamiId    {@code misc_info[0].konami_id} when the file was asked with {@code misc=yes}, otherwise {@code null}
 * @param rarityCodes the distinct {@code set_rarity_code} of {@code card_sets}
 * @param facts       every other scalar worth keeping, see {@link CardInfoReader}
 */
public record SourceCard(String passcode, String name, List<String> imageIds, List<String> imageUrls,
                         List<String> setCodes, Integer konamiId, List<String> rarityCodes,
                         Map<String, String> facts) {
}
