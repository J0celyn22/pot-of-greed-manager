package Model.Database;

import Model.Database.Source.CardInfoResult;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@code card-database.md}, section 3, "A new cardinfo is used at once" ({@code [S4-93]}), and
 * {@code desktop_database_changes.md} A3. Scenarios follow the phone's {@code CardDataUpdaterTest} (D: a damaged
 * download never replaces the held file; server error keeps it).
 *
 * <p>Partitions. Server answer: valid / HTML page / empty data array / truncated JSON / body shorter than announced /
 * HTTP 500 / unreachable. Held file: absent / present. Builder: succeeds / throws. Checks: the held file, the
 * temporary file, whether the new state was published.</p>
 */
class CardInfoRefresherTest {

    private static final String HELD = "{\"data\":[" + cardText(1) + "]}";
    private static final String VALID = "{\"data\":[" + cardText(1) + "," + cardText(2) + "]}";
    private final AtomicReference<byte[]> body = new AtomicReference<>();
    private final AtomicInteger status = new AtomicInteger(200);
    private final AtomicInteger announcedLength = new AtomicInteger(-1);
    private final AtomicInteger published = new AtomicInteger();
    private final AtomicInteger cardsSeenByBuilder = new AtomicInteger();
    @TempDir
    Path folder;
    private HttpServer server;
    private Path held;

    @BeforeEach
    void startServer() throws IOException {
        held = folder.resolve("cardinfo.json");
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/cardinfo", exchange -> {
            byte[] payload = body.get();
            exchange.sendResponseHeaders(status.get(), announcedLength.get() >= 0 ? announcedLength.get() : payload.length);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(payload);
            } catch (IOException ignored) {
                // the client may close a connection it considers truncated
            }
        });
        server.start();
        serve(VALID);
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private void serve(String text) {
        body.set(text.getBytes(StandardCharsets.UTF_8));
        announcedLength.set(-1);
        status.set(200);
    }

    private static String cardText(int passCode) {
        return "{\"id\":" + passCode + ",\"name\":\"Card " + passCode + "\",\"card_images\":[{\"id\":" + passCode + "}]}";
    }

    private CardInfoRefresher refresher(boolean builderThrows) {
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/cardinfo";
        return new CardInfoRefresher(url, held, (CardInfoResult cardInfo) -> {
            cardsSeenByBuilder.set(cardInfo.cards().size());
            if (builderThrows) {
                throw new IllegalStateException("cannot build");
            }
            return published::incrementAndGet;
        }, 2_000);
    }

    private void assertNoTemporaryFile() throws IOException {
        try (var listing = Files.list(folder)) {
            assertTrue(listing.allMatch(path -> path.equals(held)), "only cardinfo.json may remain in the folder");
        }
    }

    @Test
    @DisplayName("A valid file replaces the held one, the new state is published once, no temporary file stays")
    void validFile_replacesAndPublishes() throws Exception {
        Files.writeString(held, HELD);

        assertEquals(CardInfoRefresher.Outcome.REFRESHED, refresher(false).refresh());

        assertEquals(VALID, Files.readString(held));
        assertEquals(1, published.get());
        assertEquals(2, cardsSeenByBuilder.get());
        assertNoTemporaryFile();
    }

    @Test
    @DisplayName("With no held file the download becomes the file")
    void noHeldFile_isCreated() throws Exception {
        assertEquals(CardInfoRefresher.Outcome.REFRESHED, refresher(false).refresh());

        assertEquals(VALID, Files.readString(held));
    }

    @Test
    @DisplayName("An HTML answer, an empty data array and truncated JSON are refused: held file kept, nothing published")
    void damagedAnswers_areRefused() throws Exception {
        for (String damaged : new String[]{"<html>maintenance</html>", "{\"data\":[]}", "{\"error\":\"rate limit\"}", "{\"data\":[" + cardText(1) + ","}) {
            Files.writeString(held, HELD);
            serve(damaged);

            assertEquals(CardInfoRefresher.Outcome.KEPT, refresher(false).refresh(), damaged);

            assertEquals(HELD, Files.readString(held), damaged);
            assertEquals(0, published.get(), damaged);
            assertNoTemporaryFile();
        }
    }

    @Test
    @DisplayName("B7: a format overlay is checked and replaced the same way, without keeping facts and without publishing")
    void overlayFile_isCheckedAndReplaced() throws Exception {
        Files.writeString(held, HELD);
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/cardinfo";
        AtomicInteger cardsSeen = new AtomicInteger();

        CardInfoRefresher overlayRefresher = new CardInfoRefresher(url, held, (CardInfoResult cardInfo) -> {
            cardsSeen.set(cardInfo.cards().size());
            return () -> {
            };
        }, false);

        assertEquals(CardInfoRefresher.Outcome.REFRESHED, overlayRefresher.refresh());
        assertEquals(VALID, Files.readString(held));
        assertEquals(2, cardsSeen.get());
    }

    @Test
    @DisplayName("A file whose cards are all unusable (no name, no image) is refused like an empty one")
    void unusableCards_areRefused() throws Exception {
        Files.writeString(held, HELD);
        serve("{\"data\":[{\"id\":1}]}");

        assertEquals(CardInfoRefresher.Outcome.KEPT, refresher(false).refresh());

        assertEquals(HELD, Files.readString(held));
        assertEquals(0, published.get());
    }

    @Test
    @DisplayName("A server error keeps the held file")
    void serverError_keepsHeldFile() throws Exception {
        Files.writeString(held, HELD);
        status.set(500);

        assertEquals(CardInfoRefresher.Outcome.KEPT, refresher(false).refresh());

        assertEquals(HELD, Files.readString(held));
        assertEquals(0, published.get());
    }

    @Test
    @DisplayName("A body shorter than the announced length is refused")
    void shortBody_isRefused() throws Exception {
        Files.writeString(held, HELD);
        announcedLength.set(VALID.length() + 50);

        assertEquals(CardInfoRefresher.Outcome.KEPT, refresher(false).refresh());

        assertEquals(HELD, Files.readString(held));
        assertEquals(0, published.get());
    }

    @Test
    @DisplayName("When the new state cannot be built the file is not replaced and nothing is published")
    void builderFailure_keepsEverything() throws Exception {
        Files.writeString(held, HELD);

        assertEquals(CardInfoRefresher.Outcome.KEPT, refresher(true).refresh());

        assertEquals(HELD, Files.readString(held));
        assertEquals(0, published.get());
        assertNoTemporaryFile();
    }

    @Test
    @DisplayName("An unreachable server keeps the held file and does not throw")
    void unreachableServer_keepsHeldFile() throws Exception {
        Files.writeString(held, HELD);
        server.stop(0);

        assertEquals(CardInfoRefresher.Outcome.KEPT, refresher(false).refresh());

        assertEquals(HELD, Files.readString(held));
    }
}
