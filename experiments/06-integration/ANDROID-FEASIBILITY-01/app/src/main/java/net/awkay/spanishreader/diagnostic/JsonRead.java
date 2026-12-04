package net.awkay.spanishreader.diagnostic;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Minimal read-only JSON parser for the private replay driver.
 *
 * <p>Deliberately narrow: it understands the object, array, string, number,
 * boolean and null forms used by the sealed baseline records and the paired
 * evidence, and nothing else. It is used only by
 * {@link AnchoredSemdev03Replay}, never at diagnostic runtime. The separate
 * {@link Json} class keeps its existing responsibility of writing and hashing.
 */
final class JsonRead {

    /** A parsed object; lookups are typed and fail loudly on the wrong shape. */
    static final class Obj {
        private final Map<String, Object> values;

        Obj(Map<String, Object> values) {
            this.values = values;
        }

        boolean has(String key) {
            return values.containsKey(key);
        }

        boolean isNull(String key) {
            return values.get(key) == null;
        }

        String string(String key) {
            Object value = values.get(key);
            if (value == null) throw new IllegalArgumentException(key + " is null");
            return String.valueOf(value);
        }

        int intValue(String key) {
            Object value = values.get(key);
            if (!(value instanceof Number)) {
                throw new IllegalArgumentException(key + " is not a number");
            }
            return ((Number) value).intValue();
        }

        double doubleValue(String key) {
            Object value = values.get(key);
            if (!(value instanceof Number)) {
                throw new IllegalArgumentException(key + " is not a number");
            }
            return ((Number) value).doubleValue();
        }

        boolean bool(String key) {
            return Boolean.parseBoolean(String.valueOf(values.get(key)));
        }

        Obj object(String key) {
            Object value = values.get(key);
            if (value instanceof Obj) return (Obj) value;
            if (value instanceof Map) return wrap(value);
            throw new IllegalArgumentException(key + " is not an object");
        }

        Arr array(String key) {
            Object value = values.get(key);
            if (value instanceof Arr) return (Arr) value;
            if (value instanceof List) return new Arr(value);
            throw new IllegalArgumentException(key + " is not an array");
        }

        int[] intArray(String key) {
            return intArray(key, -1);
        }

        int[] intArray(String key, int side) {
            Object value = values.get(key);
            if (side >= 0) {
                value = array(key).raw().get(side);
            }
            List<Integer> numbers = new Arr(value).ints();
            int[] out = new int[numbers.size()];
            for (int i = 0; i < out.length; i++) out[i] = numbers.get(i);
            return out;
        }

        List<Obj> objectArray(String key) {
            List<Obj> out = new ArrayList<>();
            for (Object entry : array(key).raw()) {
                if (!(entry instanceof Obj)) {
                    throw new IllegalArgumentException(key + " contains a non-object");
                }
                out.add((Obj) entry);
            }
            return out;
        }
    }

    /** A parsed array with typed accessors. */
    static final class Arr {
        private final List<Object> values;

        Arr(Object raw) {
            if (raw instanceof Arr) {
                this.values = ((Arr) raw).values;
            } else if (raw instanceof List) {
                @SuppressWarnings("unchecked")
                List<Object> list = (List<Object>) raw;
                this.values = list;
            } else {
                throw new IllegalArgumentException("not an array");
            }
        }

        List<Object> raw() {
            return values;
        }

        List<Integer> ints() {
            List<Integer> out = new ArrayList<>();
            for (Object entry : values) {
                if (!(entry instanceof Number)) {
                    throw new IllegalArgumentException("not a number");
                }
                out.add(((Number) entry).intValue());
            }
            return out;
        }

        int size() {
            return values.size();
        }

        /** One nested array's doubles, preserving every parsed bit. */
        double[] doubles(int index) {
            return arrays().get(index).doubles();
        }

        /** All values as doubles, preserving every parsed bit. */
        double[] doubles() {
            double[] out = new double[values.size()];
            for (int i = 0; i < out.length; i++) {
                Object entry = values.get(i);
                if (!(entry instanceof Number)) {
                    throw new IllegalArgumentException("not a number");
                }
                out[i] = ((Number) entry).doubleValue();
            }
            return out;
        }

        List<Obj> objects() {
            List<Obj> out = new ArrayList<>();
            for (Object entry : values) {
                if (entry instanceof Obj) out.add((Obj) entry);
            }
            return out;
        }

        List<Arr> arrays() {
            List<Arr> out = new ArrayList<>();
            for (Object entry : values) {
                if (entry instanceof Arr) out.add((Arr) entry);
                else if (entry instanceof List) out.add(new Arr(entry));
            }
            return out;
        }
    }

    static Obj parseObject(String text) {
        Parser parser = new Parser(text);
        Object value = parser.parseValue();
        parser.skipWhitespace();
        if (!parser.atEnd()) throw new IllegalArgumentException("trailing JSON content");
        return wrap(value);
    }

    /** Wrap a raw parse result in the typed accessors, recursively on demand. */
    private static Obj wrap(Object value) {
        if (!(value instanceof Map)) {
            throw new IllegalArgumentException("top level is not an object");
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> map = (Map<String, Object>) value;
        return new Obj(map);
    }

    private static Object wrapValue(Object value) {
        if (value instanceof Map) {
            @SuppressWarnings("unchecked")
            Map<String, Object> map = (Map<String, Object>) value;
            return new Obj(map);
        }
        if (value instanceof List) {
            return new Arr(value);
        }
        return value;
    }

    private static final class Parser {
        private final String text;
        private int position;

        Parser(String text) {
            this.text = text;
        }

        boolean atEnd() {
            return position >= text.length();
        }

        void skipWhitespace() {
            while (position < text.length() && Character.isWhitespace(text.charAt(position))) {
                position++;
            }
        }

        Object parseValue() {
            skipWhitespace();
            char next = text.charAt(position);
            switch (next) {
                case '{':
                    return parseMap();
                case '[':
                    return parseList();
                case '"':
                    return parseString();
                case 't':
                    expect("true");
                    return Boolean.TRUE;
                case 'f':
                    expect("false");
                    return Boolean.FALSE;
                case 'n':
                    expect("null");
                    return null;
                default:
                    return parseNumber();
            }
        }

        private Map<String, Object> parseMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            position++;
            skipWhitespace();
            if (text.charAt(position) == '}') {
                position++;
                return map;
            }
            while (true) {
                skipWhitespace();
                String key = parseString();
                skipWhitespace();
                if (text.charAt(position) != ':') {
                    throw new IllegalArgumentException("expected ':'");
                }
                position++;
                map.put(key, wrapValue(parseValue()));
                skipWhitespace();
                char next = text.charAt(position++);
                if (next == '}') return map;
                if (next != ',') throw new IllegalArgumentException("expected ',' or '}'");
            }
        }

        private List<Object> parseList() {
            List<Object> list = new ArrayList<>();
            position++;
            skipWhitespace();
            if (text.charAt(position) == ']') {
                position++;
                return list;
            }
            while (true) {
                list.add(wrapValue(parseValue()));
                skipWhitespace();
                char next = text.charAt(position++);
                if (next == ']') return list;
                if (next != ',') throw new IllegalArgumentException("expected ',' or ']'");
            }
        }

        private String parseString() {
            if (text.charAt(position) != '"') {
                throw new IllegalArgumentException("expected a string");
            }
            position++;
            StringBuilder builder = new StringBuilder();
            while (true) {
                char current = text.charAt(position++);
                if (current == '"') return builder.toString();
                if (current != '\\') {
                    builder.append(current);
                    continue;
                }
                char escape = text.charAt(position++);
                switch (escape) {
                    case '"':
                    case '\\':
                    case '/':
                        builder.append(escape);
                        break;
                    case 'b':
                        builder.append('\b');
                        break;
                    case 'f':
                        builder.append('\f');
                        break;
                    case 'n':
                        builder.append('\n');
                        break;
                    case 'r':
                        builder.append('\r');
                        break;
                    case 't':
                        builder.append('\t');
                        break;
                    case 'u':
                        builder.append((char) Integer.parseInt(
                                text.substring(position, position + 4), 16));
                        position += 4;
                        break;
                    default:
                        throw new IllegalArgumentException("unsupported escape \\" + escape);
                }
            }
        }

        private Number parseNumber() {
            int start = position;
            while (position < text.length()) {
                char current = text.charAt(position);
                if (current == '-' || current == '+' || current == '.'
                        || current == 'e' || current == 'E'
                        || (current >= '0' && current <= '9')) {
                    position++;
                } else {
                    break;
                }
            }
            String token = text.substring(start, position);
            if (token.isEmpty()) throw new IllegalArgumentException("expected a value");
            if (token.indexOf('.') < 0 && token.indexOf('e') < 0 && token.indexOf('E') < 0) {
                return Long.parseLong(token);
            }
            return Double.parseDouble(token);
        }

        private void expect(String literal) {
            if (!text.startsWith(literal, position)) {
                throw new IllegalArgumentException("expected " + literal);
            }
            position += literal.length();
        }
    }

    private JsonRead() {
    }
}
