import java.sql.*;

/** Creates the mcollection_erp database if missing. Run via java single-file launch:
 *  java -cp .tools/dl/postgresql-jdbc.jar scripts/DbAdmin.java [create|check] */
public class DbAdmin {
    public static void main(String[] args) throws Exception {
        String url = System.getProperty("db.url", "jdbc:postgresql://127.0.0.1:55432/postgres");
        String user = System.getProperty("db.user", "erp");
        String pass = System.getProperty("db.pass", "erp");
        String dbName = System.getProperty("db.name", "mcollection_erp");
        try (Connection c = DriverManager.getConnection(url, user, pass)) {
            boolean exists;
            try (Statement st = c.createStatement();
                 ResultSet rs = st.executeQuery("SELECT 1 FROM pg_database WHERE datname='" + dbName + "'")) {
                exists = rs.next();
            }
            if (args.length > 0 && args[0].equals("drop")) {
                try (Statement st = c.createStatement()) {
                    st.execute("DROP DATABASE IF EXISTS " + dbName + " WITH (FORCE)");
                }
                System.out.println("DROPPED " + dbName);
                return;
            }
            if (!exists && (args.length == 0 || args[0].equals("create"))) {
                try (Statement st = c.createStatement()) {
                    st.execute("CREATE DATABASE " + dbName);
                }
                System.out.println("CREATED " + dbName);
            }
            System.out.println("EXISTS=" + exists + " server=" + c.getMetaData().getDatabaseProductVersion());
        }
    }
}
