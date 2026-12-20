package Model.Database.Source;

import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;

/**
 * A pull parser for JSON that never builds the document in memory ({@code cardinfo.json} is about 20 MB and its tree
 * needs hundreds of MB). Strict: a truncated file, a trailing comma or text after the document throws
 * {@link JsonFormatException}, so a damaged download is never taken for a complete file. Ported from the phone's tested
 * {@code JsonPullReader} ({@code desktop_database_changes.md} B9).
 */
public final class JsonPullReader {

    private static final int NONE = -2;
    private static final int END = -1;
    private static final int BYTE_ORDER_MARK = 0xFEFF;
    private static final double MAXIMUM_EXACT_DOUBLE = 9.007199254740992E15;

    private final Reader reader;
    private final List<Context> stack = new ArrayList<>();
    private int pushedBack = NONE;
    private JsonToken peeked;
    private String pendingName;
    private boolean started;

    public JsonPullReader(Reader reader) {
        this.reader = reader;
        stack.add(Context.DOCUMENT_EMPTY);
    }

    public JsonToken peek() throws IOException {
        if (peeked != null) {
            return peeked;
        }
        peeked = computePeek();
        return peeked;
    }

    public boolean hasNext() throws IOException {
        JsonToken token = peek();
        return token != JsonToken.END_OBJECT && token != JsonToken.END_ARRAY && token != JsonToken.END_DOCUMENT;
    }

    public void beginObject() throws IOException {
        expect(JsonToken.BEGIN_OBJECT, false);
        read();
        stack.add(Context.OBJECT_EMPTY);
    }

    public void endObject() throws IOException {
        expect(JsonToken.END_OBJECT, false);
    }

    public void beginArray() throws IOException {
        expect(JsonToken.BEGIN_ARRAY, false);
        read();
        stack.add(Context.ARRAY_EMPTY);
    }

    public void endArray() throws IOException {
        expect(JsonToken.END_ARRAY, false);
    }

    public String nextName() throws IOException {
        expect(JsonToken.NAME, false);
        if (pendingName == null) {
            throw new JsonFormatException("name missing");
        }
        return pendingName;
    }

    /**
     * The text of a string or of a number.
     */
    public String nextString() throws IOException {
        JsonToken token = peek();
        if (token == JsonToken.STRING) {
            peeked = null;
            read();
            return readStringBody();
        }
        if (token == JsonToken.NUMBER) {
            peeked = null;
            return readNumberText();
        }
        throw new JsonFormatException("a string was expected but found " + token);
    }

    public long nextLong() throws IOException {
        expect(JsonToken.NUMBER, true);
        peeked = null;
        String text = readNumberText();
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException exception) {
            return wholeNumberOf(text);
        }
    }

    private long wholeNumberOf(String text) throws JsonFormatException {
        double decimal;
        try {
            decimal = Double.parseDouble(text);
        } catch (NumberFormatException exception) {
            throw new JsonFormatException("number not readable: " + text);
        }
        if (decimal != Math.floor(decimal) || Math.abs(decimal) > MAXIMUM_EXACT_DOUBLE) {
            throw new JsonFormatException("not an integer: " + text);
        }
        return (long) decimal;
    }

    public boolean nextBoolean() throws IOException {
        expect(JsonToken.BOOLEAN, true);
        peeked = null;
        int first = read();
        if (first == 't') {
            readLiteralRest("rue");
            return true;
        }
        readLiteralRest("alse");
        return false;
    }

    public void nextNull() throws IOException {
        expect(JsonToken.NULL, true);
        peeked = null;
        read();
        readLiteralRest("ull");
    }

    /**
     * Skips the next value, with everything inside it.
     */
    public void skipValue() throws IOException {
        int depth = 0;
        do {
            switch (peek()) {
                case BEGIN_OBJECT -> {
                    beginObject();
                    depth++;
                }
                case BEGIN_ARRAY -> {
                    beginArray();
                    depth++;
                }
                case END_OBJECT -> {
                    endObject();
                    depth--;
                }
                case END_ARRAY -> {
                    endArray();
                    depth--;
                }
                case NAME -> nextName();
                case STRING, NUMBER -> nextString();
                case BOOLEAN -> nextBoolean();
                case NULL -> nextNull();
                case END_DOCUMENT -> throw new JsonFormatException("unexpected end of the file");
            }
        } while (depth > 0);
    }

    /**
     * Throws unless only whitespace is left: call it after the last value to be sure the file is complete.
     */
    public void requireEndOfDocument() throws IOException {
        if (peek() != JsonToken.END_DOCUMENT) {
            throw new JsonFormatException("text after the end of the document");
        }
    }

    private JsonToken computePeek() throws IOException {
        if (!started) {
            started = true;
            int first = read();
            if (first != BYTE_ORDER_MARK) {
                pushedBack = first;
            }
        }
        Context context = stack.get(stack.size() - 1);
        switch (context) {
            case DOCUMENT_EMPTY: {
                int next = nextSignificant();
                if (next == END) {
                    throw new JsonFormatException("the file is empty");
                }
                stack.set(stack.size() - 1, Context.DOCUMENT_DONE);
                return valueToken(next);
            }
            case DOCUMENT_DONE: {
                int next = nextSignificant();
                if (next != END) {
                    throw new JsonFormatException("text after the end of the document");
                }
                return JsonToken.END_DOCUMENT;
            }
            case ARRAY_EMPTY: {
                int next = nextSignificant();
                if (next == ']') {
                    stack.remove(stack.size() - 1);
                    return JsonToken.END_ARRAY;
                }
                stack.set(stack.size() - 1, Context.ARRAY_NONEMPTY);
                return valueToken(next);
            }
            case ARRAY_NONEMPTY: {
                int next = nextSignificant();
                if (next == ']') {
                    stack.remove(stack.size() - 1);
                    return JsonToken.END_ARRAY;
                }
                if (next != ',') {
                    throw new JsonFormatException("a comma or ] was expected");
                }
                int value = nextSignificant();
                if (value == ']') {
                    throw new JsonFormatException("a value was expected after the comma");
                }
                return valueToken(value);
            }
            case OBJECT_EMPTY: {
                int next = nextSignificant();
                if (next == '}') {
                    stack.remove(stack.size() - 1);
                    return JsonToken.END_OBJECT;
                }
                return nameToken(next);
            }
            case OBJECT_NONEMPTY: {
                int next = nextSignificant();
                if (next == '}') {
                    stack.remove(stack.size() - 1);
                    return JsonToken.END_OBJECT;
                }
                if (next != ',') {
                    throw new JsonFormatException("a comma or } was expected");
                }
                return nameToken(nextSignificant());
            }
            case OBJECT_VALUE_NEXT: {
                int colon = nextSignificant();
                if (colon != ':') {
                    throw new JsonFormatException("a colon was expected after the name");
                }
                stack.set(stack.size() - 1, Context.OBJECT_NONEMPTY);
                return valueToken(nextSignificant());
            }
            default:
                throw new JsonFormatException("unexpected state of the reader");
        }
    }

    private JsonToken nameToken(int first) throws IOException {
        if (first != '"') {
            throw new JsonFormatException("a name in double quotes was expected");
        }
        pendingName = readStringBody();
        stack.set(stack.size() - 1, Context.OBJECT_VALUE_NEXT);
        return JsonToken.NAME;
    }

    private JsonToken valueToken(int first) throws IOException {
        pushedBack = first;
        if (first == '{') {
            return JsonToken.BEGIN_OBJECT;
        }
        if (first == '[') {
            return JsonToken.BEGIN_ARRAY;
        }
        if (first == '"') {
            return JsonToken.STRING;
        }
        if (first == 't' || first == 'f') {
            return JsonToken.BOOLEAN;
        }
        if (first == 'n') {
            return JsonToken.NULL;
        }
        if (first == '-' || (first >= '0' && first <= '9')) {
            return JsonToken.NUMBER;
        }
        if (first == END) {
            throw new JsonFormatException("unexpected end of the file");
        }
        throw new JsonFormatException("unexpected character '" + (char) first + "'");
    }

    private void expect(JsonToken token, boolean keepPeeked) throws IOException {
        JsonToken actual = peek();
        if (actual != token) {
            throw new JsonFormatException(token + " was expected but found " + actual);
        }
        if (!keepPeeked) {
            peeked = null;
        }
    }

    private int read() throws IOException {
        if (pushedBack != NONE) {
            int value = pushedBack;
            pushedBack = NONE;
            return value;
        }
        return reader.read();
    }

    private int nextSignificant() throws IOException {
        while (true) {
            int value = read();
            if (value != ' ' && value != '\n' && value != '\r' && value != '\t') {
                return value;
            }
        }
    }

    private void readLiteralRest(String rest) throws IOException {
        for (int position = 0; position < rest.length(); position++) {
            if (read() != rest.charAt(position)) {
                throw new JsonFormatException("unknown value in the file");
            }
        }
    }

    private String readNumberText() throws IOException {
        StringBuilder builder = new StringBuilder();
        while (true) {
            int value = read();
            boolean isNumberCharacter = (value >= '0' && value <= '9') || value == '-' || value == '+' || value == '.'
                    || value == 'e' || value == 'E';
            if (!isNumberCharacter) {
                pushedBack = value;
                break;
            }
            builder.append((char) value);
        }
        if (builder.length() == 0) {
            throw new JsonFormatException("number expected");
        }
        return builder.toString();
    }

    /**
     * Reads up to the closing quote (the opening quote is already consumed).
     */
    private String readStringBody() throws IOException {
        StringBuilder builder = new StringBuilder();
        while (true) {
            int value = read();
            if (value == END) {
                throw new JsonFormatException("the file ends inside a string");
            }
            if (value == '"') {
                return builder.toString();
            }
            if (value < ' ') {
                throw new JsonFormatException("control character inside a string");
            }
            if (value != '\\') {
                builder.append((char) value);
                continue;
            }
            int escaped = read();
            switch (escaped) {
                case '"', '\\', '/' -> builder.append((char) escaped);
                case 'b' -> builder.append('\b');
                case 'f' -> builder.append('\u000C');
                case 'n' -> builder.append('\n');
                case 'r' -> builder.append('\r');
                case 't' -> builder.append('\t');
                case 'u' -> builder.append(readUnicodeEscape());
                default -> throw new JsonFormatException("bad escape in a string");
            }
        }
    }

    private char readUnicodeEscape() throws IOException {
        int code = 0;
        for (int digit = 0; digit < 4; digit++) {
            int hexadecimal = Character.digit(read(), 16);
            if (hexadecimal < 0) {
                throw new JsonFormatException("bad \\u escape");
            }
            code = code * 16 + hexadecimal;
        }
        return (char) code;
    }

    private enum Context {
        ARRAY_EMPTY,
        ARRAY_NONEMPTY,
        OBJECT_EMPTY,
        OBJECT_VALUE_NEXT,
        OBJECT_NONEMPTY,
        DOCUMENT_EMPTY,
        DOCUMENT_DONE
    }
}
