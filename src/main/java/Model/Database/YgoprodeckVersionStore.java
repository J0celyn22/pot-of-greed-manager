package Model.Database;

import Model.Database.Store.CardStore;
import Model.Database.Store.StoreException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.function.Supplier;

/**
 * The ygoprodeck version pair stored at the last download of each file, and the last version seen, kept in the
 * {@code meta} table of the card store ({@link StateKeys#VERSION_PREFIX}).
 */
final class YgoprodeckVersionStore {

    private static final Logger logger = LoggerFactory.getLogger(YgoprodeckVersionStore.class);
    private static final String LAST_SEEN_KEY = "_lastSeen";

    private final Supplier<CardStore> stores;

    YgoprodeckVersionStore(Supplier<CardStore> stores) {
        this.stores = stores;
    }

    YgoprodeckVersion recorded(String fileName) {
        return read(fileName);
    }

    YgoprodeckVersion lastSeen() {
        return read(LAST_SEEN_KEY);
    }

    void record(String fileName, YgoprodeckVersion version) {
        write(fileName, version);
    }

    void recordLastSeen(YgoprodeckVersion version) {
        write(LAST_SEEN_KEY, version);
    }

    private YgoprodeckVersion read(String key) {
        String[] parts = StateKeys.splitPair(stores.get().meta(StateKeys.VERSION_PREFIX + key));
        return parts == null ? null : new YgoprodeckVersion(parts[0], parts[1]);
    }

    private void write(String key, YgoprodeckVersion version) {
        try {
            stores.get().setMeta(StateKeys.VERSION_PREFIX + key,
                    StateKeys.pair(version.databaseVersion(), version.lastUpdate()));
        } catch (StoreException exception) {
            logger.warn("Could not save the ygoprodeck versions: {}", exception.getMessage());
        }
    }
}
