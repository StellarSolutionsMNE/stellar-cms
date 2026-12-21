package me.stellarsolutions.cms;

import java.security.Principal;
import java.util.Map;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/auth")
class AccountController {
    record Signup(@NotBlank @Size(max=80) String displayName,
                  @NotBlank @Email @Size(max=254) String email,
                  @NotBlank @Size(min=12, max=128) String password,
                  @NotBlank @Size(max=100) String siteName) {}
    record Profile(UUID id, String displayName, String email) {}

    private final JdbcClient db;
    private final SiteAccess sites;
    private final PasswordEncoder passwords;
    private final boolean signupEnabled;

    AccountController(JdbcClient db, SiteAccess sites, PasswordEncoder passwords,
                      @Value("${cms.signup-enabled}") boolean signupEnabled) {
        this.db = db;
        this.sites = sites;
        this.passwords = passwords;
        this.signupEnabled = signupEnabled;
    }

    @GetMapping("/csrf")
    Map<String, Object> csrf(CsrfToken token, Principal principal) {
        return Map.of("token", token.getToken(), "header", token.getHeaderName(), "signupEnabled", signupEnabled, "signedIn", principal != null);
    }

    @PostMapping("/signup")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    void signup(@Valid @RequestBody Signup in) {
        if (!signupEnabled) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Registracija je zatvorena.");
        }
        UUID user;
        try {
            user = db.sql("insert into cms.account(display_name,email,password_hash) values (?,?,?) returning id")
                    .params(in.displayName().strip(), SecurityConfig.normalize(in.email()), passwords.encode(in.password()))
                    .query(UUID.class).single();
        } catch (DuplicateKeyException ex) {
            throw ApiErrors.conflict("Nalog s tom e-mail adresom već postoji.");
        }
        sites.create(in.siteName(), user);
    }

    @GetMapping("/me")
    Map<String, Object> me(Principal principal) {
        UUID user = SiteAccess.user(principal);
        var profile = db.sql("select id,display_name,email from cms.account where id=?")
                .param(user).query(Profile.class).single();
        var sites = db.sql("""
                select s.id,s.name,m.role from cms.site s
                join cms.membership m on m.site_id=s.id
                where m.user_id=? order by s.created_at, s.id
                """).param(user).query(SiteAccess.Site.class).list();
        return Map.of("user", profile, "sites", sites);
    }
}
