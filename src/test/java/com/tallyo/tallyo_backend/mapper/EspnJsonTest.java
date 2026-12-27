package com.tallyo.tallyo_backend.mapper;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

class EspnJsonTest {

    private final JsonNode json = JsonMapper.builder().build().readTree("""
            {"number": 12, "text": " 12 ", "empty": "", "word": "QB", "decimal": 12.7,
             "tooLarge": 99999999999, "nothing": null, "object": {}}
            """);

    @Test
    void intIsNullUnlessTheValueIsAWholeNumberThatFits() {
        assertThat(EspnJson.intOrNull(json.path("number"))).isEqualTo(12);
        assertThat(EspnJson.intOrNull(json.path("text"))).isEqualTo(12);
        for (String field : new String[]{"empty", "word", "decimal", "tooLarge", "nothing", "object", "missing"}) {
            assertThat(EspnJson.intOrNull(json.path(field))).as(field).isNull();
        }
    }

    @Test
    void textIsNullWhenEmptyOrNotAValue() {
        assertThat(EspnJson.textOrNull(json.path("word"))).isEqualTo("QB");
        assertThat(EspnJson.textOrNull(json.path("number"))).isEqualTo("12");
        for (String field : new String[]{"empty", "nothing", "object", "missing"}) {
            assertThat(EspnJson.textOrNull(json.path(field))).as(field).isNull();
        }
    }
}
