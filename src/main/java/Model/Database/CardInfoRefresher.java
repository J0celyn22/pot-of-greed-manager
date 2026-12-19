package Model.Database;

import org.json.JSONArray;
import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Replaces the held {@code cardinfo.json} by a new download and makes the application use it at once
 * ({@code card-database.md}, section 3, "A new cardinfo is used at once", {@code [S4-93]}).
 *
 * <p>The sequence is: download to a temporary file next to the held one; parse it completely (a damaged, empty,
 * truncated or HTML answer is refused); let the {@link Builder} build the new in-memory state without publishing it;
 * replace the held file in one atomic move (the old file disappears with it); publish the new state in one step.
 * Anything that fails before the replace leaves the held file and the running state untouched, and the temporary
 * file is always deleted.</p>
 */
public final class CardInfoRefresher {

    private static final Logger logger = LoggerFactory.getLogger(CardInfoRefresher.class);
    private static final int DEFAULT_CONNECT_TIMEOUT_MILLISECONDS = 15_000;
    private static final int DEFAULT_READ_TIMEOUT_MILLISECONDS = 120_000;
    private final String remoteUrl;
    private final Path localFile;
    private final Builder builder;
    private final int readTimeoutMilliseconds;
    public CardInfoRefresher(String remoteUrl, Path localFile, Builder builder) {
        this(remoteUrl, localFile, builder, DEFAULT_READ_TIMEOUT_MILLISECONDS);
    }
    CardInfoRefresher(String remoteUrl, Path localFile, Builder builder, int readTimeoutMilliseconds) {
        this.remoteUrl = remoteUrl;
        this.localFile = localFile;
        this.builder = builder;
        this.readTimeoutMilliseconds = readTimeoutMilliseconds;
    }

    private static JSONObject parseCompletely(Path file) throws IOException {
        String text = Files.readString(file, StandardCharsets.UTF_8);
        JSONObject parsed = new JSONObject(text);
        JSONArray data = parsed.optJSONArray("data");
        if (data == null || data.isEmpty()) {
            throw new IOException("The card file has no card");
        }
        return parsed;
    }

    /**
     * Runs one refresh. Never throws: a failure is logged and gives {@link Outcome#KEPT}.
     */
    public Outcome refresh() {
        Path temporary = localFile.resolveSibling(localFile.getFileName() + ".download");
        try {
            Files.createDirectories(localFile.toAbsolutePath().getParent());
            download(temporary);
            JSONObject parsed = parseCompletely(temporary);
            Runnable publisher = builder.prepare(parsed);
            replaceHeldFile(temporary);
            publisher.run();
            logger.info("Card data refreshed from {}", remoteUrl);
            return Outcome.REFRESHED;
        } catch (Exception exception) {
            logger.warn("Card data not refreshed, keeping the held file: {}", exception.toString());
            return Outcome.KEPT;
        } finally {
            try {
                Files.deleteIfExists(temporary);
            } catch (IOException exception) {
                logger.warn("Could not delete {}: {}", temporary, exception.getMessage());
            }
        }
    }

    private void download(Path target) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(remoteUrl).openConnection();
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(DEFAULT_CONNECT_TIMEOUT_MILLISECONDS);
        connection.setReadTimeout(readTimeoutMilliseconds);
        try {
            int status = connection.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) {
                throw new IOException("HTTP " + status + " for " + remoteUrl);
            }
            long announced = connection.getContentLengthLong();
            long written;
            try (InputStream input = connection.getInputStream()) {
                written = Files.copy(input, target, StandardCopyOption.REPLACE_EXISTING);
            }
            if (announced >= 0 && written != announced) {
                throw new IOException("Truncated download: " + written + " of " + announced + " bytes");
            }
        } finally {
            connection.disconnect();
        }
    }

    private void replaceHeldFile(Path downloaded) throws IOException {
        try {
            Files.move(downloaded, localFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException exception) {
            Files.move(downloaded, localFile, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /**
     * What a refresh did.
     */
    public enum Outcome {
        /**
         * The new file is in place and the new state is published.
         */
        REFRESHED,
        /**
         * Nothing changed: the held file and the running state are as before.
         */
        KEPT
    }

    /**
     * Builds the in-memory state from a fully parsed card file, without publishing it.
     */
    public interface Builder {
        /**
         * @param cardInfo the parsed content of the new file
         * @return the action that publishes the new state; it must not fail
         * @throws Exception if the state cannot be built; the new file is then refused
         */
        Runnable prepare(JSONObject cardInfo) throws Exception;
    }
}
