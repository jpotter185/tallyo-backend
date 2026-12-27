package com.tallyo.tallyo_backend.mapper;

import tools.jackson.databind.JsonNode;

/** Reads values from ESPN's JSON, which leaves fields out, or sends them empty or as another type. */
public final class EspnJson {

    private EspnJson() {
    }

    public static String textOrNull(JsonNode node) {
        if (node.isMissingNode() || node.isNull() || !node.isValueNode()) {
            return null;
        }
        String text = node.asText();
        return text.isEmpty() ? null : text;
    }

    public static Integer intOrNull(JsonNode node) {
        if (node.isMissingNode() || node.isNull() || !node.isValueNode()) {
            return null;
        }
        if (node.isNumber()) {
            return node.canConvertToInt() ? node.asInt() : null;
        }
        try {
            return Integer.parseInt(node.asText().trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static Double doubleOrNull(JsonNode node) {
        if (node.isMissingNode() || node.isNull() || !node.isNumber()) {
            return null;
        }
        return node.asDouble();
    }
}
