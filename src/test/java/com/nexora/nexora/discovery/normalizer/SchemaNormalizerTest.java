
package com.nexora.nexora.discovery.normalizer;

import com.nexora.nexora.discovery.dto.NormalizedSchema;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.*;

class SchemaNormalizerTest {

    private SchemaNormalizer normalizer;
    private JsonMapper mapper;

    @BeforeEach
    void setUp() {
        normalizer = new SchemaNormalizer();
        mapper = new JsonMapper();
    }

    @Test
    void shouldNormalizePrimitiveSchema() {
        JsonNode schema = mapper.readTree("""
                {
                  "type": "string",
                  "format": "email",
                  "description": "User email"
                }
                """);

        NormalizedSchema result = normalizer.normalize(schema);

        assertEquals("string", result.getType());
        assertEquals("email", result.getFormat());
        assertEquals("User email", result.getDescription());
    }

    @Test
    void shouldNormalizeObjectProperties() {
        JsonNode schema = mapper.readTree("""
                {
                  "type": "object",
                  "required": ["name"],
                  "properties": {
                    "name": {
                      "type": "string"
                    },
                    "age": {
                      "type": "integer"
                    }
                  }
                }
                """);

        NormalizedSchema result = normalizer.normalize(schema);

        assertNotNull(result.getProperties());
        assertTrue(result.getProperties().get("name").isRequired());
        assertFalse(result.getProperties().get("age").isRequired());
    }

    @Test
    void shouldNormalizeArrayItems() {
        JsonNode schema = mapper.readTree("""
                {
                  "type": "array",
                  "items": {
                    "type": "string"
                  }
                }
                """);

        NormalizedSchema result = normalizer.normalize(schema);

        assertNotNull(result.getItems());
        assertEquals("string", result.getItems().getType());
    }

    @Test
    void shouldPreserveReferenceName() {
        JsonNode schema = mapper.readTree("""
                {
                  "$ref": "#/components/schemas/Category"
                }
                """);

        NormalizedSchema result = normalizer.normalize(schema);

        assertEquals("Category", result.getReferenceName());
    }

    @Test
    void shouldDecodeEscapedReferenceName() {
        JsonNode schema = mapper.readTree("""
                {
                  "$ref": "#/components/schemas/Address~1Details"
                }
                """);

        NormalizedSchema result = normalizer.normalize(schema);

        assertEquals("Address/Details", result.getReferenceName());
    }

    @Test
    void shouldReturnNullForNullSchema() {
        assertNull(normalizer.normalize(null));
    }

    @Test
    void shouldRejectExternalReference() {
        JsonNode schema = mapper.readTree("""
                {
                  "$ref": "https://example.com/schema.json"
                }
                """);

        assertThrows(
                IllegalArgumentException.class,
                () -> normalizer.normalize(schema)
        );
    }
}
