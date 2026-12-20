package Model.Database.Source;

import java.io.IOException;

/**
 * Raised when a JSON text is damaged, truncated or not what the reader expected.
 */
public class JsonFormatException extends IOException {

    public JsonFormatException(String message) {
        super(message);
    }
}
