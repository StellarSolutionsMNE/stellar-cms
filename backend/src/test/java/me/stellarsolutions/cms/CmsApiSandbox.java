package me.stellarsolutions.cms;

import java.io.IOException;
import java.nio.file.Files;
import java.sql.SQLException;
import java.util.UUID;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.event.ContextClosedEvent;

/** Disposable database for HTTP tests and the standalone Postman sandbox. Test classpath only. */
public final class CmsApiSandbox implements ApplicationContextInitializer<ConfigurableApplicationContext> {
    public static void main(String[] args) {
        new SpringApplicationBuilder(CmsApplication.class)
                .initializers(new CmsApiSandbox())
                .run("--server.port=18081", "--cms.api-docs=true");
    }

    @Override
    public void initialize(ConfigurableApplicationContext context) {
        try {
            EmbeddedPostgres pg = start();
            context.addApplicationListener(event -> {
                if (event instanceof ContextClosedEvent closed && closed.getApplicationContext() == context) {
                    try {
                        pg.close();
                    } catch (IOException ex) {
                        throw new IllegalStateException("Could not stop test PostgreSQL", ex);
                    }
                }
            });
            String owner = UUID.randomUUID().toString();
            String app = UUID.randomUUID().toString();
            bootstrap(pg, owner, app);
            String jdbc = "jdbc:postgresql://127.0.0.1:" + pg.getPort() + "/stellar_cms?currentSchema=cms";
            // Override both connections, even when a developer has CMS_DB_* in their environment.
            TestPropertyValues.of(
                    "spring.datasource.url=" + jdbc, "spring.flyway.url=" + jdbc,
                    "spring.datasource.username=stellar_cms_app", "spring.datasource.password=" + app,
                    "spring.flyway.user=stellar_cms_owner", "spring.flyway.password=" + owner,
                    "server.address=127.0.0.1", "server.servlet.session.cookie.secure=false",
                    "server.servlet.session.cookie.name=STELLAR_CMS_TEST", "cms.signup-enabled=true"
            ).applyTo(context);
            // The collection checks this marker before sending any mutation.
            Filter marker = (request, response, chain) -> {
                ((HttpServletResponse) response).setHeader("X-Stellar-CMS-Sandbox", "temporary");
                chain.doFilter(request, response);
            };
            context.getBeanFactory().registerSingleton("cmsSandboxMarker", marker);
        } catch (IOException | SQLException e) {
            throw new IllegalStateException("Could not create isolated CMS test database", e);
        }
    }

    private static EmbeddedPostgres start() throws IOException {
        String password = UUID.randomUUID().toString();
        var file = Files.createTempFile("cms-pg-", ".txt");
        try {
            Files.writeString(file, password + "\n");
            return EmbeddedPostgres.builder()
                    .setLocaleConfig("auth", "scram-sha-256")
                    .setLocaleConfig("pwfile", file.toAbsolutePath().toString())
                    .setConnectConfig("password", password)
                    .setServerConfig("listen_addresses", "127.0.0.1")
                    .setServerConfig("unix_socket_directories", "")
                    .setServerConfig("cluster_name", "stellar_cms")
                    .start();
        } finally {
            Files.deleteIfExists(file);
        }
    }

    private static void bootstrap(EmbeddedPostgres pg, String owner, String app) throws SQLException {
        // Only process-generated UUIDs are interpolated. No credentials or SQL come from the user.
        try (var connection = pg.getPostgresDatabase().getConnection(); var sql = connection.createStatement()) {
            sql.execute("CREATE ROLE stellar_cms_owner LOGIN PASSWORD '" + owner + "'");
            sql.execute("CREATE ROLE stellar_cms_app LOGIN PASSWORD '" + app + "'");
            sql.execute("CREATE DATABASE stellar_cms OWNER stellar_cms_owner");
            sql.execute("REVOKE ALL ON DATABASE stellar_cms FROM PUBLIC");
            sql.execute("GRANT CONNECT ON DATABASE stellar_cms TO stellar_cms_app");
        }
        try (var connection = pg.getDatabase("postgres", "stellar_cms").getConnection();
             var sql = connection.createStatement()) {
            sql.execute("REVOKE ALL ON SCHEMA public FROM PUBLIC");
            sql.execute("CREATE SCHEMA cms AUTHORIZATION stellar_cms_owner");
            sql.execute("GRANT USAGE ON SCHEMA cms TO stellar_cms_app");
        }
    }
}
