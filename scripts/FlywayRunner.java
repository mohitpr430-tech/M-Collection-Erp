import org.flywaydb.core.Flyway;

import java.sql.DriverManager;

/** Standalone migration runner for local verification (no Spring context). */
public class FlywayRunner {
    public static void main(String[] args) throws Exception {
        String url = System.getProperty("db.url", "jdbc:postgresql://127.0.0.1:55432/mcollection_erp");
        String user = System.getProperty("db.user", "erp");
        String pass = System.getProperty("db.pass", "erp");
        String locations = System.getProperty("flyway.locations",
                "filesystem:" + System.getProperty("user.dir") + "/backend/src/main/resources/db/migration");
        Flyway flyway = Flyway.configure()
                .dataSource(url, user, pass)
                .locations(locations.split(","))
                .cleanDisabled(false)
                .load();
        var result = flyway.migrate();
        System.out.println("MIGRATIONS APPLIED: " + result.migrationsExecuted);
        try (var c = DriverManager.getConnection(url, user, pass);
             var st = c.createStatement();
             var rs = st.executeQuery("SELECT count(*) FROM information_schema.tables WHERE table_schema='public'")) {
            rs.next();
            System.out.println("PUBLIC TABLES: " + rs.getInt(1));
        }
    }
}
