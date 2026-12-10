package com.iticbcnbanc;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.Scanner;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.pool.HikariPool.PoolInitializationException;

public class Main {

    public static void main(String[] args) {
        Properties p = new Properties();
        try {
            p.load(Files.newBufferedReader(Path.of("simplebanc", "src", "main", "resources", "conn.properties")));
        } catch (IOException e) {
            e.printStackTrace();
            return;
        }
        
        // parametria de la connexió
        HikariConfig hkcfg = new HikariConfig();
        hkcfg.setJdbcUrl(p.getProperty("DB_URL"));
        hkcfg.setUsername(p.getProperty("DB_USER"));
        hkcfg.setPassword(p.getProperty("DB_PASSWORD"));
        hkcfg.setMaximumPoolSize(Integer.parseInt(p.getProperty("DB_MAX_POOL", "5")));

        // iniciem el datasource i controlem excepcions
        try (HikariDataSource hkds = new HikariDataSource(hkcfg)) {
            // connectem la base de dades
            try (Connection cnn = hkds.getConnection()) {
                System.out.println("Connectat!");

                // Statements con importe >= cantidad indicada
                double importMinim = 100.0;
                for (String linia : readStatementsByMinAmount(cnn, importMinim)) {
                    System.out.println(linia);
                }

                // Pedir datos de cliente, comprobar si existe e insertar con transacción
                List<String> dadesClient = demanarDadesClient();
                inserirClient(cnn, dadesClient);

            } catch (SQLException e) {
                System.out.println("No connectat!");
                e.printStackTrace();
            }
        } catch (PoolInitializationException e) {
            System.out.println("No s'ha pogut connectar a la base de dades: " + e.getMessage());
        }
    }

    public static List<String> readStatementsByMinAmount(Connection conn, double quantitat) throws SQLException {
        List<String> resultats = new ArrayList<>();
        String query = "SELECT * FROM statements WHERE import >= ?";

        try (PreparedStatement ps = conn.prepareStatement(query)) {
            ps.setDouble(1, quantitat);

            try (ResultSet rs = ps.executeQuery()) {
                ResultSetMetaData meta = rs.getMetaData();
                String header = String.join(";",
                        meta.getColumnName(1),
                        meta.getColumnName(3),
                        meta.getColumnName(8),
                        meta.getColumnName(10));
                resultats.add(header);

                while (rs.next()) {
                    String fila = String.join(";",
                            rs.getString(1),
                            rs.getString(3),
                            rs.getString(8),
                            rs.getString(10));
                    resultats.add(fila);
                }
            }
        }
        return resultats;
    }

    public static List<String> demanarDadesClient() {
        Scanner sc = new Scanner(System.in);
        List<String> dadesClient = new ArrayList<>();

        System.out.print("Introdueix el nom: ");
        dadesClient.add(sc.nextLine().trim());

        System.out.print("Introdueix els cognoms: ");
        dadesClient.add(sc.nextLine().trim());

        System.out.print("Introdueix l'id_fiscal: ");
        dadesClient.add(sc.nextLine().trim());

        return dadesClient;
    }

    public static boolean existeixClient(Connection conn, String idFiscal) throws SQLException {
        String checkQuery = "SELECT 1 FROM clients WHERE id_fiscal = ?";
        try (PreparedStatement psCheck = conn.prepareStatement(checkQuery)) {
            psCheck.setString(1, idFiscal);
            try (ResultSet rs = psCheck.executeQuery()) {
                return rs.next();
            }
        }
    }

    public static boolean inserirClient(Connection conn, List<String> dadesClient) throws SQLException {
        if (dadesClient == null || dadesClient.size() < 3) {
            throw new IllegalArgumentException("Calen 3 dades: nom, cognoms i id_fiscal.");
        }

        String nom = dadesClient.get(0);
        String cognoms = dadesClient.get(1);
        String idFiscal = dadesClient.get(2);

        boolean autoCommitOriginal = conn.getAutoCommit();
        conn.setAutoCommit(false);

        try {
            if (existeixClient(conn, idFiscal)) {
                System.out.println("El client amb id_fiscal '" + idFiscal + "' ja existeix. No s'ha inserit.");
                conn.rollback();
                return false;
            }

            String insertQuery = "INSERT INTO clients (nom, cognoms, id_fiscal) VALUES (?,?,?)";
            try (PreparedStatement psInsert = conn.prepareStatement(insertQuery)) {
                psInsert.setString(1, nom);
                psInsert.setString(2, cognoms);
                psInsert.setString(3, idFiscal);

                int filesAfectades = psInsert.executeUpdate();
                conn.commit();
                System.out.println("Client inserit correctament. Files afectades: " + filesAfectades);
                return filesAfectades > 0;
            }
        } catch (SQLException e) {
            try {
                conn.rollback();
                System.out.println("S'ha fet rollback per un error durant la inserció.");
            } catch (SQLException rollbackEx) {
                e.addSuppressed(rollbackEx);
            }
            throw e;
        } finally {
            conn.setAutoCommit(autoCommitOriginal);
        }
    }
}