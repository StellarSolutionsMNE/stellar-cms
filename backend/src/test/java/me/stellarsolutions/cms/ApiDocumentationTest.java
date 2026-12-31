package me.stellarsolutions.cms;

import static org.junit.jupiter.api.Assertions.*;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "CMS_API_DOCS=true")
@ContextConfiguration(initializers = CmsApiSandbox.class)
@DirtiesContext
class ApiDocumentationTest {
    @LocalServerPort int port;
    @Autowired @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping mappings;
    private final HttpClient http = HttpClient.newHttpClient();

    private HttpResponse<String> get(String path, int status) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).GET().build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(status, response.statusCode(), path);
        return response;
    }

    private JsonNode contract() throws Exception {
        return new JsonMapper().readTree(get("/v3/api-docs", 200).body());
    }

    @Test
    void allMvcPathsAndBothSecurityFiltersHaveUniqueDocumentedOperations() throws Exception {
        var expected = new HashSet<>(Set.of("POST /api/v1/auth/login", "POST /api/v1/auth/logout"));
        mappings.getHandlerMethods().keySet().forEach(mapping -> {
            for (String path : mapping.getPatternValues()) {
                if (path.startsWith("/api/v1/")) {
                    mapping.getMethodsCondition().getMethods().forEach(m -> expected.add(m.name() + " " + path));
                }
            }
        });
        var spec = contract();
        assertTrue(spec.path("openapi").asString().startsWith("3."));
        assertTrue(spec.at("/components/schemas/ApiError/properties/message").isObject());
        var documented = new HashSet<String>();
        var ids = new HashSet<String>();
        spec.get("paths").properties().forEach(path -> path.getValue().properties().forEach(entry -> {
            var operation = entry.getValue();
            String name = entry.getKey().toUpperCase(java.util.Locale.ROOT) + " " + path.getKey();
            assertTrue(documented.add(name));
            assertTrue(ids.add(operation.get("operationId").asString()), name);
            assertFalse(operation.get("summary").asString().isBlank(), name);
            assertTrue(operation.get("responses").propertyNames().stream().anyMatch(c -> c.startsWith("2")), name);
        }));
        assertEquals(expected, documented);
    }

    @Test
    void contractSeparatesCookieCsrfAndDeliveryAndDocumentsTheFormLogin() throws Exception {
        var spec = contract();
        var paths = spec.get("paths");
        assertEquals("STELLAR_CMS_TEST", spec.at("/components/securitySchemes/session/name").asString());
        assertEquals("X-CSRF-TOKEN", spec.at("/components/securitySchemes/csrf/name").asString());
        assertEquals("bearer", spec.at("/components/securitySchemes/deliveryKey/scheme").asString());
        assertFalse(paths.get("/api/v1/auth/csrf").get("get").has("parameters"));
        var form = paths.get("/api/v1/auth/login").get("post");
        assertTrue(form.at("/requestBody/content").has("application/x-www-form-urlencoded"));
        assertTrue(form.at("/responses").has("204"));
        assertTrue(form.at("/security/0").has("csrf"));
        assertFalse(form.at("/security/0").has("session"));
        var write = paths.get("/api/v1/sites/{site}/pages/{id}").get("put");
        assertEquals(Set.of("csrf", "session"), write.at("/security/0").propertyNames());
        assertTrue(write.at("/responses").has("409"));
        var update = write.at("/requestBody/content/application~1json/schema");
        assertEquals("version", update.at("/required/0").asString());
        assertEquals("#/components/schemas/Edit", update.at("/allOf/0/$ref").asString());
        var delivery = paths.get("/api/v1/delivery/pages").get("get");
        assertEquals(Set.of("deliveryKey"), delivery.at("/security/0").propertyNames());
        assertFalse(delivery.has("parameters"));
    }

    @Test
    void swaggerUsesLocalAssetsWithoutChangingApiProtections() throws Exception {
        var page = get("/swagger-ui/index.html", 200);
        assertTrue(page.body().contains("swagger-initializer.js"));
        assertTrue(get("/swagger-ui/swagger-initializer.js", 200).body().contains("/api/v1/auth/csrf"));
        assertTrue(get("/v3/api-docs.yaml", 200).body().contains("Stellar CMS API"));
        var csrf = get("/api/v1/auth/csrf", 200);
        assertEquals("temporary", csrf.headers().firstValue("X-Stellar-CMS-Sandbox").orElseThrow());
        assertFalse(csrf.headers().firstValue("Content-Security-Policy").orElseThrow().contains("unsafe-inline"));
        get("/api/v1/auth/me", 401);
        get("/api/v1/delivery/pages", 401);
        var write = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/auth/login"))
                .POST(HttpRequest.BodyPublishers.noBody()).build();
        assertEquals(403, http.send(write, HttpResponse.BodyHandlers.discarding()).statusCode());
    }
}
