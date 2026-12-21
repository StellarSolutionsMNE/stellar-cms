package me.stellarsolutions.cms;

import java.security.Principal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/sites/{site}/pages")
class PageController {
    record Edit(@NotBlank @Size(max=160) String title,
                @NotBlank @Size(max=140) @Pattern(regexp="[a-z0-9]+(-[a-z0-9]+)*") String slug,
                @NotNull @Size(max=100000) String body, Long version, boolean publish) {}

    record Summary(UUID id, String title, String slug, long version, String status,
                   String updatedBy, OffsetDateTime updatedAt) {}
    record Page(UUID id, String title, String slug, String body, long version, String status,
                String updatedBy, OffsetDateTime updatedAt, String publishedSlug, OffsetDateTime publishedAt) {}

    private static final String FIELDS = """
            select p.id,p.title,p.slug,p.version,p.updated_at,a.display_name as updated_by,
                   case when s.page_id is null then 'DRAFT'
                        when s.version = p.version then 'PUBLISHED'
                        else 'CHANGED' end as status
            """;
    private static final String FROM = """
             from cms.page p join cms.account a on a.id=p.updated_by
             left join cms.publication s on s.page_id=p.id and s.site_id=p.site_id
             where p.site_id=?
            """;

    private final JdbcClient db;
    private final SiteAccess sites;

    PageController(JdbcClient db, SiteAccess sites) {
        this.db = db;
        this.sites = sites;
    }

    @GetMapping
    List<Summary> list(@PathVariable UUID site, Principal principal) {
        sites.member(site, principal);
        return db.sql(FIELDS + FROM + " order by p.updated_at desc, p.id")
                .param(site).query(Summary.class).list();
    }

    @GetMapping("/{id}")
    Page read(@PathVariable UUID site, @PathVariable UUID id, Principal principal) {
        sites.member(site, principal);
        return find(site, id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    Page create(@PathVariable UUID site, @Valid @RequestBody Edit input, Principal principal) {
        sites.member(site, principal);
        UUID id = db.sql("""
                insert into cms.page(site_id,title,slug,body,updated_by) values (?,?,?,?,?) returning id
                """).params(site, input.title().strip(), input.slug(), input.body(), SiteAccess.user(principal))
                .query(UUID.class).single();
        if (input.publish()) publish(site, id, input.body());
        return find(site, id);
    }

    @PutMapping("/{id}")
    @Transactional
    Page save(@PathVariable UUID site, @PathVariable UUID id, @Valid @RequestBody Edit input, Principal principal) {
        sites.member(site, principal);
        lock(site, id, input.version());
        db.sql("""
                update cms.page set title=?,slug=?,body=?,version=version+1,updated_by=?,updated_at=now()
                where site_id=? and id=?
                """).params(input.title().strip(), input.slug(), input.body(), SiteAccess.user(principal), site, id)
                .update();
        if (input.publish()) publish(site, id, input.body());
        return find(site, id);
    }

    @DeleteMapping("/{id}/publication")
    @Transactional
    Page unpublish(@PathVariable UUID site, @PathVariable UUID id, @RequestParam long version, Principal principal) {
        sites.member(site, principal);
        lock(site, id, version);
        if (db.sql("delete from cms.publication where site_id=? and page_id=?")
                .params(site, id).update() == 0) throw ApiErrors.missing();
        db.sql("update cms.page set version=version+1,updated_by=?,updated_at=now() where site_id=? and id=?")
                .params(SiteAccess.user(principal), site, id).update();
        return find(site, id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    void delete(@PathVariable UUID site, @PathVariable UUID id, @RequestParam long version, Principal principal) {
        sites.owner(site, principal);
        lock(site, id, version);
        if (db.sql("""
                delete from cms.page where site_id=? and id=?
                and not exists (select 1 from cms.publication where site_id=? and page_id=?)
                """).params(site, id, site, id).update() != 1) {
            throw ApiErrors.conflict("Prvo povuci objavljenu stranicu.");
        }
    }

    private Page find(UUID site, UUID id) {
        return db.sql(FIELDS + ",p.body,s.slug as published_slug,s.published_at " + FROM + " and p.id=?")
                .params(site, id).query(Page.class).optional().orElseThrow(ApiErrors::missing);
    }

    // Serialise mutations and reject edits made against an outdated revision.
    private void lock(UUID site, UUID id, Long expected) {
        Long actual = db.sql("select version from cms.page where site_id=? and id=? for update")
                .params(site, id).query(Long.class).optional().orElseThrow(ApiErrors::missing);
        if (!actual.equals(expected)) {
            throw ApiErrors.conflict("Verzija se promijenila. Kopiraj svoj tekst pa ponovo otvori stranicu.");
        }
    }

    private void publish(UUID site, UUID id, String body) {
        if (body.isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Dodaj sadržaj prije objave.");
        db.sql("""
                insert into cms.publication(site_id,page_id,title,slug,body,version)
                select site_id,id,title,slug,body,version from cms.page where site_id=? and id=?
                on conflict(page_id) do update set title=excluded.title, slug=excluded.slug,
                    body=excluded.body, version=excluded.version, published_at=now()
                """).params(site, id).update();
    }
}
