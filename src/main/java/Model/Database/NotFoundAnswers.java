package Model.Database;

import Model.Database.Store.CardStore;
import Model.Database.Store.StoreException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * "Not found" answers for Konami IDs ({@code desktop_database_changes.md} A6, {@code card-database.md} section 3): an
 * answer holds while the ygoprodeck {@code database_version} is the one it was recorded under; a new version allows one
 * more try; a manifest naming the Konami ID clears it; no timer. The answers live in the {@code fetch_log} table of the
 * card store (key = the Konami ID as text, epoch = the {@code database_version}).
 */
final class NotFoundAnswers {

    private static final Logger logger = LoggerFactory.getLogger(NotFoundAnswers.class);

    private final Supplier<CardStore> stores;
    private final Supplier<String> currentVersion;

    NotFoundAnswers(Supplier<CardStore> stores, Supplier<String> currentVersion) {
        this.stores = stores;
        this.currentVersion = currentVersion;
    }

    synchronized boolean isKnownNotFound(int konamiId) {
        String version = currentVersion.get();
        if (version == null) {
            return false;
        }
        return version.equals(stores.get().loadNegatives().get(String.valueOf(konamiId)));
    }

    synchronized void markAsNotFound(int konamiId) {
        String version = currentVersion.get();
        if (version == null) {
            return;
        }
        update(negatives -> negatives.put(String.valueOf(konamiId), version));
    }

    synchronized void clear(Set<Integer> konamiIds) {
        update(negatives -> {
            for (Integer konamiId : konamiIds) {
                negatives.remove(String.valueOf(konamiId));
            }
        });
    }

    synchronized void clearAll() {
        update(Map::clear);
    }

    synchronized int size() {
        return stores.get().loadNegatives().size();
    }

    private void update(java.util.function.Consumer<Map<String, String>> change) {
        try {
            CardStore store = stores.get();
            store.inTransaction(() -> {
                Map<String, String> negatives = new HashMap<>(store.loadNegatives());
                change.accept(negatives);
                store.saveNegatives(negatives);
                return null;
            });
        } catch (StoreException exception) {
            logger.warn("Could not save the not-found answers: {}", exception.getMessage());
        }
    }
}
