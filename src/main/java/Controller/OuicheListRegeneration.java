package Controller;

import Model.CardsLists.OuicheList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Full regeneration of the OuicheList after a structural change of the Decks and Collections (a Collection made Global
 * or regular, the folder reloaded from disk). Nothing is done while the OuicheList has not been generated yet: the
 * tab generates it on its first visit.
 */
final class OuicheListRegeneration {

    private static final Logger logger = LoggerFactory.getLogger(OuicheListRegeneration.class);

    private OuicheListRegeneration() {
    }

    /**
     * Regenerates the OuicheList in full when it has already been generated, then refreshes its view.
     *
     * @param reason what changed, for the log
     */
    static void regenerateIfGenerated(String reason) {
        if (!OuicheList.isGenerated()) {
            return;
        }
        try {
            OuicheList.setDetailedOuicheList(OuicheList.createDetailedOuicheList(
                    OuicheList.getMyCardsCollection(), CollectionStateTracker.getDecksList()));
            OuicheList.startTracking(OuicheList.getMyCardsCollection(), CollectionStateTracker.getDecksList());
            CollectionStateTracker.markOuicheListDirty();
            UserInterfaceFunctions.triggerTabDirtyIndicatorUpdate();
            UserInterfaceFunctions.refreshOuicheListView();
        } catch (Exception exception) {
            logger.error("{}: the OuicheList could not be regenerated", reason, exception);
        }
    }
}
