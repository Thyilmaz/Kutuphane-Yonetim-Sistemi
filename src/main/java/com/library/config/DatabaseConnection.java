package com.library.config;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

public class DatabaseConnection {
    private static DatabaseConnection instance;
    private Connection connection;
    private static final String URL = "jdbc:sqlite:library.db";

    private DatabaseConnection() {
        try {
            connection = DriverManager.getConnection(URL);
            initDatabase();
        } catch (SQLException e) {
            throw new RuntimeException("Veritabanı bağlantı hatası: " + e.getMessage());
        }
    }

    public static synchronized DatabaseConnection getInstance() {
        if (instance == null) {
            instance = new DatabaseConnection();
        }
        return instance;
    }

    public Connection getConnection() {
        return connection;
    }

    private void initDatabase() throws SQLException {
        try (Statement stmt = connection.createStatement()) {
            // Kullanıcılar tablosu
            stmt.execute("""
                CREATE TABLE IF NOT EXISTS users (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    user_number TEXT UNIQUE NOT NULL,
                    full_name TEXT NOT NULL,
                    email TEXT UNIQUE NOT NULL,
                    phone TEXT,
                    password TEXT NOT NULL,
                    role TEXT NOT NULL
                )
            """);

            // Kitap Katalog tablosu
            stmt.execute("""
                CREATE TABLE IF NOT EXISTS books (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    isbn TEXT UNIQUE NOT NULL,
                    title TEXT NOT NULL,
                    author TEXT NOT NULL,
                    publisher TEXT,
                    publish_year INTEGER,
                    category TEXT,
                    shelf_location TEXT
                )
            """);

            // Fiziksel Kitap Kopyaları tablosu
            stmt.execute("""
                CREATE TABLE IF NOT EXISTS book_copies (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    book_id INTEGER NOT NULL,
                    barcode TEXT UNIQUE NOT NULL,
                    status TEXT NOT NULL,
                    FOREIGN KEY (book_id) REFERENCES books(id)
                )
            """);

            // Ödünç / İade tablosu
            stmt.execute("""
                CREATE TABLE IF NOT EXISTS loans (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    user_id INTEGER NOT NULL,
                    copy_id INTEGER NOT NULL,
                    borrow_date TEXT NOT NULL,
                    due_date TEXT NOT NULL,
                    return_date TEXT,
                    fine_amount REAL DEFAULT 0,
                    FOREIGN KEY (user_id) REFERENCES users(id),
                    FOREIGN KEY (copy_id) REFERENCES book_copies(id)
                )
            """);

            // Rezervasyon tablosu
            stmt.execute("""
                CREATE TABLE IF NOT EXISTS reservations (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    user_id INTEGER NOT NULL,
                    book_id INTEGER NOT NULL,
                    assigned_copy_id INTEGER,
                    request_date TEXT NOT NULL,
                    status TEXT NOT NULL,
                    FOREIGN KEY (user_id) REFERENCES users(id),
                    FOREIGN KEY (book_id) REFERENCES books(id)
                )
            """);

            // Bildirimler tablosu
            stmt.execute("""
                CREATE TABLE IF NOT EXISTS notifications (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    user_id INTEGER NOT NULL,
                    type TEXT NOT NULL,
                    message TEXT NOT NULL,
                    created_at TEXT NOT NULL,
                    is_read INTEGER DEFAULT 0,
                    FOREIGN KEY (user_id) REFERENCES users(id)
                )
            """);

            // Sistem Ayarları tablosu
            stmt.execute("""
                CREATE TABLE IF NOT EXISTS system_settings (
                    id INTEGER PRIMARY KEY CHECK (id = 1),
                    max_borrow_limit INTEGER DEFAULT 3,
                    loan_duration_days INTEGER DEFAULT 14,
                    daily_fine_rate REAL DEFAULT 5.0
                )
            """);

            // Varsayılan sistem ayarları
            stmt.execute("""
                INSERT OR IGNORE INTO system_settings (id, max_borrow_limit, loan_duration_days, daily_fine_rate)
                VALUES (1, 3, 14, 5.0)
            """);

            // Giriş için temel hesaplar (Yönetici, Personel, Üye)
            stmt.execute("""
                INSERT OR IGNORE INTO users (user_number, full_name, email, phone, password, role)
                VALUES ('A001', 'Sistem Yöneticisi', 'yonetici@klu.edu.tr', '05550001122', '1234', 'ADMIN')
            """);
            stmt.execute("""
                INSERT OR IGNORE INTO users (user_number, full_name, email, phone, password, role)
                VALUES ('P001', 'Kütüphane Personeli', 'admin@klu.edu.tr', '05551112233', '1234', 'STAFF')
            """);
            stmt.execute("""
                INSERT OR IGNORE INTO users (user_number, full_name, email, phone, password, role)
                VALUES ('U001', 'Örnek Üye', 'uye@klu.edu.tr', '05554445566', '1234', 'MEMBER')
            """);
        }
    }
}