package Model.Database;

/**
 * What to do with an HTTP status: use the answer, treat the resource as absent, or try again later. 403 is retried like
 * 408, 429 and 5xx because a blocked address answers 403; reading it as "not found" would keep stale data for good.
 */
final class HttpStatusPolicy {

    private HttpStatusPolicy() {
    }

    static Kind classify(int status) {
        if (status < 400) {
            return Kind.OK;
        }
        if (status == 403 || status == 408 || status == 429 || status >= 500) {
            return Kind.RETRY_LATER;
        }
        return Kind.NOT_FOUND;
    }

    enum Kind {
        OK,
        NOT_FOUND,
        RETRY_LATER
    }
}
