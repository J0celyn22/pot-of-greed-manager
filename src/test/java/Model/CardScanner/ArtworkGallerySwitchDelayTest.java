package Model.CardScanner;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for {@link ArtworkGallerySwitchDelay}, using the package-private fake-clock constructor
 * for deterministic timing rather than sleeping real milliseconds.
 */
class ArtworkGallerySwitchDelayTest {

    private static final long DELAY_MILLIS = 5_000;

    @Test
    void isActive_beforeStart_isFalse() {
        ArtworkGallerySwitchDelay<String> delay = new ArtworkGallerySwitchDelay<>(DELAY_MILLIS);

        assertFalse(delay.isActive());
    }

    @Test
    void isActive_justAfterStart_isTrue() {
        FakeClock clock = new FakeClock();
        ArtworkGallerySwitchDelay<String> delay = new ArtworkGallerySwitchDelay<>(DELAY_MILLIS, clock::getAsLong);

        delay.start();
        clock.advanceBy(1_000);

        assertTrue(delay.isActive(), "the window should still be open well before the full delay elapses");
    }

    @Test
    void isActive_onceFullDelayElapses_isFalse() {
        FakeClock clock = new FakeClock();
        ArtworkGallerySwitchDelay<String> delay = new ArtworkGallerySwitchDelay<>(DELAY_MILLIS, clock::getAsLong);

        delay.start();
        clock.advanceBy(DELAY_MILLIS);

        assertFalse(delay.isActive(), "the window should close once the full delay has elapsed");
    }

    @Test
    void takeIfDue_whileWindowStillActive_returnsEmpty() {
        FakeClock clock = new FakeClock();
        ArtworkGallerySwitchDelay<String> delay = new ArtworkGallerySwitchDelay<>(DELAY_MILLIS, clock::getAsLong);

        delay.start();
        delay.hold("secondCard");
        clock.advanceBy(1_000);

        assertEquals(Optional.empty(), delay.takeIfDue(),
                "a held value should not be handed back until the window elapses");
    }

    @Test
    void takeIfDue_onceWindowElapses_returnsHeldValueOnce() {
        FakeClock clock = new FakeClock();
        ArtworkGallerySwitchDelay<String> delay = new ArtworkGallerySwitchDelay<>(DELAY_MILLIS, clock::getAsLong);

        delay.start();
        delay.hold("secondCard");
        clock.advanceBy(DELAY_MILLIS);

        assertEquals(Optional.of("secondCard"), delay.takeIfDue());
        assertEquals(Optional.empty(), delay.takeIfDue(), "the value should be cleared after being taken once");
    }

    @Test
    void hold_calledTwiceBeforeWindowElapses_onlyTheLatestValueIsTaken() {
        FakeClock clock = new FakeClock();
        ArtworkGallerySwitchDelay<String> delay = new ArtworkGallerySwitchDelay<>(DELAY_MILLIS, clock::getAsLong);

        delay.start();
        delay.hold("secondCard");
        clock.advanceBy(1_000);
        delay.hold("thirdCard");
        clock.advanceBy(DELAY_MILLIS);

        assertEquals(Optional.of("thirdCard"), delay.takeIfDue(),
                "a later hold should replace an earlier one rather than queueing both");
    }

    @Test
    void hold_doesNotExtendOrRestartTheWindow() {
        FakeClock clock = new FakeClock();
        ArtworkGallerySwitchDelay<String> delay = new ArtworkGallerySwitchDelay<>(DELAY_MILLIS, clock::getAsLong);

        delay.start();
        clock.advanceBy(DELAY_MILLIS - 1);
        delay.hold("secondCard");
        clock.advanceBy(1);

        assertFalse(delay.isActive(), "holding a value must not push the window's own end time back");
    }

    @Test
    void endEarly_makesAnAlreadyHeldValueImmediatelyDue() {
        FakeClock clock = new FakeClock();
        ArtworkGallerySwitchDelay<String> delay = new ArtworkGallerySwitchDelay<>(DELAY_MILLIS, clock::getAsLong);

        delay.start();
        delay.hold("secondCard");
        clock.advanceBy(1_000);
        delay.endEarly();

        assertFalse(delay.isActive());
        assertEquals(Optional.of("secondCard"), delay.takeIfDue());
    }

    @Test
    void endEarly_withNothingHeld_leavesTakeIfDueEmpty() {
        FakeClock clock = new FakeClock();
        ArtworkGallerySwitchDelay<String> delay = new ArtworkGallerySwitchDelay<>(DELAY_MILLIS, clock::getAsLong);

        delay.start();
        delay.endEarly();

        assertEquals(Optional.empty(), delay.takeIfDue());
    }

    @Test
    void reset_clearsActiveWindowAndPendingValue() {
        FakeClock clock = new FakeClock();
        ArtworkGallerySwitchDelay<String> delay = new ArtworkGallerySwitchDelay<>(DELAY_MILLIS, clock::getAsLong);

        delay.start();
        delay.hold("secondCard");
        delay.reset();
        clock.advanceBy(DELAY_MILLIS);

        assertFalse(delay.isActive());
        assertEquals(Optional.empty(), delay.takeIfDue(), "a value held before reset must not survive it");
    }

    /**
     * Mutable fake clock, advanced explicitly by each test as needed.
     */
    private static final class FakeClock {
        private long nowMillis = 0;

        long getAsLong() {
            return nowMillis;
        }

        void advanceBy(long millis) {
            nowMillis += millis;
        }
    }
}