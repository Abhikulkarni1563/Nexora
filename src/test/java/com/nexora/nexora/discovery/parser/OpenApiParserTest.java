
package com.nexora.nexora.discovery.parser;

import com.nexora.nexora.discovery.normalizer.SchemaNormalizer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.JsonNode;

import static org.junit.jupiter.api.Assertions.*;

class OpenApiParserTest {

    private OpenApiParser parser;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new JsonMapper();
        parser = new OpenApiParser(
                objectMapper,
                new SchemaNormalizer()
        );
    }

    @Test
    void shouldParseValidSpecification() {
        JsonNode root = parser.parse("""
                {
                  "openapi": "3.0.3",
                  "info": {
                    "title": "Test API",
                    "version": "1.0"
                  },
                  "paths": {}
                }
                """);

        assertEquals("3.0.3", root.path("openapi").asString());
    }

    @Test
    void shouldRejectEmptySpecification() {
        assertThrows(
                IllegalArgumentException.class,
                () -> parser.parse("")
        );
    }

    @Test
    void shouldRejectInvalidJson() {
        assertThrows(
                IllegalArgumentException.class,
                () -> parser.parse("{invalid}")
        );
    }

    @Test
    void shouldResolveLocalReference() {
        JsonNode root = parser.parse("""
                {
                  "components": {
                    "schemas": {
                      "User": {
                        "type": "object"
                      }
                    }
                  }
                }
                """);

        JsonNode resolved = parser.resolveReference(
                root,
                "#/components/schemas/User"
        );

        assertEquals("object", resolved.path("type").asString());
    }

    @Test
    void shouldRejectExternalReference() {
        JsonNode root = parser.parse("{}");

        assertThrows(
                IllegalArgumentException.class,
                () -> parser.resolveReference(
                        root,
                        "https://example.com/schema.json"
                )
        );
    }

    @Test
    void shouldRejectMissingReference() {
        JsonNode root = parser.parse("""
                {
                  "components": {
                    "schemas": {}
                  }
                }
                """);

        assertThrows(
                IllegalArgumentException.class,
                () -> parser.resolveReference(
                        root,
                        "#/components/schemas/Unknown"
                )
        );
    }

    @Test
    void shouldExpandNormalReferences() {
        JsonNode root = parser.parse("""
                {
                  "components": {
                    "schemas": {
                      "Address": {
                        "type": "object",
                        "properties": {
                          "city": {
                            "type": "string"
                          }
                        }
                      }
                    }
                  },
                  "schema": {
                    "$ref": "#/components/schemas/Address"
                  }
                }
                """);

        JsonNode resolved = parser.resolveSchemaNode(
                root,
                root.path("schema")
        );

        assertEquals("object", resolved.path("type").asString());
        assertTrue(
                resolved.path("properties").path("city").isObject()
        );
    }

    @Test
    void shouldPreserveRecursiveReferences() {
        JsonNode root = parser.parse("""
                {
                  "components": {
                    "schemas": {
                      "Category": {
                        "type": "object",
                        "properties": {
                          "children": {
                            "type": "array",
                            "items": {
                              "$ref": "#/components/schemas/Category"
                            }
                          }
                        }
                      }
                    }
                  }
                }
                """);

        JsonNode resolved = parser.resolveSchema(
                root,
                "Category"
        );

        JsonNode recursiveReference = resolved
                .path("properties")
                .path("children")
                .path("items");

        assertEquals(
                "#/components/schemas/Category",
                recursiveReference.path("$ref").asString()
        );
    }

    @Test
    void shouldResolveRequestBodyReference() {
        JsonNode root = parser.parse("""
                {
                  "openapi": "3.0.3",
                  "info": {
                    "title": "Test",
                    "version": "1"
                  },
                  "components": {
                    "requestBodies": {
                      "UserBody": {
                        "required": true,
                        "content": {
                          "application/json": {
                            "schema": {
                              "type": "object",
                              "properties": {
                                "name": {
                                  "type": "string"
                                }
                              }
                            }
                          }
                        }
                      }
                    }
                  },
                  "paths": {
                    "/users": {
                      "post": {
                        "operationId": "createUser",
                        "requestBody": {
                          "$ref": "#/components/requestBodies/UserBody"
                        },
                        "responses": {
                          "200": {
                            "description": "OK"
                          }
                        }
                      }
                    }
                  }
                }
                """);

        var endpoints = parser.extractEndpoints(root);

        assertEquals(1, endpoints.size());
        assertNotNull(endpoints.get(0).getRequestBody());
    }

    @Test
    void shouldResolvePathItemReference() {
        JsonNode root = parser.parse("""
                {
                  "openapi": "3.0.3",
                  "info": {
                    "title": "Test",
                    "version": "1"
                  },
                  "components": {
                    "pathItems": {
                      "UserPath": {
                        "get": {
                          "operationId": "getUsers",
                          "responses": {
                            "200": {
                              "description": "OK"
                            }
                          }
                        }
                      }
                    }
                  },
                  "paths": {
                    "/users": {
                      "$ref": "#/components/pathItems/UserPath"
                    }
                  }
                }
                """);

        var endpoints = parser.extractEndpoints(root);

        assertEquals(1, endpoints.size());
        assertEquals("getUsers", endpoints.get(0).getOperationId());
    }
}
