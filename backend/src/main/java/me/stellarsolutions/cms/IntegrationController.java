package me.stellarsolutions.cms;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.Principal;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1")
class IntegrationController {
    record KeyInput(@Schema(example="Next.js") @NotBlank @Size(max=80) String label) {}
    record KeyInfo(UUID id, String label, String prefix, OffsetDateTime createdAt) {}
    record NewKey(UUID id, String token) {}
    record Entry(String title, String slug, OffsetDateTime publishedAt) {}
    record PublishedPage(String title, String slug, String body, OffsetDateTime publishedAt) {}

    private final JdbcClient db;
    private final SiteAccess sites;
    private final SecureRandom random = new SecureRandom();

    IntegrationController(JdbcClient db, SiteAccess sites) {
        this.db = db;
        this.sites = sites;
    }

    @Operation(operationId = "listKeys", summary = "Pregledaj aktivne ključeve", tags = "API ključevi",
            description = "Samo OWNER. Vraća se prefiks svakog ključa.")
    @GetMapping("/sites/{site}/keys")
    List<KeyInfo> list(@PathVariable UUID site, Principal principal) {
        sites.owner(site, principal);
        return db.sql("""
                select id,label,prefix,created_at from cms.delivery_key
                where site_id=? and revoked_at is null order by created_at desc
                """).param(site).query(KeyInfo.class).list();
    }

    @Operation(operationId = "issueKey", summary = "Izdaj ključ za jedan sajt", tags = "API ključevi",
            description = "Samo OWNER. Token je vidljiv samo u ovom odgovoru. Čuvaj ga na serveru.")
    @PostMapping("/sites/{site}/keys")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    NewKey issue(@PathVariable UUID site, @Valid @RequestBody KeyInput input, Principal principal) {
        sites.owner(site, principal);
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = "scms_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        UUID id = db.sql("""
                insert into cms.delivery_key(site_id,label,prefix,key_hash) values (?,?,?,?) returning id
                """).params(site, input.label().strip(), token.substring(0, 12), digest(token))
                .query(UUID.class).single();
        return new NewKey(id, token);
    }

    @Operation(operationId = "revokeKey", summary = "Opozovi ključ", tags = "API ključevi",
            description = "Samo OWNER. Koristi id ključa. Opoziv se primjenjuje odmah.")
    @DeleteMapping("/sites/{site}/keys/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    void revoke(@PathVariable UUID site, @PathVariable UUID id, Principal principal) {
        sites.owner(site, principal);
        if (db.sql("update cms.delivery_key set revoked_at=now() where site_id=? and id=? and revoked_at is null")
                .params(site, id).update() != 1) throw ApiErrors.missing();
    }

    // The key alone determines the site, regardless of a browser's session.
    @Operation(operationId = "listPublished", summary = "Pregledaj objavljene stranice", tags = "Delivery",
            description = "Bearer ključ određuje sajt. Sesija ne daje pristup nacrtima preko ovog API-ja.")
    @GetMapping("/delivery/pages")
    List<Entry> published(@Parameter(hidden=true)
                          @RequestHeader(value="Authorization", required=false) String header) {
        return db.sql("select title,slug,published_at from cms.publication where site_id=? order by slug")
                .param(authorize(header)).query(Entry.class).list();
    }

    @Operation(operationId = "readPublished", summary = "Preuzmi objavljeni sadržaj", tags = "Delivery",
            description = "Pošalji Bearer ključ i objavljenu putanju, na primjer o-nama.")
    @GetMapping("/delivery/pages/{slug}")
    PublishedPage published(@Parameter(hidden=true)
                            @RequestHeader(value="Authorization", required=false) String header,
                            @PathVariable String slug) {
        return db.sql("select title,slug,body,published_at from cms.publication where site_id=? and slug=?")
                .params(authorize(header), slug).query(PublishedPage.class).optional().orElseThrow(ApiErrors::missing);
    }

    private UUID authorize(String header) {
        if (header == null || !header.matches("Bearer scms_[A-Za-z0-9_-]{43}")) throw unauthorized();
        return db.sql("select site_id from cms.delivery_key where key_hash=? and revoked_at is null")
                .param(digest(header.substring(7))).query(UUID.class).optional().orElseThrow(this::unauthorized);
    }

    private ResponseStatusException unauthorized() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Potreban je važeći API ključ.");
    }

    private static String digest(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
