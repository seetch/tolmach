package me.seetch.tolmach.parse;

import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import me.seetch.tolmach.api.TranslationKeyFilter;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Streaming JSON parser for flat Minecraft language files backed by JsonReader.
 */
public final class StreamingLangParser {

    private StreamingLangParser() {
    }

    /**
     * Parses a Minecraft language JSON stream into an immutable map while validating the full file.
     */
    public static Map<String, String> parse(InputStream input, TranslationKeyFilter filter) throws IOException {
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(filter, "filter");

        Map<String, String> entries = new HashMap<>(4096);
        int totalKeys = 0;

        var decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);

        try (JsonReader reader = new JsonReader(new InputStreamReader(input, decoder))) {
            if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                throw new IOException("Expected JSON object at root, found " + reader.peek());
            }
            reader.beginObject();
            while (reader.hasNext()) {
                String key = reader.nextName();
                JsonToken valueToken = reader.peek();
                if (valueToken != JsonToken.STRING) {
                    throw new IOException("Expected string value for key '" + key + "', found " + valueToken);
                }
                String value = reader.nextString();
                totalKeys++;
                if (filter.test(key)) {
                    entries.put(key, value);
                }
            }
            reader.endObject();
            if (reader.peek() != JsonToken.END_DOCUMENT) {
                throw new IOException("Unexpected trailing JSON token: " + reader.peek());
            }
        } catch (IllegalStateException e) {
            throw new IOException("Malformed JSON language file", e);
        }

        if (totalKeys == 0) {
            throw new IOException("Language JSON file contains no entries");
        }
        return Map.copyOf(entries);
    }

    /**
     * Parses a raw UTF-8 JSON byte array into an immutable map.
     */
    public static Map<String, String> parse(byte[] jsonBytes, TranslationKeyFilter filter) throws IOException {
        Objects.requireNonNull(jsonBytes, "jsonBytes");
        validateUtf8(jsonBytes);
        return parse(new ByteArrayInputStream(jsonBytes), filter);
    }

    /**
     * Validates that jsonBytes is valid UTF-8 and a non-empty flat JSON string map.
     */
    public static void validate(byte[] jsonBytes) throws IOException {
        Objects.requireNonNull(jsonBytes, "jsonBytes");
        if (jsonBytes.length == 0) {
            throw new IOException("Language JSON payload is empty");
        }
        validateUtf8(jsonBytes);
        int totalKeys = 0;
        try (JsonReader reader = new JsonReader(new InputStreamReader(
                new ByteArrayInputStream(jsonBytes), StandardCharsets.UTF_8))) {
            if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                throw new IOException("Expected JSON object at root, found " + reader.peek());
            }
            reader.beginObject();
            while (reader.hasNext()) {
                String key = reader.nextName();
                JsonToken token = reader.peek();
                if (token != JsonToken.STRING) {
                    throw new IOException("Expected string value for key '" + key + "', found " + token);
                }
                reader.nextString();
                totalKeys++;
            }
            reader.endObject();
            if (reader.peek() != JsonToken.END_DOCUMENT) {
                throw new IOException("Unexpected trailing JSON token: " + reader.peek());
            }
        } catch (IllegalStateException e) {
            throw new IOException("Malformed JSON language file", e);
        }
        if (totalKeys == 0) {
            throw new IOException("Language JSON file contains no entries");
        }
    }

    private static void validateUtf8(byte[] bytes) throws IOException {
        try {
            StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes));
        } catch (CharacterCodingException e) {
            throw new IOException("Language file is not valid UTF-8", e);
        }
    }
}
