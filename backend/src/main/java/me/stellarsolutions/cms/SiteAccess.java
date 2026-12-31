package me.stellarsolutions.cms;

import java.security.Principal;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class SiteAccess {
    record Site(UUID id, String name, @Schema(allowableValues={"OWNER","EDITOR"}) String role) {}

    private final JdbcClient db;

    SiteAccess(JdbcClient db) {
        this.db = db;
    }

    static UUID user(Principal principal) {
        return UUID.fromString(principal.getName());
    }

    String member(UUID site, Principal principal) {
        return db.sql("select role from cms.membership where site_id=? and user_id=?")
                .params(site, user(principal)).query(String.class).optional().orElseThrow(ApiErrors::missing);
    }

    void owner(UUID site, Principal principal) {
        if (!member(site, principal).equals("OWNER")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Ova radnja je dostupna samo vlasniku sajta.");
        }
    }

    @Transactional
    Site create(String name, UUID user) {
        UUID id = db.sql("insert into cms.site(name) values (?) returning id")
                .param(name.strip()).query(UUID.class).single();
        db.sql("insert into cms.membership(site_id,user_id,role) values (?,?,'OWNER')")
                .params(id, user).update();
        return new Site(id, name.strip(), "OWNER");
    }
}
