package me.stellarsolutions.cms;

import java.security.Principal;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/sites")
class SiteController {
    record NewSite(@NotBlank @Size(max=100) String name) {}
    record Address(@NotBlank @Email @Size(max=254) String email) {}
    record Member(UUID id, String displayName, String email, String role) {}

    private final SiteAccess sites;
    private final JdbcClient db;

    SiteController(SiteAccess sites, JdbcClient db) {
        this.sites = sites;
        this.db = db;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    SiteAccess.Site create(@Valid @RequestBody NewSite input, Principal principal) {
        return sites.create(input.name(), SiteAccess.user(principal));
    }

    @GetMapping("/{site}/members")
    List<Member> members(@PathVariable UUID site, Principal principal) {
        sites.owner(site, principal);
        return db.sql("""
                select a.id,a.display_name,a.email,m.role from cms.membership m
                join cms.account a on a.id=m.user_id
                where m.site_id=? order by m.role desc,a.display_name
                """).param(site).query(Member.class).list();
    }

    @PostMapping("/{site}/members")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    void addEditor(@PathVariable UUID site, @Valid @RequestBody Address input, Principal principal) {
        sites.owner(site, principal);
        UUID user = db.sql("select id from cms.account where email=?")
                .param(SecurityConfig.normalize(input.email())).query(UUID.class).optional()
                .orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Korisnik se prvo mora registrovati."));
        try {
            db.sql("insert into cms.membership(site_id,user_id,role) values (?,?,'EDITOR')")
                    .params(site, user).update();
        } catch (DuplicateKeyException e) {
            throw ApiErrors.conflict("Korisnik je već član ovog sajta.");
        }
    }

    @DeleteMapping("/{site}/members/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    void remove(@PathVariable UUID site, @PathVariable UUID id, Principal principal) {
        sites.owner(site, principal);
        if (db.sql("delete from cms.membership where site_id=? and user_id=? and role='EDITOR'")
                .params(site, id).update() != 1) throw ApiErrors.missing();
    }
}
