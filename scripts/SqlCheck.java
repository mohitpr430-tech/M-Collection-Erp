import java.sql.DriverManager;
import java.nio.file.Files;
import java.nio.file.Path;

/** Run a SQL script (statements separated by ';;') and print result rows. */
public class SqlCheck {
    public static void main(String[] args) throws Exception {
        String url = System.getProperty("db.url", "jdbc:postgresql://127.0.0.1:55432/mcollection_erp");
        String sql = Files.readString(Path.of(args[0]));
        try (var c = DriverManager.getConnection(url, "erp", "erp"); var st = c.createStatement()) {
            for (String part : sql.split(";;")) {
                if (part.isBlank()) continue;
                boolean hasRs = st.execute(part.trim());
                if (hasRs) {
                    var rs = st.getResultSet();
                    int cols = rs.getMetaData().getColumnCount();
                    StringBuilder head = new StringBuilder();
                    for (int i = 1; i <= cols; i++) head.append(rs.getMetaData().getColumnLabel(i)).append(" | ");
                    System.out.println(head);
                    while (rs.next()) {
                        StringBuilder row = new StringBuilder();
                        for (int i = 1; i <= cols; i++) row.append(rs.getString(i)).append(" | ");
                        System.out.println(row);
                    }
                    System.out.println("--");
                } else {
                    System.out.println("UPDATE count = " + st.getUpdateCount());
                }
            }
        }
    }
}
