package me.stellarsolutions.cms;

import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;

@SpringBootApplication
public class CmsApplication {
    public static void main(String[] args) {
        SpringApplication.run(CmsApplication.class, args);
    }

    @Bean
    ApplicationRunner checkApplicationAccount(JdbcClient db) {
        // Flyway uses its own login. Check the restricted account on startup as well.
        return args -> db.sql("select exists (select 1 from cms.site)").query(Boolean.class).single();
    }
}
