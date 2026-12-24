package dev.smallwright.controller;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.smallwright.agent.ModelChoice;
import dev.smallwright.project.ChatStore;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

final class AttachedImages {
    static final int MAX_COUNT = ChatStore.MAX_MESSAGE_IMAGES;

    static final int MAX_SIDE = 1568;

    static final int ESTIMATED_TOKENS = 4000;

    static final AttachedImages NONE = new AttachedImages(List.of());

    private final List<byte[]> jpegs;

    AttachedImages(List<byte[]> jpegs) {
        if (jpegs == null || jpegs.size() > MAX_COUNT)
            throw new IllegalArgumentException("Too many pictures");
        List<byte[]> kept = new ArrayList<>();
        for (byte[] jpeg : jpegs) {
            if (!ChatStore.isStorableImage(jpeg))
                throw new IllegalArgumentException("Invalid picture");
            kept.add(jpeg.clone());
        }
        this.jpegs = List.copyOf(kept);
    }

    boolean isEmpty() {
        return jpegs.isEmpty();
    }

    int count() {
        return jpegs.size();
    }

    List<byte[]> bytes() {
        List<byte[]> copies = new ArrayList<>();
        for (byte[] jpeg : jpegs) copies.add(jpeg.clone());
        return copies;
    }

    JsonElement userContent(String text) {
        if (jpegs.isEmpty()) return new JsonPrimitive(text);
        JsonArray parts = new JsonArray();
        JsonObject words = new JsonObject();
        words.addProperty("type", "text");
        words.addProperty("text", text);
        parts.add(words);
        for (byte[] jpeg : jpegs) {
            JsonObject url = new JsonObject();
            url.addProperty("url", dataUrl(jpeg));
            JsonObject part = new JsonObject();
            part.addProperty("type", "image_url");
            part.add("image_url", url);
            parts.add(part);
        }
        return parts;
    }

    int dataUrlBytes() {
        int bytes = 0;
        for (byte[] jpeg : jpegs) bytes += dataUrl(jpeg).length();
        return bytes;
    }

    static int pictures(JsonObject message) {
        JsonArray only = new JsonArray();
        only.add(message);
        return pictures(only)[0];
    }

    static int[] pictures(JsonArray messages) {
        int count = 0;
        int bytes = 0;
        for (JsonElement message : messages) {
            JsonElement content = message.getAsJsonObject().get("content");
            if (content == null || !content.isJsonArray()) continue;
            for (JsonElement part : content.getAsJsonArray()) {
                JsonObject image = part.getAsJsonObject().getAsJsonObject("image_url");
                if (image == null) continue;
                count++;
                bytes += image.get("url").getAsString().length();
            }
        }
        return new int[] {count, bytes};
    }

    String digest() {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (byte[] jpeg : jpegs) {
                digest.update(
                        Integer.toString(jpeg.length)
                                .getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                digest.update((byte) ':');
                digest.update(jpeg);
            }
            StringBuilder hex = new StringBuilder(64);
            for (byte value : digest.digest())
                hex.append(Character.forDigit((value >> 4) & 15, 16))
                        .append(Character.forDigit(value & 15, 16));
            return jpegs.size() + ":" + hex;
        } catch (NoSuchAlgorithmException missing) {
            throw new IllegalStateException(missing);
        }
    }

    String refusal(ModelChoice model) {
        if (jpegs.isEmpty() || model.readsImages) return null;
        if (!model.provider.isOpenRouter())
            return "Pictures go only to OpenRouter models listed as reading them. Remove the"
                    + " pictures or pick one of those models. Nothing was sent.";
        return model.shortName()
                + " can't look at pictures. Remove the pictures or pick a model that can."
                + " Nothing was sent.";
    }

    static int[] fitWithin(int width, int height) {
        if (width < 1 || height < 1) throw new IllegalArgumentException("Invalid picture size");
        int longest = Math.max(width, height);
        if (longest <= MAX_SIDE) return new int[] {width, height};
        return new int[] {
            Math.max(1, Math.round((float) width * MAX_SIDE / longest)),
            Math.max(1, Math.round((float) height * MAX_SIDE / longest))
        };
    }

    private static String dataUrl(byte[] jpeg) {
        return "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(jpeg);
    }
}
