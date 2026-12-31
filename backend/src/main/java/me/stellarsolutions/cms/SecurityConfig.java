package me.stellarsolutions.cms;

import java.io.IOException;
import java.util.Locale;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
class SecurityConfig {
    private static final String[] DOCS = {
            "/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs", "/v3/api-docs/**", "/v3/api-docs.yaml"
    };

    @Bean
    PasswordEncoder passwords() {
        return new Pbkdf2PasswordEncoder("", 16, 600_000,
                Pbkdf2PasswordEncoder.SecretKeyFactoryAlgorithm.PBKDF2WithHmacSHA256);
    }

    @Bean
    UserDetailsService accounts(JdbcClient db) {
        return email -> db.sql("select id, password_hash from cms.account where email=?")
                .param(normalize(email))
                .query((rs, n) -> User.withUsername(rs.getString("id"))
                        .password(rs.getString("password_hash")).roles("USER").build())
                .optional().orElseThrow(() -> new UsernameNotFoundException("Unknown account"));
    }

    static String normalize(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    @Bean
    @Order(1)
    SecurityFilterChain apiDocumentationChain(HttpSecurity http,
            @Value("${cms.api-docs}") boolean enabled) throws Exception {
        http.securityMatcher(DOCS)
            .authorizeHttpRequests(auth -> {
                if (enabled) auth.requestMatchers(HttpMethod.GET, DOCS).permitAll();
                auth.anyRequest().denyAll();
            })
            .requestCache(cache -> cache.disable())
            .headers(headers -> headers.contentSecurityPolicy(csp -> csp.policyDirectives(
                    "default-src 'self'; base-uri 'none'; object-src 'none'; frame-ancestors 'none'; "
                    + "form-action 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:")));
        return http.build();
    }

    @Bean
    SecurityFilterChain web(HttpSecurity http,
            @Value("${server.servlet.session.cookie.name}") String sessionCookie) throws Exception {
        // The SPA obtains a session-bound CSRF token before the first POST and after login.
        http.authorizeHttpRequests(auth -> auth
                    .dispatcherTypeMatchers(DispatcherType.ERROR, DispatcherType.FORWARD).permitAll()
                    .requestMatchers("/webjars/swagger-ui/**").denyAll()
                    .requestMatchers(HttpMethod.GET, "/", "/index.html", "/assets/**", "/stellar.svg",
                            "/api/v1/auth/csrf", "/api/v1/delivery/**").permitAll()
                    .requestMatchers(HttpMethod.POST, "/api/v1/auth/signup", "/api/v1/auth/login").permitAll()
                    .anyRequest().authenticated())
            .requestCache(cache -> cache.disable())
            .headers(headers -> headers.contentSecurityPolicy(csp -> csp.policyDirectives(
                    "default-src 'self'; base-uri 'none'; object-src 'none'; frame-ancestors 'none'; form-action 'self'")))
            .formLogin(login -> login.loginProcessingUrl("/api/v1/auth/login")
                    .usernameParameter("email")
                    .successHandler((req, res, auth) -> res.setStatus(204))
                    .failureHandler((req, res, e) -> error(res, 401, "Pogrešna e-mail adresa ili lozinka.")))
            .logout(logout -> logout.logoutUrl("/api/v1/auth/logout")
                    .deleteCookies(sessionCookie)
                    .logoutSuccessHandler((req, res, auth) -> res.setStatus(204)))
            .exceptionHandling(errors -> errors
                    .authenticationEntryPoint((req, res, e) -> error(res, 401, "Prijavi se da nastaviš."))
                    .accessDeniedHandler((req, res, e) -> error(res, 403, "Provjeri sesiju i osvježi stranicu.")));
        return http.build();
    }

    private static void error(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"message\":\"" + message + "\"}");
    }
}
