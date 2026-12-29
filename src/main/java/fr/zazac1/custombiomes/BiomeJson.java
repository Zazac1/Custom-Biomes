package fr.zazac1.custombiomes;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.Strictness;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

final class BiomeJson {
    static final Gson JSON = new GsonBuilder().setPrettyPrinting().setStrictness(Strictness.STRICT).create();
    static final int MAX_BYTES = 16 * 1024 * 1024;

    static byte[] read(InputStream input, int limit) throws IOException {
        byte[] bytes = input.readNBytes(limit + 1);
        if (bytes.length > limit) throw new IOException("JSON exceeds " + limit + " bytes");
        return bytes;
    }

    static JsonObject object(byte[] bytes) throws IOException {
        try {
            String json = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            JsonObject value = JSON.fromJson(json, JsonObject.class);
            if (value == null) throw new IOException("Expected a JSON object");
            return value;
        } catch (RuntimeException error) { throw new IOException("Invalid JSON object", error); }
    }

    static String string(JsonObject object, String field) throws IOException {
        var value = object.get(field);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()
                || value.getAsString().isBlank()) throw new IOException("Missing or invalid " + field);
        return value.getAsString();
    }

    static void version(JsonObject object, String field, int expected) throws IOException {
        var value = object.get(field);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()
                || !value.getAsString().equals(Integer.toString(expected))) throw new IOException("Unsupported " + field);
    }

    private BiomeJson() {}
}
