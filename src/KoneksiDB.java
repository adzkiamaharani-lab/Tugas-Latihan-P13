
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
 
public class KoneksiDB {
    private static Connection conn;
 
    public static Connection getConnection() {
        try {
            if (conn == null || conn.isClosed()) {
                conn = DriverManager.getConnection(
                    "jdbc:mysql://localhost:3306/db_minimarket",
                    "root", "");
            }
            return conn;
        } catch (SQLException e) {
            System.out.println("Koneksi DB gagal: " + e.getMessage());
            return null;
        }
    }
}
 

