package dev.smallwright.agent;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public final class LookStep {
    public static final int MAX_STEPS = 12;
    static final int MAX_TEXT_CHARS = 1000;
    static final Set<String> ACTIONS = Set.of("tap", "hold", "type", "enter", "scroll", "back");
    static final Set<String> DIRECTIONS = Set.of("down", "up", "left", "right");
    private static final Set<String> FIELDS = Set.of("do", "on", "x", "y", "text", "direction");

    private final JsonObject step;

    private LookStep(JsonObject step) {
        this.step = step;
    }

    static List<LookStep> read(JsonElement steps) {
        if (!steps.isJsonArray() || steps.getAsJsonArray().size() > MAX_STEPS)
            throw new IllegalArgumentException(
                    "steps must be a list of at most " + MAX_STEPS + " steps.");
        List<LookStep> read = new ArrayList<>();
        for (JsonElement step : steps.getAsJsonArray()) read.add(new LookStep(checked(step)));
        return List.copyOf(read);
    }

    private static JsonObject checked(JsonElement element) {
        if (!element.isJsonObject()) throw new IllegalArgumentException("Each step is an object.");
        JsonObject step = element.getAsJsonObject().deepCopy();
        if (!FIELDS.containsAll(step.keySet()))
            throw new IllegalArgumentException(
                    "A step takes only do, on, x, y, text and direction.");
        String action = text(step, "do");
        if (action == null || !ACTIONS.contains(action))
            throw new IllegalArgumentException(
                    "do must be tap, hold, type, enter, scroll or back.");
        boolean named = text(step, "on") != null;
        boolean placed = step.has("x") || step.has("y");
        if (placed && !(isPercent(step.get("x")) && isPercent(step.get("y"))))
            throw new IllegalArgumentException("x and y go together, each from 0 to 100.");
        if (named && placed)
            throw new IllegalArgumentException("A step takes either on, or x and y.");
        if ((action.equals("tap") || action.equals("hold")) && !named && !placed)
            throw new IllegalArgumentException(action + " needs on, or x and y.");
        if (action.equals("type") && !step.has("text"))
            throw new IllegalArgumentException("type needs text.");
        text(step, "text");
        if (action.equals("scroll")) {
            String direction = text(step, "direction");
            if (direction == null) step.addProperty("direction", "down");
            else if (!DIRECTIONS.contains(direction))
                throw new IllegalArgumentException("direction must be down, up, left or right.");
        }
        return step;
    }

    private static boolean isPercent(JsonElement value) {
        return value instanceof JsonPrimitive
                && ((JsonPrimitive) value).isNumber()
                && value.getAsDouble() >= 0
                && value.getAsDouble() <= 100;
    }

    private static String text(JsonObject step, String name) {
        if (!step.has(name)) return null;
        JsonElement value = step.get(name);
        if (!(value instanceof JsonPrimitive)
                || !((JsonPrimitive) value).isString()
                || value.getAsString().length() > MAX_TEXT_CHARS)
            throw new IllegalArgumentException(
                    name + " must be text of at most " + MAX_TEXT_CHARS + " characters.");
        if (value.getAsString().isBlank() && !name.equals("text"))
            throw new IllegalArgumentException(name + " cannot be blank.");
        return value.getAsString();
    }

    public static List<LookStep> fromJson(String steps) {
        return read(JsonParser.parseString(steps));
    }

    public static String toJson(List<LookStep> steps) {
        JsonArray list = new JsonArray();
        for (LookStep step : steps) list.add(step.step.deepCopy());
        return list.toString();
    }
}
