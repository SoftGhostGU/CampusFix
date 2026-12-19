package campus.config;

import org.springframework.boot.autoconfigure.flyway.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration
public class MigrationConfig {
    @Bean
    FlywayMigrationStrategy migrateCampusFix() {
        return flyway -> {
            var db = new JdbcTemplate(flyway.getConfiguration().getDataSource());
            // Adopt a pre-Flyway CampusFix database only. Never auto-baseline an unrelated schema.
            Integer existing = db.queryForObject("""
                    select count(*) from information_schema.tables
                    where table_schema=database() and table_name in ('users','repair_orders','order_logs','order_reviews')
                    """, Integer.class);
            if (existing == 4 && db.queryForObject("""
                    select count(*) from information_schema.tables
                    where table_schema=database() and table_name='flyway_schema_history'
                    """, Integer.class) == 0) flyway.baseline();
            flyway.migrate();
        };
    }
}
