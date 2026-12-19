package Model.Database;

import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Konami IDs the remote database answered "not found" for. An answer is valid while the ygoprodeck
 * {@code database_version} is the one it was recorded under: a new version allows one more try, a manifest naming the ID
 * clears it, and there is no timer. File form: {@code {"9248": "148.34"}}; an old entry (a timestamp) is not an answer.
 */
final class NotFoundAnswers {

    private static final Logger logger = LoggerFactory.getLogger(NotFoundAnswers.class);

    private final Path file;
    private final Supplier<String> currentVersion;
    private JSONObject content;

    NotFoundAnswers(Path file, Supplier<String> currentVersion) {
        this.file = file;
        this.currentVersion = currentVersion;
    }

    synchronized boolean isKnownNotFound(int konamiId) {
        String version = currentVersion.get();
        if (version == null) {
            return false;
        }
        Object recorded = load().opt(String.valueOf(konamiId));
        return version.equals(recorded);
    }

    synchronized void markAsNotFound(int konamiId) {
        String version = currentVersion.get();
        if (version == null) {
            return;
        }
        load().put(String.valueOf(konamiId), version);
        save();
    }

    synchronized void clear(Set<Integer> konamiIds) {
        boolean changed = false;
        for (Integer konamiId : konamiIds) {
            changed |= load().remove(String.valueOf(konamiId)) != null;
        }
        if (changed) {
            save();
        }
    }

    synchronized void clearAll() {
        content = new JSONObject();
        save();
    }

    synchronized int size() {
        return load().length();
    }

    private JSONObject load() {
        if (content == null) {
            content = new JSONObject();
            if (Files.exists(file)) {
                try {
                    content = new JSONObject(Files.readString(file, StandardCharsets.UTF_8));
                } catch (Exception exception) {
                    logger.warn("Could not read the not-found answers: {}", exception.getMessage());
                }
            }
        }
        return content;
    }

    private void save() {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, content.toString(2), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            logger.warn("Could not save the not-found answers: {}", exception.getMessage());
        }
    }
}
