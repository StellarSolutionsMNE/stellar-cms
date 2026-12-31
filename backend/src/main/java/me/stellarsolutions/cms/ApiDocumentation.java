package me.stellarsolutions.cms;

import java.io.IOException;
import java.util.List;
import java.util.Set;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.ComposedSchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.webmvc.ui.SwaggerIndexTransformer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.web.servlet.resource.TransformedResource;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "cms.api-docs", havingValue = "true")
class ApiDocumentation {
    private static final String AUTH = "/api/v1/auth/";
    private static final Set<String> CONFLICTS = Set.of("signup", "addEditor", "createPage",
            "savePage", "unpublishPage", "deletePage");

    @Bean
    SwaggerIndexTransformer cmsInitializer() throws IOException {
        byte[] script = new ClassPathResource("cms-swagger.js").getContentAsByteArray();
        return (request, resource, chain) -> "swagger-initializer.js".equals(resource.getFilename())
                ? new TransformedResource(resource, script) : chain.transform(request, resource);
    }

    @Bean
    OpenAPI cmsApi(@Value("${server.servlet.session.cookie.name}") String cookie) {
        var components = new Components()
                .addSecuritySchemes("session", new SecurityScheme().type(SecurityScheme.Type.APIKEY)
                        .in(SecurityScheme.In.COOKIE).name(cookie)
                        .description("Pregledač čuva sesiju poslije POST /api/v1/auth/login."))
                .addSecuritySchemes("csrf", new SecurityScheme().type(SecurityScheme.Type.APIKEY)
                        .in(SecurityScheme.In.HEADER).name("X-CSRF-TOKEN")
                        .description("GET /api/v1/auth/csrf u istoj sesiji. Swagger UI ovo radi automatski."))
                .addSecuritySchemes("deliveryKey", new SecurityScheme().type(SecurityScheme.Type.HTTP)
                        .scheme("bearer").description("U Authorize unesi samo token izdat za jedan sajt."));
        return new OpenAPI().components(components).servers(List.of(new Server().url("/")))
                .info(new Info().title("Stellar CMS API").version("v1").description("""
                        Za administraciju koristi POST /api/v1/auth/login pa GET /api/v1/auth/me.
                        Pregledač upravlja sesijom. Swagger UI sam pribavlja CSRF token za izmjene.
                        Za Delivery koristi Authorize → deliveryKey. Svaka izmjena se izvršava na ovom serveru.
                        """));
    }

    @Bean
    OpenApiCustomizer cmsOperations() {
        return api -> {
            api.getComponents().addSchemas("ApiError", new ObjectSchema()
                    .addProperty("message", new StringSchema()).addRequiredItem("message"));
            // These two paths are handled by Spring Security filters, outside Spring MVC.
            var form = new ObjectSchema().addProperty("email", new StringSchema().format("email"))
                    .addProperty("password", new StringSchema().format("password"))
                    .addRequiredItem("email").addRequiredItem("password");
            var login = sessionOperation("login", "Prijavi se", "Pošalji e-mail i lozinku kao formu.")
                    .requestBody(new RequestBody().required(true).content(new Content()
                            .addMediaType("application/x-www-form-urlencoded", new MediaType().schema(form))));
            var logout = sessionOperation("logout", "Odjavi se", "Zatvara sesiju i uklanja kolačić.");
            api.getPaths().addPathItem(AUTH + "login", new PathItem().post(login));
            api.getPaths().addPathItem(AUTH + "logout", new PathItem().post(logout));
            api.getPaths().forEach((path, item) -> item.readOperationsMap().forEach(
                    (method, operation) -> describe(path, method, operation)));
        };
    }

    private static Operation sessionOperation(String id, String summary, String description) {
        return new Operation().operationId(id).summary(summary).description(description).addTagsItem("Nalog")
                .responses(new ApiResponses().addApiResponse("204", new ApiResponse().description("Uspješno.")));
    }

    private static void describe(String path, PathItem.HttpMethod method, Operation operation) {
        var responses = operation.getResponses();
        if (path.equals(AUTH + "csrf")) return;
        if (path.startsWith("/api/v1/delivery/")) {
            operation.addSecurityItem(new SecurityRequirement().addList("deliveryKey"));
            error(responses, "401", "Ključ nedostaje, nije ispravan ili je opozvan.");
            if (path.endsWith("/{slug}")) error(responses, "404", "Objava nije pronađena na ovom sajtu.");
            return;
        }

        if ("savePage".equals(operation.getOperationId())) {
            // The same DTO is used for creation, which does not require a revision.
            var json = operation.getRequestBody().getContent().get("application/json");
            json.schema(new ComposedSchema().addAllOfItem(json.getSchema()).addRequiredItem("version"));
        }
        boolean write = method != PathItem.HttpMethod.GET;
        boolean site = path.contains("/{site}/");
        var security = new SecurityRequirement();
        if (!path.equals(AUTH + "signup") && !path.equals(AUTH + "login")) {
            security.addList("session");
            if (!path.equals(AUTH + "logout")) error(responses, "401", "Potrebna je prijava.");
        }
        if (path.equals(AUTH + "login")) error(responses, "401", "Neispravna e-mail adresa ili lozinka.");
        if (write) security.addList("csrf");
        operation.addSecurityItem(security);
        if (site || (write && !path.startsWith(AUTH)) || path.equals(AUTH + "signup")) {
            error(responses, "400", "Neispravna polja, identifikator ili parametar.");
        }
        if (write || path.endsWith("/members") || path.endsWith("/keys")) {
            error(responses, "403", "Provjeri CSRF token, ulogu ili dostupnost registracije.");
        }
        if (site) error(responses, "404", "Zapis ne postoji ili nije dostupan ovom korisniku.");
        if (CONFLICTS.contains(operation.getOperationId())) {
            error(responses, "409", "Duplikat, nevažeća verzija ili još aktivna objava.");
        }
    }

    private static void error(ApiResponses responses, String status, String description) {
        responses.addApiResponse(status, new ApiResponse().description(description).content(new Content()
                .addMediaType("application/json", new MediaType()
                        .schema(new ObjectSchema().$ref("#/components/schemas/ApiError")))));
    }
}
