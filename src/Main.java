
import java.sql.*;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Scanner;
 
public class Main {
 
    static String rp(double nilai) {
        DecimalFormatSymbols sym = new DecimalFormatSymbols();
        sym.setGroupingSeparator('.');
        return "Rp " + new DecimalFormat("#,##0", sym).format(nilai);
    }
 
    // simpan barang baru / update kalau ID sudah ada
    static void simpanBarang(Connection conn, Barang b) throws SQLException {
        String sql = "INSERT INTO barang (id_barang, nama_barang, harga, stok) VALUES (?,?,?,?) "
                   + "ON DUPLICATE KEY UPDATE nama_barang=VALUES(nama_barang), harga=VALUES(harga), stok=VALUES(stok)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, b.getIdBarang());
            ps.setString(2, b.getNamaBarang());
            ps.setDouble(3, b.getHarga());
            ps.setInt(4, b.getStok());
            ps.executeUpdate();
        }
    }
 
    static Barang ambilBarang(Connection conn, String id) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT * FROM barang WHERE id_barang=?")) {
            ps.setString(1, id);
            ResultSet rs = ps.executeQuery();
            if (rs.next()) {
                return new Barang(rs.getString("id_barang"), rs.getString("nama_barang"),
                                  rs.getDouble("harga"), rs.getInt("stok"));
            }
        }
        return null;
    }
 
    static void updateStok(Connection conn, Barang b) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("UPDATE barang SET stok=? WHERE id_barang=?")) {
            ps.setInt(1, b.getStok());
            ps.setString(2, b.getIdBarang());
            ps.executeUpdate();
        }
    }
 
    public static void main(String[] args) {
        Scanner sc = new Scanner(System.in);
        Connection conn = KoneksiDB.getConnection();
        if (conn == null) return;
 
        try {
            // ===== 1. INPUT DATA BARANG =====
            System.out.println("=== INPUT DATA BARANG ===");
            System.out.print("ID Barang   : ");
            String id = sc.nextLine();
            System.out.print("Nama Barang : ");
            String nama = sc.nextLine();
            System.out.print("Harga       : ");
            double harga = Double.parseDouble(sc.nextLine());
            System.out.print("Stok        : ");
            int stok = Integer.parseInt(sc.nextLine());
 
            Barang aqua = new Barang(id, nama, harga, stok);
            simpanBarang(conn, aqua);
            System.out.println("Data barang berhasil disimpan!");
 
            // ===== 2. TRANSAKSI PENJUALAN =====
            System.out.println();
            System.out.println("=== TRANSAKSI PENJUALAN ===");
            System.out.print("Kode Member (kosong jika non-member): ");
            String kodeMember = sc.nextLine().trim();
            boolean member = !kodeMember.isEmpty();
  
            System.out.print("Pilih Paket Bundling? (Y/T): ");
            boolean bundling = sc.nextLine().trim().equalsIgnoreCase("Y");
 
            Barang[] item;
            int[] qty;
            String namaItem;
            double total;
 
            if (bundling) {
                System.out.println("Pilih Paket: 1. Hemat Sehat (Aqua + Roti) - Rp 8.000");
                System.out.print("Pilihan     : ");
                sc.nextLine();
                Barang roti = ambilBarang(conn, "BRG002");
                if (roti == null) {
                    System.out.println("Data Roti (BRG002) belum ada di database!");
                    return;
                }
                item = new Barang[]{aqua, roti};
                qty = new int[]{1, 1};
                namaItem = "Hemat Sehat (Aqua + Roti) x 1";
                total = 8000;
            } else {
                System.out.print("ID Barang   : ");
                Barang b = ambilBarang(conn, sc.nextLine().trim());
                if (b == null) {
                    System.out.println("Barang tidak ditemukan!");
                    return;
                }
                System.out.print("Jumlah      : ");
                int jml = Integer.parseInt(sc.nextLine());
                item = new Barang[]{b};
                qty = new int[]{jml};
                namaItem = b.getNamaBarang() + " x " + jml;
                total = b.getHarga() * jml;
            }
 
            double diskon = member ? total * 0.10 : 0;
            double bayar = total - diskon;
 
            System.out.println("Total Belanja  : " + rp(total));
            System.out.println("Diskon Member  : " + rp(diskon));
            System.out.println("Total Bayar    : " + rp(bayar));
            System.out.println("Metode Bayar   : Tunai");
 
            // ===== SIMPAN KE DATABASE =====
            conn.setAutoCommit(false);
            try {
                // kurangi stok (lempar exception kalau stok kurang)
                for (int i = 0; i < item.length; i++) {
                    item[i].kurangiStok(qty[i]);
                    updateStok(conn, item[i]);
                }
 
                // buat kode transaksi: TRS001, TRS002, ...
                int urut = 1;
                try (Statement st = conn.createStatement();
                     ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM transaksi")) {
                    if (rs.next()) urut = rs.getInt(1) + 1;
                }
                String kode = String.format("TRS%03d", urut);
                LocalDateTime now = LocalDateTime.now();
 
                int idTrx;
                String sqlTrx = "INSERT INTO transaksi (kode_transaksi, tanggal, total, diskon, total_bayar, metode_pembayaran, status_member) VALUES (?,?,?,?,?,?,?)";
                try (PreparedStatement ps = conn.prepareStatement(sqlTrx, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setString(1, kode);
                    ps.setTimestamp(2, Timestamp.valueOf(now));
                    ps.setDouble(3, total);
                    ps.setDouble(4, diskon);
                    ps.setDouble(5, bayar);
                    ps.setString(6, "Tunai");
                    ps.setString(7, member ? "MEMBER" : "NON-MEMBER");
                    ps.executeUpdate();
                    ResultSet keys = ps.getGeneratedKeys();
                    keys.next();
                    idTrx = keys.getInt(1);
                }
 
                String sqlDet = "INSERT INTO detail_transaksi (id_transaksi, id_barang, jumlah, harga, subtotal) VALUES (?,?,?,?,?)";
                try (PreparedStatement ps = conn.prepareStatement(sqlDet)) {
                    for (int i = 0; i < item.length; i++) {
                        ps.setInt(1, idTrx);
                        ps.setString(2, item[i].getIdBarang());
                        ps.setInt(3, qty[i]);
                        ps.setDouble(4, item[i].getHarga());
                        ps.setDouble(5, item[i].getHarga() * qty[i]);
                        ps.executeUpdate();
                    }
                }
                conn.commit();
 
                // ===== STRUK =====
                System.out.println();
                System.out.println("=== STRUK TRANSAKSI ===");
                System.out.println("No. Transaksi : " + kode);
                System.out.println("Tanggal       : " + now.format(DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm:ss")));
                System.out.println("Item          : " + namaItem);
                System.out.println("Total         : " + rp(total));
                System.out.println("Diskon        : " + rp(diskon));
                System.out.println("Bayar         : " + rp(bayar));
                System.out.println("Terima Kasih...!");
 
            } catch (IllegalArgumentException | SQLException e) {
                conn.rollback();
                System.out.println("Transaksi gagal: " + e.getMessage());
            }
        } catch (SQLException e) {
            System.out.println("Error database: " + e.getMessage());
        } catch (NumberFormatException e) {
            System.out.println("Input harus berupa angka!");
        }
    }
}
