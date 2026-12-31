package me.stellarsolutions.cms;

import static org.junit.jupiter.api.Assertions.*;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ContextConfiguration;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// Each test context boots its own PostgreSQL instance.
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT, properties="CMS_API_DOCS=false")
@DirtiesContext
@ContextConfiguration(initializers = CmsApiSandbox.class)
class CmsHttpTest {
    @LocalServerPort int port;
    private final JsonMapper json = new JsonMapper();

    private class Client {
        final String email = "test-" + UUID.randomUUID() + "@example.test";
        final String password = UUID.randomUUID().toString();
        final HttpClient http = HttpClient.newBuilder()
                .cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL)).build();
        String csrf;
        String csrfHeader;
        String token;
        String userId;
        String site;

        JsonNode call(String method, String path, Object payload, int expected) throws Exception {
            boolean form = payload instanceof String;
            String body = form ? payload.toString() : payload == null ? "" : json.writeValueAsString(payload);
            var req = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1" + path))
                    .header("Content-Type", form ? "application/x-www-form-urlencoded" : "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(body));
            if (csrf != null && !method.equals("GET")) req.header(csrfHeader, csrf);
            if (token != null) req.header("Authorization", "Bearer " + token);
            var res = http.send(req.build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(expected, res.statusCode(), () -> method + " " + path);
            if (path.equals("/auth/logout") && expected == 204) {
                var cookies = res.headers().allValues("Set-Cookie");
                assertTrue(cookies.stream().anyMatch(v -> v.startsWith("STELLAR_CMS_TEST=")));
                assertFalse(cookies.stream().anyMatch(v -> v.startsWith("STELLAR_CMS_SESSION=")));
            }
            return res.body().isBlank() ? null : json.readTree(res.body());
        }

        JsonNode get(String path, int expected) throws Exception {
            return call("GET", path, null, expected);
        }

        void refresh() throws Exception {
            var info = get("/auth/csrf", 200);
            csrf = info.get("token").asString();
            csrfHeader = info.get("header").asString();
            assertEquals("X-CSRF-TOKEN", csrfHeader);
        }

        void register() throws Exception {
            refresh();
            call("POST", "/auth/signup", Map.of("displayName","Đorđe", "siteName","Stellar",
                    "email",email,"password",password), 201);
        }

        void login() throws Exception {
            call("POST", "/auth/login", "email=" + URLEncoder.encode(email, StandardCharsets.UTF_8)
                    + "&password=" + password, 204);
        }

        void signup() throws Exception {
            register();
            login();
            refresh();
            var me = get("/auth/me", 200);
            userId = me.get("user").get("id").asString();
            site = "/sites/" + me.get("sites").get(0).get("id").asString();
        }
    }

    private Map<String, Object> edit(String text, int version, boolean publish) {
        return Map.of("title", "O nama", "slug", "o-nama", "body", text, "version", version, "publish", publish);
    }

    @Test
    void signupCsrfSessionAndLogout() throws Exception {
        var c = new Client();
        c.get("/auth/me", 401);
        c.call("POST", "/auth/signup", Map.of(), 403);
        c.refresh();
        c.call("POST", "/auth/signup", Map.of("displayName","A","email",c.email,"siteName","B","password","123"),400);
        c.call("POST", "/auth/login", "email=invalid&password=invalid", 401);
        c.signup();
        c.call("POST", "/auth/signup", Map.of("displayName","A","email",c.email.toUpperCase(),
                "siteName","B","password",c.password),409);
        c.call("POST","/sites",Map.of("name","Drugi sajt"),201);
        assertEquals(2,c.get("/auth/me",200).get("sites").size());
        c.call("POST", "/auth/logout", null, 204);
        c.get("/auth/me", 401);
    }

    @Test
    void siteIsolationAndRevocableMembership() throws Exception {
        var a = new Client();
        var b = new Client();
        a.signup();
        b.signup();
        var page = a.call("POST",a.site+"/pages",edit("Jedan",0,false),201);
        String id = page.get("id").asString();
        String path = a.site + "/pages/" + id;
        b.get(a.site + "/pages",404);
        b.get(b.site + "/pages/" + id,404);
        b.call("PUT",path,edit("Test",1,true),404);
        b.call("POST",b.site+"/pages",edit("Ista putanja",0,false),201);
        a.call("POST",a.site+"/members",Map.of("email",b.email),201);
        assertEquals(2,a.get(a.site+"/members",200).size());
        b.call("PUT",path,edit("Dva",1,true),200);
        b.get(a.site+"/keys",403);
        b.call("DELETE",path+"?version=2",null,403);
        a.call("PUT",path,edit("Zastarjelo",1,true),409);
        a.call("DELETE",a.site+"/members/"+b.userId,null,204);
        b.get(path,404);
        assertEquals("Dva",a.get(path,200).get("body").asString());
    }

    @Test
    void publishedSnapshotIsSeparateFromDraftAndKeyIsSiteScoped() throws Exception {
        var a = new Client();
        var api = new Client();
        a.signup();
        String pages = a.site + "/pages";
        String delivery = "/delivery/pages";
        String item = delivery + "/o-nama";
        a.get(delivery,401);
        var key = a.call("POST",a.site+"/keys",Map.of("label","Next.js"),201);
        api.token = key.get("token").asString();
        assertFalse(a.get(a.site+"/keys",200).toString().contains(api.token));
        var p = a.call("POST",pages,edit("Radna verzija",0,false),201);
        String path = pages + "/" + p.get("id").asString();
        api.get(item,404);
        api.get(pages,401);
        a.call("POST",pages,edit("Duplikat",0,false),409);
        a.call("PUT",path,edit("Objava",1,true),200);
        a.call("PUT",path,edit("Izmjena",2,false),200);
        assertEquals("CHANGED",a.get(pages,200).get(0).get("status").asString());
        assertEquals("Objava",api.get(item,200).get("body").asString());
        var other = a.call("POST","/sites",Map.of("name","B"),201);
        a.call("POST","/sites/"+other.get("id").asString()+"/pages",edit("Drugi sajt",0,true),201);
        assertEquals(1,api.get(delivery,200).size());
        a.call("DELETE",path+"?version=3",null,409);
        a.call("DELETE",path+"/publication?version=3",null,200);
        api.get(item,404);
        a.call("DELETE",path+"?version=4",null,204);
        a.call("DELETE",a.site+"/keys/"+key.get("id").asString(),null,204);
        api.get(delivery,401);
    }

    @Test
    void apiDocsAreClosedEvenForAnOwnerUnlessEnabled() throws Exception {
        var owner = new Client();
        for (int pass = 0; pass < 2; pass++) {
            if (pass == 1) owner.signup();
            for (String path : new String[]{"/swagger-ui.html", "/swagger-ui/index.html",
                    "/swagger-ui/swagger-initializer.js", "/v3/api-docs", "/v3/api-docs.yaml",
                    "/v3/api-docs/swagger-config"}) {
                var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).GET().build();
                var result = owner.http.send(request, HttpResponse.BodyHandlers.discarding());
                assertEquals(403, result.statusCode(), path);
            }
        }
    }

    @Test
    void loginAndLogoutRotateCsrfAndInvalidateTheSession() throws Exception {
        var c = new Client();
        c.register();
        assertFalse(c.get("/auth/csrf", 200).get("signedIn").asBoolean());
        c.get("/auth/me", 401);
        c.login();
        assertTrue(c.get("/auth/csrf", 200).get("signedIn").asBoolean());
        c.call("POST", "/sites", Map.of("name", "Old CSRF"), 403);
        c.refresh();
        c.call("POST", "/auth/logout", null, 204);
        c.get("/auth/me", 401);
        c.call("POST", "/auth/login", "email=invalid&password=invalid", 403);
        c.refresh();
        c.login();
        assertEquals(1, c.get("/auth/me", 200).get("sites").size());
    }

    @Test
    void foreignIdsCannotReadOrChangePagesMembershipsOrKeys() throws Exception {
        var a = new Client();
        var b = new Client();
        a.signup();
        b.signup();
        var page = a.call("POST", a.site + "/pages", edit("A", 0, true), 201);
        var key = a.call("POST", a.site + "/keys", Map.of("label", "Test"), 201);
        String pagePath = "/pages/" + page.get("id").asString();
        String keyPath = "/keys/" + key.get("id").asString();

        assertEquals(1, b.get("/auth/me", 200).get("sites").size());
        for (String path : new String[]{"/members", "/pages", pagePath, "/keys"}) b.get(a.site + path, 404);
        b.call("POST", a.site + "/members", Map.of("email", b.email), 404);
        b.call("POST", a.site + "/keys", Map.of("label", "Other"), 404);
        b.call("POST", a.site + "/pages", edit("B", 0, false), 404);
        for (String site : new String[]{a.site, b.site}) {
            b.call("PUT", site + pagePath, edit("B", 1, true), 404);
            b.call("DELETE", site + pagePath + "/publication?version=1", null, 404);
            b.call("DELETE", site + pagePath + "?version=1", null, 404);
            b.call("DELETE", site + keyPath, null, 404);
        }
        a.call("DELETE", a.site + "/members/" + a.userId, null, 404);
        assertEquals(1, a.get(a.site + "/members", 200).size());
        assertEquals(1, a.get(a.site + "/keys", 200).size());
        assertEquals(1, a.get(a.site + pagePath, 200).get("version").asInt());
        // A valid delivery key determines the site, even in another user's session.
        b.call("POST", b.site + "/pages", edit("B", 0, true), 201);
        b.token = key.get("token").asString();
        assertEquals("A", b.get("/delivery/pages/o-nama", 200).get("body").asString());
        b.get(a.site + "/keys", 404);
    }

    @Test
    void editorMayPublishButCannotAdministerTheSiteOrKeepAccessAfterRemoval() throws Exception {
        var owner = new Client();
        var editor = new Client();
        owner.signup();
        editor.signup();
        String site = owner.site;
        String member = site + "/members/" + editor.userId;
        var key = owner.call("POST", site + "/keys", Map.of("label", "Test"), 201);
        owner.call("POST", site + "/members", Map.of("email", editor.email), 201);
        owner.call("POST", site + "/members", Map.of("email", editor.email), 409);
        editor.get(site + "/members", 403);
        editor.call("POST", site + "/members", Map.of("email", owner.email), 403);
        editor.call("DELETE", member, null, 403);
        editor.call("POST", site + "/keys", Map.of("label", "No"), 403);
        editor.call("DELETE", site + "/keys/" + key.get("id").asString(), null, 403);
        var page = editor.call("POST", site + "/pages", edit("Objava", 0, true), 201);
        var item = site + "/pages/" + page.get("id").asString();
        editor.call("DELETE", item + "/publication?version=1", null, 200);
        editor.call("DELETE", item + "?version=2", null, 403);
        owner.call("DELETE", member, null, 204);
        editor.call("PUT", item, edit("Pokušaj", 2, true), 404);
        assertEquals(1, editor.get("/auth/me", 200).get("sites").size());
        assertEquals("Objava", owner.get(item, 200).get("body").asString());
        owner.call("DELETE", item + "?version=2", null, 204);
    }

    @Test
    void invalidIdentifiersAndVersionsDoNotMutateTheDraft() throws Exception {
        var c = new Client();
        c.signup();
        var page = c.call("POST", c.site + "/pages", edit("Prvi", 0, false), 201);
        String path = c.site + "/pages/" + page.get("id").asString();
        assertTrue(c.get("/sites/wrong/pages", 400).has("message"));
        assertTrue(c.call("DELETE", path, null, 400).has("message"));
        c.call("DELETE", path + "?version=x", null, 400);
        c.call("PUT", path, edit(" ", 1, true), 400);
        c.call("PUT", path, edit("Stara", 0, true), 409);
        assertEquals("Prvi", c.get(path, 200).get("body").asString());
        assertEquals(1, c.get(path, 200).get("version").asInt());
    }
}
