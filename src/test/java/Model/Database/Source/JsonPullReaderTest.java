package Model.Database.Source;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.StringReader;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code desktop_database_changes.md} B9 ({@code [S4-93]}): the streaming JSON reader, ported from the phone's tested
 * {@code JsonPullReader}. It never builds the document in memory and refuses a damaged or truncated file, so a bad
 * download is never taken for a complete one.
 *
 * <p>Partitions. Values: object, array, string (escapes, surrogate pair), integer, decimal, exponent, boolean, null,
 * empty containers, byte order mark. Failures: empty text, truncation, trailing comma, missing colon or comma, text after
 * the document, unterminated string, bad literal, bad escape, single quotes.</p>
 */
class JsonPullReaderTest {

    private static JsonPullReader readerOf(String text) {
        return new JsonPullReader(new StringReader(text));
    }

    private static boolean isRefused(String text) {
        try {
            JsonPullReader reader = readerOf(text);
            reader.skipValue();
            reader.requireEndOfDocument();
            return false;
        } catch (IOException exception) {
            return true;
        }
    }

    @Test
    @DisplayName("every kind of value is read in order, with a byte order mark and spaces around")
    void readsEveryKindOfValue() throws IOException {
        JsonPullReader reader = readerOf("\uFEFF {\"a\": [1, -2, 3.5, 1e2, true, false, null, \"x\\n\\u00e9\\\"\\ud83d\\ude00\"], \"b\": {}, \"c\": []} ");

        reader.beginObject();
        assertEquals("a", reader.nextName());
        reader.beginArray();
        assertEquals(1L, reader.nextLong());
        assertEquals(-2L, reader.nextLong());
        assertEquals("3.5", reader.nextString());
        assertEquals(100L, reader.nextLong());
        assertTrue(reader.nextBoolean());
        assertFalse(reader.nextBoolean());
        assertEquals(JsonToken.NULL, reader.peek());
        reader.nextNull();
        assertEquals("x\n\u00e9\"\uD83D\uDE00", reader.nextString());
        reader.endArray();
        assertEquals("b", reader.nextName());
        assertEquals(JsonToken.BEGIN_OBJECT, reader.peek());
        reader.beginObject();
        reader.endObject();
        assertEquals("c", reader.nextName());
        reader.beginArray();
        assertFalse(reader.hasNext());
        reader.endArray();
        reader.endObject();
        reader.requireEndOfDocument();
    }

    @Test
    @DisplayName("skipValue skips a whole value with everything inside it")
    void skipValue_skipsNestedValues() throws IOException {
        JsonPullReader reader = readerOf("[1,[2,{\"a\":[3]}],4]");

        reader.beginArray();
        reader.skipValue();
        reader.skipValue();

        assertEquals(4L, reader.nextLong());
    }

    @Test
    @DisplayName("a number written with an exponent or a decimal point that is a whole number is an integer")
    void nextLong_acceptsWholeDecimals() throws IOException {
        JsonPullReader reader = readerOf("[2.0, 1e3]");

        reader.beginArray();

        assertEquals(2L, reader.nextLong());
        assertEquals(1000L, reader.nextLong());
    }

    @Test
    @DisplayName("a fractional number is refused by nextLong")
    void nextLong_refusesFraction() throws IOException {
        JsonPullReader reader = readerOf("[2.5]");
        reader.beginArray();

        assertThrows(JsonFormatException.class, reader::nextLong);
    }

    @Test
    @DisplayName("damaged texts are refused: empty, truncated, trailing comma, missing colon, text after the end")
    void refusesDamagedTexts() {
        List<String> damaged = List.of("", "{", "[1,]", "{\"a\":1,}", "{\"a\" 1}", "[1] x", "\"abc", "[tru]", "{'a':1}",
                "[\"\\q\"]", "[1 2]", "{\"a\":}", "[1,2");

        for (String text : damaged) {
            assertTrue(isRefused(text), "should be refused: <" + text + ">");
        }
    }

    @Test
    @DisplayName("a string that holds a raw control character is refused")
    void refusesControlCharacterInString() {
        assertTrue(isRefused("[\"a\tb\"]"));
    }

    @Test
    @DisplayName("a long array is streamed without being kept")
    void readsALongArray() throws IOException {
        StringBuilder text = new StringBuilder("[");
        for (int position = 0; position < 50_000; position++) {
            if (position > 0) {
                text.append(',');
            }
            text.append(position);
        }
        text.append(']');
        JsonPullReader reader = readerOf(text.toString());

        reader.beginArray();
        long total = 0;
        while (reader.hasNext()) {
            total += reader.nextLong();
        }
        reader.endArray();
        reader.requireEndOfDocument();

        assertEquals(49_999L * 50_000L / 2, total);
    }
}
