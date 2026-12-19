package Model.Database;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static Model.Database.HttpStatusPolicy.Kind.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * {@code desktop_database_changes.md} A5 ({@code [S4-93]}): retry later on 408, 429, 5xx and network errors. 403 is added
 * to those {@code [CONFIRM]}: a blocked address answers 403, and treating it as "not found" would keep stale data forever.
 * Any other 4xx means the resource does not exist.
 *
 * <p>Partitions. Status: success; redirect; missing (400, 404, 410); to retry (403, 408, 429, 500, 503).</p>
 */
class HttpStatusPolicyTest {

    @Test
    @DisplayName("2xx and 3xx are fine")
    void success() {
        assertEquals(OK, HttpStatusPolicy.classify(200));
        assertEquals(OK, HttpStatusPolicy.classify(304));
    }

    @Test
    @DisplayName("400, 404 and 410 mean the resource does not exist")
    void notFound() {
        assertEquals(NOT_FOUND, HttpStatusPolicy.classify(400));
        assertEquals(NOT_FOUND, HttpStatusPolicy.classify(404));
        assertEquals(NOT_FOUND, HttpStatusPolicy.classify(410));
    }

    @Test
    @DisplayName("403, 408, 429 and 5xx are to be retried later")
    void retryLater() {
        assertEquals(RETRY_LATER, HttpStatusPolicy.classify(403));
        assertEquals(RETRY_LATER, HttpStatusPolicy.classify(408));
        assertEquals(RETRY_LATER, HttpStatusPolicy.classify(429));
        assertEquals(RETRY_LATER, HttpStatusPolicy.classify(500));
        assertEquals(RETRY_LATER, HttpStatusPolicy.classify(503));
    }
}
