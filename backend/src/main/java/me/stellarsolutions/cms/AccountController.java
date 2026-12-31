package me.stellarsolutions.cms;

import java.security.Principal;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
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

@Tag(name = "Nalog")
@RestController
@RequestMapping("/api/v1/auth")
class AccountController {
    record Signup(@Schema(example="Ana") @NotBlank @Size(max=80) String displayName,
                  @Schema(example="ana@example.test") @NotBlank @Email @Size(max=254) String email,
                  @Schema(format="password", accessMode=Schema.AccessMode.WRITE_ONLY)
                  @NotBlank @Size(min=12, max=128) String password,
                  @Schema(example="Moj sajt") @NotBlank @Size(max=100) String siteName) {}
    record SessionInfo(String token, String header, boolean signupEnabled, boolean signedIn) {}
    record AccountInfo(Profile user, List<SiteAccess.Site> sites) {}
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

    @Operation(operationId = "sessionInfo", summary = "Provjeri sesiju i preuzmi CSRF token",
            description = "Zadrži kolačić. Šalji token u zaglavlju iz polja header. Obnovi ga poslije prijave i odjave.")
    @GetMapping("/csrf")
    SessionInfo csrf(@Parameter(hidden=true) CsrfToken token, Principal principal) {
        return new SessionInfo(token.getToken(), token.getHeaderName(), signupEnabled, principal != null);
    }

    @Operation(operationId = "signup", summary = "Registruj vlasnika i prvi sajt",
            description = "Potrebna je otvorena registracija. Poslije registracije prijavi se posebno.")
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

    @Operation(operationId = "currentAccount", summary = "Prikaži profil i moje sajtove",
            description = "Svaki sajt sadrži svoju ulogu OWNER ili EDITOR. Koristi sites[].id za parametar site.")
    @GetMapping("/me")
    AccountInfo me(Principal principal) {
        UUID user = SiteAccess.user(principal);
        var profile = db.sql("select id,display_name,email from cms.account where id=?")
                .param(user).query(Profile.class).single();
        var sites = db.sql("""
                select s.id,s.name,m.role from cms.site s
                join cms.membership m on m.site_id=s.id
                where m.user_id=? order by s.created_at, s.id
                """).param(user).query(SiteAccess.Site.class).list();
        return new AccountInfo(profile, sites);
    }
}
