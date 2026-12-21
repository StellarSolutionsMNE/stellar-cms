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
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// Opt in only on a disposable cluster. These tests create real accounts.
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT)
@EnabledIfEnvironmentVariable(named="CMS_TESTS", matches="true")
class CmsHttpTest {
    @LocalServerPort int port;
    private final JsonMapper json = new JsonMapper();

    private class Client {
        final String email = "test-" + UUID.randomUUID() + "@example.test";
        final String password = UUID.randomUUID().toString();
        final HttpClient http = HttpClient.newBuilder()
                .cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL)).build();
        String csrf;
        String token;
        String userId;
        String site;

        JsonNode call(String method, String path, Object payload, int expected) throws Exception {
            boolean form = payload instanceof String;
            String body = form ? payload.toString() : payload == null ? "" : json.writeValueAsString(payload);
            var req = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1" + path))
                    .header("Content-Type", form ? "application/x-www-form-urlencoded" : "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(body));
            if (csrf != null && !method.equals("GET")) req.header("X-CSRF-TOKEN", csrf);
            if (token != null) req.header("Authorization", "Bearer " + token);
            var res = http.send(req.build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(expected, res.statusCode(), () -> method + " " + path + " " + res.body());
            return res.body().isBlank() ? null : json.readTree(res.body());
        }

        JsonNode get(String path, int expected) throws Exception {
            return call("GET", path, null, expected);
        }

        void refresh() throws Exception {
            csrf = get("/auth/csrf", 200).get("token").asString();
        }

        void signup() throws Exception {
            refresh();
            call("POST", "/auth/signup", Map.of("displayName","Đorđe", "siteName","Stellar",
                    "email",email,"password",password), 201);
            call("POST", "/auth/login", "email=" + URLEncoder.encode(email, StandardCharsets.UTF_8)
                    + "&password=" + password, 204);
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
}
