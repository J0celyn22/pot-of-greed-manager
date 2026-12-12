package Controller;

import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Warns before the OuicheList is saved while My Collection or the Decks and Collections have unsaved changes
 * ({@code ouichelist.md}, point 4, {@code [S4-80]}). The saved OuicheList would describe those changes but be newer
 * than the files on disk, so the next launch would trust a list that does not match them.
 *
 * <p>The closing dialog and Ctrl+S "save all" save the OuicheList after the others, so they find nothing unsaved
 * and show no warning.</p>
 */
public final class OuicheListSaveGuard {

    private static final Logger logger = LoggerFactory.getLogger(OuicheListSaveGuard.class);

    private static Predicate<List<String>> confirmation = OuicheListSaveGuard::askUser;

    private OuicheListSaveGuard() {
        /* static utility */
    }

    /**
     * @return the names of the tabs whose files have unsaved changes: {@code My Collection} and / or
     * {@code Decks and Collections}; empty when everything is saved
     */
    static List<String> unsavedSources() {
        List<String> names = new ArrayList<>();
        if (CollectionStateTracker.isMyCollectionDirty()) {
            names.add("My Collection");
        }
        if (CollectionStateTracker.isAnyDeckOrCollectionDirty()) {
            names.add("Decks and Collections");
        }
        return names;
    }

    /**
     * Tells whether the OuicheList may be saved now: yes when nothing it depends on is unsaved, otherwise
     * only if the user confirms the warning.
     *
     * @return {@code true} to save, {@code false} to leave the OuicheList unsaved
     */
    public static boolean confirmSave() {
        List<String> unsaved = unsavedSources();
        if (unsaved.isEmpty()) {
            return true;
        }
        boolean confirmed = confirmation.test(unsaved);
        if (!confirmed) {
            logger.info("OuicheList not saved: {} unsaved and the user cancelled", unsaved);
        }
        return confirmed;
    }

    /**
     * Replaces the question put to the user (tests only).
     */
    static void setConfirmation(Predicate<List<String>> replacement) {
        confirmation = replacement != null ? replacement : OuicheListSaveGuard::askUser;
    }

    private static boolean askUser(List<String> unsaved) {
        ButtonType saveAnyway = new ButtonType("Save anyway", javafx.scene.control.ButtonBar.ButtonData.OK_DONE);
        ButtonType cancel = new ButtonType("Cancel", javafx.scene.control.ButtonBar.ButtonData.CANCEL_CLOSE);
        Alert alert = new Alert(Alert.AlertType.WARNING,
                String.join(" and ", unsaved) + (unsaved.size() > 1 ? " have" : " has")
                        + " unsaved changes.\n\nThe saved OuicheList will describe these changes, but the files on"
                        + " disk will not. At the next launch the saved OuicheList will be used and will not match"
                        + " them.\n\nSave the OuicheList anyway?",
                saveAnyway, cancel);
        alert.setTitle("Unsaved changes");
        alert.setHeaderText("Some files are not saved");
        Optional<ButtonType> answer = alert.showAndWait();
        return answer.isPresent() && answer.get() == saveAnyway;
    }
}
