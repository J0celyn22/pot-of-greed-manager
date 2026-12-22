package View;

import Model.CardsLists.Card;
import Model.Database.CardDatabaseManager;
import Model.Database.DataBaseUpdate;
import Model.Database.Database;
import Model.Database.PrintCodeToKonamiId;
import javafx.scene.control.RadioButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.VBox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The cards that share a print code ({@code [S4-131]}), each with its image and name, one of which can be chosen.
 */
public class PrintCodeCandidateSelector extends VBox {

    private static final Logger logger = LoggerFactory.getLogger(PrintCodeCandidateSelector.class);
    private static final double THUMBNAIL_HEIGHT = 90;

    private final ToggleGroup choices = new ToggleGroup();

    public PrintCodeCandidateSelector(String printCode) {
        super(6);
        for (String konamiId : PrintCodeToKonamiId.candidatesOf(printCode)) {
            Card candidate = findCard(konamiId);
            if (candidate != null) {
                getChildren().add(buildChoice(candidate));
            }
        }
    }

    /**
     * @return the chosen card, or {@code null} while none is chosen
     */
    public Card getChosenCard() {
        return choices.getSelectedToggle() == null ? null : (Card) choices.getSelectedToggle().getUserData();
    }

    private Card findCard(String konamiId) {
        try {
            Integer passCode = CardDatabaseManager.getKonamiIdToPassCode().get(Integer.valueOf(konamiId));
            return passCode == null ? null : Database.getAllCardsList().get(passCode);
        } catch (Exception exception) {
            logger.warn("No card for Konami ID {}: {}", konamiId, exception.getMessage());
            return null;
        }
    }

    private RadioButton buildChoice(Card candidate) {
        RadioButton choice = new RadioButton(candidate.getName_EN());
        choice.setStyle("-fx-text-fill: white; -fx-font-size: 12;");
        choice.setToggleGroup(choices);
        choice.setUserData(candidate);
        String[] addresses = candidate.getImagePath() == null
                ? null : DataBaseUpdate.getAddresses(candidate.getImagePath() + ".jpg");
        if (addresses != null && addresses.length > 0) {
            ImageView thumbnail = new ImageView(new Image("file:" + addresses[0], 0, THUMBNAIL_HEIGHT, true, true));
            thumbnail.setFitHeight(THUMBNAIL_HEIGHT);
            thumbnail.setPreserveRatio(true);
            choice.setGraphic(thumbnail);
        }
        return choice;
    }
}
