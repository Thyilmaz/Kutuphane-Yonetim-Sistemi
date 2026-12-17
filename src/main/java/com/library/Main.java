package com.library;

import com.library.config.DatabaseConnection;
import com.library.model.BaseUser;
import com.library.pattern.facade.LibraryFacade;
import com.library.pattern.factory.UserFactory;
import javafx.application.Application;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

public class Main extends Application {
    private Stage primaryStage;
    private Connection conn;
    private LibraryFacade facade;

    @Override
    public void start(Stage stage) {
        this.primaryStage = stage;
        this.conn = DatabaseConnection.getInstance().getConnection();
        this.facade = new LibraryFacade();

        primaryStage.setTitle("Kütüphane Yönetim Sistemi (PRJ-1)");
        showLoginScreen();
    }

    private String generateNextUserNumber(String role) {
        String prefix = switch (role.toUpperCase()) {
            case "STAFF" -> "P";
            case "ADMIN" -> "A";
            default -> "U";
        };
        int maxNum = 0;
        // role'e göre değil, prefix'e (P, A, U) göre TÜM kullanıcılarda en yüksek numarayı bul
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT user_number FROM users WHERE user_number LIKE ?")) {
            ps.setString(1, prefix + "%");
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                String numStr = rs.getString("user_number");
                if (numStr != null && numStr.startsWith(prefix)) {
                    try {
                        int val = Integer.parseInt(numStr.substring(1));
                        if (val > maxNum) maxNum = val;
                    } catch (NumberFormatException ignored) {}
                }
            }
        } catch (Exception ignored) {}
        return String.format("%s%03d", prefix, maxNum + 1);
    }
    // 1. GİRİŞ EKRANI
    private void showLoginScreen() {
        Label title = new Label("Kütüphane Yönetim Sistemi");
        title.setStyle("-fx-font-size: 20px; -fx-font-weight: bold;");

        TextField txtUser = new TextField();
        txtUser.setPromptText("Kullanıcı No veya E-posta (A001, P001, U001)");

        PasswordField txtPass = new PasswordField();
        txtPass.setPromptText("Şifre (Varsayılan: 1234)");

        Button btnLogin = new Button("Giriş Yap");
        btnLogin.setMaxWidth(Double.MAX_VALUE);

        Label lblInfo = new Label("Yönetici: A001 / 1234 | Personel: P001 / 1234 | Üye: U001 / 1234");
        lblInfo.setStyle("-fx-font-size: 11px; -fx-text-fill: gray;");

        btnLogin.setOnAction(e -> {
            String input = txtUser.getText().trim();
            String pass = txtPass.getText().trim();

            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT * FROM users WHERE (user_number = ? OR email = ?) AND password = ?")) {
                ps.setString(1, input);
                ps.setString(2, input);
                ps.setString(3, pass);
                ResultSet rs = ps.executeQuery();

                if (rs.next()) {
                    String role = rs.getString("role");
                    BaseUser user = UserFactory.createUser(
                            rs.getInt("id"),
                            rs.getString("user_number"),
                            rs.getString("full_name"),
                            rs.getString("email"),
                            rs.getString("phone"),
                            role
                    );
                    showDashboard(user, role);
                } else {
                    showAlert(Alert.AlertType.ERROR, "Hata", "Kullanıcı adı/e-posta veya şifre yanlış!");
                }
            } catch (Exception ex) {
                showAlert(Alert.AlertType.ERROR, "Veritabanı Hatası", ex.getMessage());
            }
        });

        VBox root = new VBox(12, title, txtUser, txtPass, btnLogin, lblInfo);
        root.setPadding(new Insets(30));
        root.setAlignment(Pos.CENTER);
        primaryStage.setScene(new Scene(root, 460, 270));
        primaryStage.show();
    }

    // 2. ROLE GÖRE PANEL EKRANI
    private void showDashboard(BaseUser user, String actualRole) {
        boolean isAdmin = "ADMIN".equalsIgnoreCase(actualRole);
        boolean isStaff = "STAFF".equalsIgnoreCase(actualRole);
        boolean canManage = isAdmin || isStaff;

        TabPane tabs = new TabPane();
        tabs.getTabs().add(createBooksTab(user, canManage));

        if (canManage) {
            tabs.getTabs().add(createAddOrUpdateBookTab());
            tabs.getTabs().add(createCopyInventoryTab());
            tabs.getTabs().add(createMemberManagementTab(isAdmin, user.getId()));
            tabs.getTabs().add(createBorrowReturnTab());
            tabs.getTabs().add(createStaffReservationsTab());
            if (isAdmin) {
                tabs.getTabs().add(createSystemSettingsTab());
            }
        } else {
            tabs.getTabs().add(createMyLoansTab(user.getId()));
            tabs.getTabs().add(createMyReservationsTab(user.getId()));
            tabs.getTabs().add(createProfileTab(user.getId()));
        }

        Button btnLogout = new Button("Çıkış Yap");
        btnLogout.setOnAction(e -> showLoginScreen());

        String headerTitle = isAdmin ? "Yönetici Paneli - " + user.getFullName() : user.getDashboardTitle();
        HBox topBar = new HBox(10, new Label(headerTitle), new Region(), btnLogout);
        HBox.setHgrow(topBar.getChildren().get(1), Priority.ALWAYS);
        topBar.setPadding(new Insets(10));
        topBar.setAlignment(Pos.CENTER_LEFT);
        topBar.setStyle("-fx-background-color: #f0f0f0;");

        BorderPane root = new BorderPane();
        root.setTop(topBar);
        root.setCenter(tabs);

        primaryStage.setScene(new Scene(root, 980, 620));
    }

    // SEKME: Tüm Kitaplar & Arama
    private Tab createBooksTab(BaseUser user, boolean canManage) {
        Tab tab = new Tab("Kitaplar / Ara");
        tab.setClosable(false);

        TextField txtSearch = new TextField();
        txtSearch.setPromptText("Kitap adı, yazar, ISBN veya kategori ara...");
        Button btnSearch = new Button("Ara / Yenile");
        TextArea output = new TextArea();
        output.setEditable(false);
        output.setPrefHeight(300);

        Runnable loadBooks = () -> {
            String q = "%" + txtSearch.getText().trim() + "%";
            StringBuilder sb = new StringBuilder();
            String sql = """
                SELECT b.id, b.title, b.author, b.isbn, COALESCE(b.category, '-') AS category,
                       COALESCE(b.shelf_location, '-') AS shelf_location,
                       COUNT(c.id) AS total_copies,
                       SUM(CASE WHEN c.status = 'AVAILABLE' THEN 1 ELSE 0 END) AS avail_copies,
                       SUM(CASE WHEN c.status = 'BORROWED' THEN 1 ELSE 0 END) AS borrowed_copies
                FROM books b
                LEFT JOIN book_copies c ON b.id = c.book_id
                WHERE b.title LIKE ? OR b.author LIKE ? OR b.isbn LIKE ? OR COALESCE(b.category, '') LIKE ?
                GROUP BY b.id
                ORDER BY b.id DESC
            """;
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, q);
                ps.setString(2, q);
                ps.setString(3, q);
                ps.setString(4, q);
                ResultSet rs = ps.executeQuery();
                while (rs.next()) {
                    sb.append(String.format(
                            "Kitap ID: %d | %s - %s | Kategori: %s | ISBN: %s | Raf: %s | Toplam: %d | Müsait: %d | Ödünçte: %d%n",
                            rs.getInt("id"), rs.getString("title"), rs.getString("author"),
                            rs.getString("category"), rs.getString("isbn"), rs.getString("shelf_location"),
                            rs.getInt("total_copies"), rs.getInt("avail_copies"), rs.getInt("borrowed_copies")));
                }
                output.setText(sb.isEmpty() ? "Kayıtlı kitap bulunamadı." : sb.toString());
            } catch (Exception ex) {
                output.setText("Hata: " + ex.getMessage());
            }
        };

        btnSearch.setOnAction(e -> loadBooks.run());
        tab.setOnSelectionChanged(e -> { if (tab.isSelected()) loadBooks.run(); });
        loadBooks.run();

        HBox top = new HBox(8, txtSearch, btnSearch);
        HBox.setHgrow(txtSearch, Priority.ALWAYS);
        VBox box = new VBox(10, top, output);

        if (!canManage) {
            TextField txtResBookId = new TextField();
            txtResBookId.setPromptText("Rezerve edilecek Kitap ID (Örn: 1)");
            Button btnReserve = new Button("Rezervasyon Talebi Oluştur");
            btnReserve.setOnAction(e -> {
                try {
                    int bookId = Integer.parseInt(txtResBookId.getText().trim());
                    try (PreparedStatement check = conn.prepareStatement(
                            "SELECT id FROM reservations WHERE user_id = ? AND book_id = ? AND status = 'WAITING'")) {
                        check.setInt(1, user.getId());
                        check.setInt(2, bookId);
                        if (check.executeQuery().next()) {
                            showAlert(Alert.AlertType.WARNING, "Uyarı", "Bu kitap için zaten bekleyen bir rezervasyonunuz var.");
                            return;
                        }
                    }
                    try (PreparedStatement ps = conn.prepareStatement(
                            "INSERT INTO reservations (user_id, book_id, request_date, status) VALUES (?, ?, ?, 'WAITING')")) {
                        ps.setInt(1, user.getId());
                        ps.setInt(2, bookId);
                        ps.setString(3, LocalDate.now().toString());
                        ps.executeUpdate();
                    }
                    showAlert(Alert.AlertType.INFORMATION, "Başarılı", "Rezervasyon talebiniz bekleme listesine eklendi.");
                    txtResBookId.clear();
                } catch (Exception ex) {
                    showAlert(Alert.AlertType.ERROR, "Hata", ex.getMessage());
                }
            });
            box.getChildren().add(new HBox(8, txtResBookId, btnReserve));
        }

        box.setPadding(new Insets(15));
        tab.setContent(box);
        return tab;
    }

    private Tab createAddOrUpdateBookTab() {
        Tab tab = new Tab("Kitap Ekle / Güncelle");
        tab.setClosable(false);

        String[] categories = {
                "Roman", "Bilim", "Tarih", "Felsefe", "Edebiyat",
                "Bilgisayar / Yazılım", "Psikoloji", "Biyografi", "Çocuk", "Diğer"
        };

        // --- 1. YENİ KİTAP EKLEME BÖLÜMÜ (TEK KOPYA & TEK BARKOD) ---
        TextField txtIsbn = new TextField(); txtIsbn.setPromptText("ISBN");
        TextField txtTitle = new TextField(); txtTitle.setPromptText("Kitap Adı");
        TextField txtAuthor = new TextField(); txtAuthor.setPromptText("Yazar");

        ComboBox<String> cmbCategory = new ComboBox<>();
        cmbCategory.getItems().addAll(categories);
        cmbCategory.setValue("Roman");
        cmbCategory.setEditable(true);
        cmbCategory.setMaxWidth(Double.MAX_VALUE);

        TextField txtShelf = new TextField(); txtShelf.setPromptText("Raf / Bölüm");
        TextField txtBarcode = new TextField(); txtBarcode.setPromptText("Fiziksel Kopya Barkodu (Örn: B001)");

        Button btnSave = new Button("Yeni Kitap ve Kopyayı Kaydet");
        btnSave.setOnAction(e -> {
            String isbn = txtIsbn.getText().trim();
            String title = txtTitle.getText().trim();
            String barcode = txtBarcode.getText().trim();
            if (isbn.isEmpty() || title.isEmpty() || barcode.isEmpty()) {
                showAlert(Alert.AlertType.WARNING, "Eksik Bilgi", "ISBN, Kitap Adı ve Barkod zorunludur.");
                return;
            }
            try {
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO books (isbn, title, author, category, shelf_location) VALUES (?, ?, ?, ?, ?)",
                        PreparedStatement.RETURN_GENERATED_KEYS)) {
                    ps.setString(1, isbn);
                    ps.setString(2, title);
                    ps.setString(3, txtAuthor.getText().trim());
                    ps.setString(4, cmbCategory.getValue() == null ? "Diğer" : cmbCategory.getValue().trim());
                    ps.setString(5, txtShelf.getText().trim());
                    ps.executeUpdate();
                    ResultSet keys = ps.getGeneratedKeys();
                    if (keys.next()) {
                        int bookId = keys.getInt(1);
                        try (PreparedStatement ps2 = conn.prepareStatement(
                                "INSERT INTO book_copies (book_id, barcode, status) VALUES (?, ?, 'AVAILABLE')")) {
                            ps2.setInt(1, bookId);
                            ps2.setString(2, barcode);
                            ps2.executeUpdate();
                        }
                    }
                }
                showAlert(Alert.AlertType.INFORMATION, "Başarılı", "Kitap ve kopya eklendi.");
                txtIsbn.clear(); txtTitle.clear(); txtAuthor.clear();
                txtShelf.clear(); txtBarcode.clear();
            } catch (Exception ex) {
                if (ex.getMessage() != null && ex.getMessage().contains("books.isbn")) {
                    showAlert(Alert.AlertType.ERROR, "Kayıtlı ISBN",
                            "Bu ISBN zaten kayıtlı! Yeni kopya eklemek için aşağıdaki 'Mevcut Kitaba Kopya Ekle' bölümünü kullanın.");
                } else if (ex.getMessage() != null && ex.getMessage().contains("book_copies.barcode")) {
                    showAlert(Alert.AlertType.ERROR, "Kayıtlı Barkod", "Bu barkod zaten kullanılıyor! Farklı bir barkod girin.");
                } else {
                    showAlert(Alert.AlertType.ERROR, "Hata", ex.getMessage());
                }
            }
        });

        // --- 2. MEVCUT KİTAP GÜNCELLEME & TEK KOPYA EKLEME ---
        final int[] loadedBookId = {-1};

        TextField txtSearchKey = new TextField();
        txtSearchKey.setPromptText("Kitap ID veya ISBN girin...");
        Button btnLoadBook = new Button("Bilgileri Getir");
        Label lblLoadedInfo = new Label("Henüz kitap getirilmedi.");
        lblLoadedInfo.setStyle("-fx-font-size: 11px; -fx-text-fill: gray;");

        TextField txtUpdTitle = new TextField(); txtUpdTitle.setPromptText("Yeni Kitap Adı");
        TextField txtUpdAuthor = new TextField(); txtUpdAuthor.setPromptText("Yeni Yazar");

        ComboBox<String> cmbUpdCategory = new ComboBox<>();
        cmbUpdCategory.getItems().addAll(categories);
        cmbUpdCategory.setEditable(true);

        TextField txtUpdShelf = new TextField(); txtUpdShelf.setPromptText("Yeni Raf / Bölüm");
        Button btnUpdate = new Button("Kitap Bilgilerini Güncelle");

        TextField txtAddBarcode = new TextField();
        txtAddBarcode.setPromptText("Yeni Kopya Barkodu (Örn: B002)");
        Button btnAddCopy = new Button("Mevcut Kitaba 1 Kopya Ekle");

        btnLoadBook.setOnAction(e -> {
            String key = txtSearchKey.getText().trim();
            if (key.isEmpty()) {
                showAlert(Alert.AlertType.WARNING, "Uyarı", "Lütfen Kitap ID veya ISBN girin.");
                return;
            }
            String sql = """
                SELECT b.id, b.isbn, b.title, b.author, b.category, b.shelf_location,
                       (SELECT COUNT(*) FROM book_copies c WHERE c.book_id = b.id) AS total_copies
                FROM books b
                WHERE b.isbn = ? OR CAST(b.id AS TEXT) = ?
            """;
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, key);
                ps.setString(2, key);
                ResultSet rs = ps.executeQuery();
                if (rs.next()) {
                    loadedBookId[0] = rs.getInt("id");
                    txtUpdTitle.setText(rs.getString("title"));
                    txtUpdAuthor.setText(rs.getString("author"));
                    cmbUpdCategory.setValue(rs.getString("category") == null ? "Diğer" : rs.getString("category"));
                    txtUpdShelf.setText(rs.getString("shelf_location") == null ? "" : rs.getString("shelf_location"));
                    lblLoadedInfo.setText(String.format("Bulundu -> ID: %d | ISBN: %s | Mevcut Kopya: %d",
                            loadedBookId[0], rs.getString("isbn"), rs.getInt("total_copies")));
                    lblLoadedInfo.setStyle("-fx-font-size: 11px; -fx-text-fill: green;");
                } else {
                    loadedBookId[0] = -1;
                    lblLoadedInfo.setText("Bu ID veya ISBN ile kitap bulunamadı.");
                    lblLoadedInfo.setStyle("-fx-font-size: 11px; -fx-text-fill: red;");
                }
            } catch (Exception ex) {
                showAlert(Alert.AlertType.ERROR, "Hata", ex.getMessage());
            }
        });

        btnUpdate.setOnAction(e -> {
            if (loadedBookId[0] == -1) {
                showAlert(Alert.AlertType.WARNING, "Uyarı", "Önce ID veya ISBN ile bir kitap getirin.");
                return;
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE books SET title = ?, author = ?, category = ?, shelf_location = ? WHERE id = ?")) {
                ps.setString(1, txtUpdTitle.getText().trim());
                ps.setString(2, txtUpdAuthor.getText().trim());
                ps.setString(3, cmbUpdCategory.getValue() == null ? "Diğer" : cmbUpdCategory.getValue().trim());
                ps.setString(4, txtUpdShelf.getText().trim());
                ps.setInt(5, loadedBookId[0]);
                ps.executeUpdate();
                showAlert(Alert.AlertType.INFORMATION, "Başarılı", "Kitap bilgileri güncellendi.");
            } catch (Exception ex) {
                showAlert(Alert.AlertType.ERROR, "Hata", ex.getMessage());
            }
        });

        btnAddCopy.setOnAction(e -> {
            if (loadedBookId[0] == -1) {
                showAlert(Alert.AlertType.WARNING, "Uyarı", "Önce ID veya ISBN ile bir kitap getirin.");
                return;
            }
            String barcode = txtAddBarcode.getText().trim();
            if (barcode.isEmpty()) {
                showAlert(Alert.AlertType.WARNING, "Eksik Bilgi", "Lütfen yeni kopya için barkod girin.");
                return;
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO book_copies (book_id, barcode, status) VALUES (?, ?, 'AVAILABLE')")) {
                ps.setInt(1, loadedBookId[0]);
                ps.setString(2, barcode);
                ps.executeUpdate();
                showAlert(Alert.AlertType.INFORMATION, "Başarılı", "Yeni kopya eklendi (Barkod: " + barcode + ").");
                txtAddBarcode.clear();
                btnLoadBook.fire();
            } catch (Exception ex) {
                if (ex.getMessage() != null && ex.getMessage().contains("book_copies.barcode")) {
                    showAlert(Alert.AlertType.ERROR, "Kayıtlı Barkod", "Bu barkod zaten kullanılıyor! Farklı bir barkod girin.");
                } else {
                    showAlert(Alert.AlertType.ERROR, "Hata", ex.getMessage());
                }
            }
        });

        VBox box = new VBox(8,
                new Label("Yeni Kitap Ekle"),
                txtIsbn, txtTitle, txtAuthor,
                new HBox(8, new Label("Kategori:"), cmbCategory),
                txtShelf, txtBarcode, btnSave,
                new Separator(),
                new Label("Mevcut Kitap Bilgilerini Güncelle & Kopya Ekle"),
                new HBox(8, txtSearchKey, btnLoadBook, lblLoadedInfo),
                new HBox(8, txtUpdTitle, txtUpdAuthor),
                new HBox(8, cmbUpdCategory, txtUpdShelf),
                btnUpdate,
                new Separator(),
                new HBox(8, new Label("Yeni Barkod:"), txtAddBarcode, btnAddCopy));
        box.setPadding(new Insets(15));
        tab.setContent(box);
        return tab;
    }
    // Yardımcı metot: Veritabanında gerçekten boş olan benzersiz barkodları üretir
    private void insertUniqueCopies(int bookId, String prefix, int count) throws Exception {
        String cleanPrefix = prefix.replaceAll("[^a-zA-Z0-9]", "");
        if (cleanPrefix.isEmpty()) cleanPrefix = "BC";

        int nextIndex = 1;
        try (PreparedStatement psCheck = conn.prepareStatement("SELECT COUNT(*) FROM book_copies WHERE barcode = ?");
             PreparedStatement psInsert = conn.prepareStatement("INSERT INTO book_copies (book_id, barcode, status) VALUES (?, ?, 'AVAILABLE')")) {

            int added = 0;
            while (added < count) {
                String candidate = cleanPrefix + "-" + String.format("%03d", nextIndex);
                psCheck.setString(1, candidate);
                ResultSet rs = psCheck.executeQuery();
                boolean exists = rs.next() && rs.getInt(1) > 0;
                nextIndex++;

                if (!exists) {
                    psInsert.setInt(1, bookId);
                    psInsert.setString(2, candidate);
                    psInsert.executeUpdate();
                    added++;
                }
            }
        }
    }

    private Tab createCopyInventoryTab() {
        Tab tab = new Tab("Kopya / Envanter");
        tab.setClosable(false);

        TextField txtSearch = new TextField();
        txtSearch.setPromptText("Kitap adı, barkod veya ISBN ara (tümü için boş bırak)...");
        Button btnRefresh = new Button("Ara / Yenile");
        Label lblTotal = new Label("Toplam Kopya: 0");
        lblTotal.setStyle("-fx-font-weight: bold;");

        TextArea list = new TextArea();
        list.setEditable(false);

        TextField txtBookId = new TextField(); txtBookId.setPromptText("Kitap ID");
        TextField txtNewBarcode = new TextField(); txtNewBarcode.setPromptText("Yeni Kopya Barkodu");
        Button btnAddCopy = new Button("Tek Kopya Ekle");

        TextField txtUpdBarcode = new TextField(); txtUpdBarcode.setPromptText("Durumu Değişecek Barkod");
        ComboBox<String> cmbStatus = new ComboBox<>();
        cmbStatus.getItems().addAll("AVAILABLE", "BORROWED", "RESERVED", "LOST", "DAMAGED");
        cmbStatus.setValue("AVAILABLE");
        Button btnUpdStatus = new Button("Durumu Güncelle");

        TextField txtOldBarcode = new TextField(); txtOldBarcode.setPromptText("Mevcut Barkod");
        TextField txtReplacedBarcode = new TextField(); txtReplacedBarcode.setPromptText("Yeni Barkod");
        Button btnChangeBarcode = new Button("Barkodu Değiştir");

        TextField txtDeleteBarcode = new TextField(); txtDeleteBarcode.setPromptText("Silinecek Kopya Barkodu");
        Button btnDeleteCopy = new Button("Kopyayı Sil");

        Runnable load = () -> {
            String q = "%" + txtSearch.getText().trim() + "%";
            StringBuilder sb = new StringBuilder();
            int count = 0;
            String sql = """
                SELECT b.id AS book_id, c.barcode, c.status, b.title, b.isbn
                FROM book_copies c
                JOIN books b ON c.book_id = b.id
                WHERE b.title LIKE ? OR c.barcode LIKE ? OR b.isbn LIKE ?
                ORDER BY b.id, c.id
            """;
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, q);
                ps.setString(2, q);
                ps.setString(3, q);
                ResultSet rs = ps.executeQuery();
                while (rs.next()) {
                    count++;
                    sb.append(String.format("Kitap ID: %d | Barkod: %s | Durum: %s | Kitap: %s (ISBN: %s)%n",
                            rs.getInt("book_id"), rs.getString("barcode"), rs.getString("status"),
                            rs.getString("title"), rs.getString("isbn")));
                }
                lblTotal.setText("Toplam Listelenen Kitap (Kopya): " + count);
                list.setText(sb.isEmpty() ? "Kayıtlı kopya bulunamadı." : sb.toString());
            } catch (Exception ex) {
                list.setText("Hata: " + ex.getMessage());
            }
        };

        btnAddCopy.setOnAction(e -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO book_copies (book_id, barcode, status) VALUES (?, ?, 'AVAILABLE')")) {
                ps.setInt(1, Integer.parseInt(txtBookId.getText().trim()));
                ps.setString(2, txtNewBarcode.getText().trim());
                ps.executeUpdate();
                showAlert(Alert.AlertType.INFORMATION, "Başarılı", "Yeni kopya eklendi.");
                txtBookId.clear(); txtNewBarcode.clear();
                load.run();
            } catch (Exception ex) {
                showAlert(Alert.AlertType.ERROR, "Hata", ex.getMessage());
            }
        });

        btnUpdStatus.setOnAction(e -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE book_copies SET status = ? WHERE barcode = ?")) {
                ps.setString(1, cmbStatus.getValue());
                ps.setString(2, txtUpdBarcode.getText().trim());
                int updated = ps.executeUpdate();
                if (updated > 0) {
                    showAlert(Alert.AlertType.INFORMATION, "Başarılı", "Kopya durumu güncellendi.");
                    load.run();
                } else {
                    showAlert(Alert.AlertType.WARNING, "Bulunamadı", "Barkod bulunamadı.");
                }
            } catch (Exception ex) {
                showAlert(Alert.AlertType.ERROR, "Hata", ex.getMessage());
            }
        });

        btnChangeBarcode.setOnAction(e -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE book_copies SET barcode = ? WHERE barcode = ?")) {
                ps.setString(1, txtReplacedBarcode.getText().trim());
                ps.setString(2, txtOldBarcode.getText().trim());
                int updated = ps.executeUpdate();
                if (updated > 0) {
                    showAlert(Alert.AlertType.INFORMATION, "Başarılı", "Barkod güncellendi.");
                    txtOldBarcode.clear(); txtReplacedBarcode.clear();
                    load.run();
                } else {
                    showAlert(Alert.AlertType.WARNING, "Bulunamadı", "Mevcut barkod bulunamadı.");
                }
            } catch (Exception ex) {
                showAlert(Alert.AlertType.ERROR, "Hata", ex.getMessage());
            }
        });

        btnDeleteCopy.setOnAction(e -> {
            String bc = txtDeleteBarcode.getText().trim();
            try (PreparedStatement check = conn.prepareStatement(
                    "SELECT status FROM book_copies WHERE barcode = ?")) {
                check.setString(1, bc);
                ResultSet rs = check.executeQuery();
                if (!rs.next()) {
                    showAlert(Alert.AlertType.WARNING, "Bulunamadı", "Bu barkoda sahip kopya yok.");
                    return;
                }
                if ("BORROWED".equals(rs.getString("status"))) {
                    showAlert(Alert.AlertType.ERROR, "Silinemez", "Ödünçte olan bir kopya silinemez! Önce iade alın.");
                    return;
                }
            } catch (Exception ex) {
                showAlert(Alert.AlertType.ERROR, "Hata", ex.getMessage());
                return;
            }
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM book_copies WHERE barcode = ?")) {
                ps.setString(1, bc);
                ps.executeUpdate();
                showAlert(Alert.AlertType.INFORMATION, "Başarılı", "Kopya envanterden silindi.");
                txtDeleteBarcode.clear();
                load.run();
            } catch (Exception ex) {
                showAlert(Alert.AlertType.ERROR, "Hata", ex.getMessage());
            }
        });

        btnRefresh.setOnAction(e -> load.run());
        tab.setOnSelectionChanged(e -> { if (tab.isSelected()) load.run(); });
        load.run();

        HBox searchBar = new HBox(8, txtSearch, btnRefresh);
        HBox.setHgrow(txtSearch, Priority.ALWAYS);

        VBox box = new VBox(10,
                searchBar,
                lblTotal,
                list,
                new Separator(),
                new HBox(8, new Label("Yeni Kopya:"), txtBookId, txtNewBarcode, btnAddCopy),
                new HBox(8, new Label("Durum Değiştir:"), txtUpdBarcode, cmbStatus, btnUpdStatus),
                new HBox(8, new Label("Barkod Düzelt:"), txtOldBarcode, txtReplacedBarcode, btnChangeBarcode),
                new HBox(8, new Label("Kopya Sil:"), txtDeleteBarcode, btnDeleteCopy));
        box.setPadding(new Insets(15));
        tab.setContent(box);
        return tab;
    }

    // PERSONEL / YÖNETİCİ: Üye Yönetimi (Personel MEMBER bilgilerini güncelleyip silebilir; Admin herkesi ve rolleri yönetir)
    private Tab createMemberManagementTab(boolean isAdmin, int currentUserId) {
        Tab tab = new Tab("Üye Yönetimi");
        tab.setClosable(false);

        TextField txtName = new TextField(); txtName.setPromptText("Ad Soyad");
        TextField txtEmail = new TextField(); txtEmail.setPromptText("E-posta");
        TextField txtPhone = new TextField(); txtPhone.setPromptText("Telefon");
        PasswordField txtPass = new PasswordField(); txtPass.setPromptText("Şifre");

        ComboBox<String> cmbRole = new ComboBox<>();
        if (isAdmin) {
            cmbRole.getItems().addAll("MEMBER", "STAFF", "ADMIN");
        } else {
            cmbRole.getItems().add("MEMBER");
        }
        cmbRole.setValue("MEMBER");
        Button btnAdd = new Button("Otomatik No ile Ekle");

        TextField txtSearchMember = new TextField();
        txtSearchMember.setPromptText("Ad, soyad veya üye numarası ara...");
        Button btnSearchMember = new Button("Ara / Yenile");
        TextArea memberList = new TextArea();
        memberList.setEditable(false);
        memberList.setPrefHeight(160);

        TextField txtDetailId = new TextField(); txtDetailId.setPromptText("Detay için Üye ID");
        Button btnShowDetail = new Button("Üye Detayını Gör");

        Runnable loadMembers = () -> {
            String q = "%" + txtSearchMember.getText().trim() + "%";
            StringBuilder sb = new StringBuilder();
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT id, user_number, full_name, email, phone, role FROM users WHERE full_name LIKE ? OR user_number LIKE ? ORDER BY id")) {
                ps.setString(1, q);
                ps.setString(2, q);
                ResultSet rs = ps.executeQuery();
                while (rs.next()) {
                    sb.append(String.format("ID: %d | No: %s | %s | %s | %s | Rol: %s%n",
                            rs.getInt("id"), rs.getString("user_number"), rs.getString("full_name"),
                            rs.getString("email"), rs.getString("phone"), rs.getString("role")));
                }
                memberList.setText(sb.isEmpty() ? "Eşleşen kullanıcı yok." : sb.toString());
            } catch (Exception ex) {
                memberList.setText("Hata: " + ex.getMessage());
            }
        };

        btnAdd.setOnAction(e -> {
            String role = cmbRole.getValue();
            String autoNo = generateNextUserNumber(role);
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO users (user_number, full_name, email, phone, password, role) VALUES (?, ?, ?, ?, ?, ?)")) {
                ps.setString(1, autoNo);
                ps.setString(2, txtName.getText().trim());
                ps.setString(3, txtEmail.getText().trim());
                ps.setString(4, txtPhone.getText().trim());
                ps.setString(5, txtPass.getText().trim());
                ps.setString(6, role);
                ps.executeUpdate();
                showAlert(Alert.AlertType.INFORMATION, "Başarılı", "Eklendi. Otomatik no: " + autoNo);
                txtName.clear(); txtEmail.clear(); txtPhone.clear(); txtPass.clear();
                loadMembers.run();
            } catch (Exception ex) {
                showAlert(Alert.AlertType.ERROR, "Hata", ex.getMessage());
            }
        });

        btnSearchMember.setOnAction(e -> loadMembers.run());
        btnShowDetail.setOnAction(e -> {
            try { showMemberDetailDialog(Integer.parseInt(txtDetailId.getText().trim())); }
            catch (NumberFormatException ex) { showAlert(Alert.AlertType.WARNING, "Uyarı", "Geçerli ID girin."); }
        });

        // --- 1. BİLGİ GÜNCELLEME (STAFF sadece MEMBER bilgilerini; ADMIN herkesi ve rolü günceller) ---
        TextField txtEditId = new TextField(); txtEditId.setPromptText("Güncellenecek ID");
        TextField txtEditName = new TextField(); txtEditName.setPromptText("Yeni Ad Soyad");
        TextField txtEditEmail = new TextField(); txtEditEmail.setPromptText("Yeni E-posta");
        TextField txtEditPhone = new TextField(); txtEditPhone.setPromptText("Yeni Telefon");
        ComboBox<String> cmbEditRole = new ComboBox<>();
        cmbEditRole.getItems().addAll("MEMBER", "STAFF", "ADMIN");
        cmbEditRole.setValue("MEMBER");
        Button btnEditSave = new Button(isAdmin ? "Bilgi ve Rol Güncelle" : "Üye Bilgisini Güncelle");

        btnEditSave.setOnAction(e -> {
            try {
                int targetId = Integer.parseInt(txtEditId.getText().trim());
                String targetRole = null;
                try (PreparedStatement psRole = conn.prepareStatement("SELECT role FROM users WHERE id = ?")) {
                    psRole.setInt(1, targetId);
                    ResultSet rs = psRole.executeQuery();
                    if (rs.next()) {
                        targetRole = rs.getString("role");
                    } else {
                        showAlert(Alert.AlertType.WARNING, "Bulunamadı", "Bu ID'ye sahip kullanıcı bulunamadı.");
                        return;
                    }
                }

                // Personel sadece MEMBER güncelleyebilir
                if (!isAdmin && !"MEMBER".equalsIgnoreCase(targetRole)) {
                    showAlert(Alert.AlertType.ERROR, "Yetkisiz İşlem",
                            "Personel yalnızca Üye (MEMBER) bilgilerini güncelleyebilir! Yönetici veya personel değiştirilemez.");
                    return;
                }

                String sql = isAdmin
                        ? "UPDATE users SET full_name = ?, email = ?, phone = ?, role = ? WHERE id = ?"
                        : "UPDATE users SET full_name = ?, email = ?, phone = ? WHERE id = ? AND role = 'MEMBER'";
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, txtEditName.getText().trim());
                    ps.setString(2, txtEditEmail.getText().trim());
                    ps.setString(3, txtEditPhone.getText().trim());
                    if (isAdmin) {
                        ps.setString(4, cmbEditRole.getValue());
                        ps.setInt(5, targetId);
                    } else {
                        ps.setInt(4, targetId);
                    }
                    ps.executeUpdate();
                }

                showAlert(Alert.AlertType.INFORMATION, "Başarılı", "Kullanıcı bilgileri güncellendi.");
                txtEditId.clear(); txtEditName.clear(); txtEditEmail.clear(); txtEditPhone.clear();
                loadMembers.run();
            } catch (NumberFormatException ex) {
                showAlert(Alert.AlertType.WARNING, "Uyarı", "Geçerli bir sayısal ID girin.");
            } catch (Exception ex) {
                showAlert(Alert.AlertType.ERROR, "Hata", ex.getMessage());
            }
        });

        // --- 2. ŞİFRE GÜNCELLEME ---
        TextField txtPassUserId = new TextField();
        txtPassUserId.setPromptText("Kullanıcı ID (Kendi ID'niz: " + currentUserId + ")");
        PasswordField txtNewPass = new PasswordField();
        txtNewPass.setPromptText("Yeni Şifre");
        Button btnChangePass = new Button("Şifreyi Güncelle");

        btnChangePass.setOnAction(e -> {
            String idStr = txtPassUserId.getText().trim();
            String newPass = txtNewPass.getText().trim();
            if (idStr.isEmpty() || newPass.isEmpty()) {
                showAlert(Alert.AlertType.WARNING, "Eksik Bilgi", "Kullanıcı ID ve yeni şifre boş bırakılamaz.");
                return;
            }
            try {
                int targetId = Integer.parseInt(idStr);
                String targetRole = null;
                try (PreparedStatement psRole = conn.prepareStatement("SELECT role FROM users WHERE id = ?")) {
                    psRole.setInt(1, targetId);
                    ResultSet rs = psRole.executeQuery();
                    if (rs.next()) {
                        targetRole = rs.getString("role");
                    } else {
                        showAlert(Alert.AlertType.WARNING, "Bulunamadı", "Bu ID'ye sahip kullanıcı bulunamadı.");
                        return;
                    }
                }

                if (!isAdmin && targetId != currentUserId && !"MEMBER".equalsIgnoreCase(targetRole)) {
                    showAlert(Alert.AlertType.ERROR, "Yetkisiz İşlem",
                            "Personel yalnızca Üye (MEMBER) şifrelerini veya kendi şifresini güncelleyebilir!");
                    return;
                }

                try (PreparedStatement ps = conn.prepareStatement("UPDATE users SET password = ? WHERE id = ?")) {
                    ps.setString(1, newPass);
                    ps.setInt(2, targetId);
                    ps.executeUpdate();
                }

                showAlert(Alert.AlertType.INFORMATION, "Başarılı", "ID " + targetId + " için şifre güncellendi.");
                txtPassUserId.clear();
                txtNewPass.clear();
            } catch (NumberFormatException ex) {
                showAlert(Alert.AlertType.WARNING, "Uyarı", "Geçerli bir sayısal ID girin.");
            } catch (Exception ex) {
                showAlert(Alert.AlertType.ERROR, "Hata", ex.getMessage());
            }
        });

        // --- 3. KULLANICI SİLME ---
        TextField txtDeleteUserId = new TextField();
        txtDeleteUserId.setPromptText("Silinecek Kullanıcı ID");
        Button btnDeleteUser = new Button("Kullanıcıyı Sil");

        btnDeleteUser.setOnAction(e -> {
            try {
                int delId = Integer.parseInt(txtDeleteUserId.getText().trim());
                String targetRole = null;
                try (PreparedStatement psRole = conn.prepareStatement("SELECT role FROM users WHERE id = ?")) {
                    psRole.setInt(1, delId);
                    ResultSet rs = psRole.executeQuery();
                    if (rs.next()) {
                        targetRole = rs.getString("role");
                    } else {
                        showAlert(Alert.AlertType.WARNING, "Bulunamadı", "Bu ID'ye sahip kullanıcı bulunamadı.");
                        return;
                    }
                }

                if (!isAdmin && !"MEMBER".equalsIgnoreCase(targetRole)) {
                    showAlert(Alert.AlertType.ERROR, "Yetkisiz İşlem",
                            "Personel yalnızca Üye (MEMBER) hesaplarını silebilir! Yönetici veya personel silinemez.");
                    return;
                }

                try (PreparedStatement check = conn.prepareStatement(
                        "SELECT COUNT(*) FROM loans WHERE user_id = ? AND return_date IS NULL")) {
                    check.setInt(1, delId);
                    ResultSet rs = check.executeQuery();
                    if (rs.next() && rs.getInt(1) > 0) {
                        showAlert(Alert.AlertType.ERROR, "Silinemez",
                                "Bu kullanıcının üzerinde aktif ödünç kitap var! Önce iade alın.");
                        return;
                    }
                }

                String sql = isAdmin
                        ? "DELETE FROM users WHERE id = ?"
                        : "DELETE FROM users WHERE id = ? AND role = 'MEMBER'";
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setInt(1, delId);
                    int deleted = ps.executeUpdate();
                    if (deleted > 0) {
                        showAlert(Alert.AlertType.INFORMATION, "Başarılı", "Kullanıcı silindi.");
                        txtDeleteUserId.clear();
                        loadMembers.run();
                    }
                }
            } catch (Exception ex) {
                showAlert(Alert.AlertType.ERROR, "Hata", ex.getMessage());
            }
        });

        HBox editRow2 = isAdmin
                ? new HBox(8, txtEditPhone, cmbEditRole, btnEditSave)
                : new HBox(8, txtEditPhone, btnEditSave);

        VBox box = new VBox(8,
                new Label("Yeni Kullanıcı Ekle (Otomatik No)"),
                new HBox(8, txtName, txtEmail, cmbRole),
                new HBox(8, txtPhone, txtPass, btnAdd),
                new Separator(),
                new HBox(8, txtSearchMember, btnSearchMember),
                memberList,
                new HBox(8, txtDetailId, btnShowDetail),
                new Separator(),
                new Label(isAdmin ? "Kullanıcı Güncelleme / Rol Değiştirme" : "Üye (MEMBER) Bilgisi Güncelleme"),
                new HBox(8, txtEditId, txtEditName, txtEditEmail),
                editRow2,
                new Separator(),
                new Label("Şifre Güncelleme"),
                new HBox(8, txtPassUserId, txtNewPass, btnChangePass),
                new Separator(),
                new HBox(8, new Label("Kullanıcı Sil:"), txtDeleteUserId, btnDeleteUser));

        tab.setOnSelectionChanged(e -> { if (tab.isSelected()) loadMembers.run(); });
        loadMembers.run();

        box.setPadding(new Insets(15));
        tab.setContent(box);
        return tab;
    }

    // PERSONEL/YÖNETİCİ: Barkodla Ödünç / İade (+ Barkod veya Kullanıcı ID ile Arama)
    private Tab createBorrowReturnTab() {
        Tab tab = new Tab("Ödünç / İade");
        tab.setClosable(false);

        TextField txtSearchLoan = new TextField();
        txtSearchLoan.setPromptText("Barkod veya Kullanıcı ID ile ara (tümü için boş bırak)...");
        Button btnRefresh = new Button("Ara / Yenile");

        TextArea activeLoansArea = new TextArea();
        activeLoansArea.setEditable(false);
        activeLoansArea.setPrefHeight(220);

        Runnable loadActiveLoans = () -> {
            String raw = txtSearchLoan.getText().trim();
            String q = "%" + raw + "%";
            StringBuilder sb = new StringBuilder();
            String sql = """
                SELECT l.id AS loan_id, u.id AS user_id, u.user_number, u.full_name,
                       b.title, c.barcode, l.borrow_date, l.due_date
                FROM loans l
                JOIN users u ON l.user_id = u.id
                JOIN book_copies c ON l.copy_id = c.id
                JOIN books b ON c.book_id = b.id
                WHERE l.return_date IS NULL
                  AND (c.barcode LIKE ? OR CAST(u.id AS TEXT) = ? OR ? = '')
                ORDER BY l.id DESC
            """;
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, q);
                ps.setString(2, raw);
                ps.setString(3, raw);
                ResultSet rs = ps.executeQuery();
                while (rs.next()) {
                    sb.append(String.format(
                            "Loan ID: %d | Üye ID: %d | Üye: %s (%s) | Kitap: %s | Barkod: %s | Alış: %s | Son Tarih: %s%n",
                            rs.getInt("loan_id"), rs.getInt("user_id"),
                            rs.getString("full_name"), rs.getString("user_number"),
                            rs.getString("title"), rs.getString("barcode"),
                            rs.getString("borrow_date"), rs.getString("due_date")));
                }
                activeLoansArea.setText(sb.isEmpty() ? "Eşleşen aktif ödünç kitap yok." : sb.toString());
            } catch (Exception ex) {
                activeLoansArea.setText("Hata: " + ex.getMessage());
            }
        };

        TextField txtUserId = new TextField(); txtUserId.setPromptText("Üye ID (Örn: 2)");
        TextField txtBarcode = new TextField(); txtBarcode.setPromptText("Kitap Kopya Barkodu (Örn: B001)");
        Button btnBorrow = new Button("Barkod ile Ödünç Ver");

        btnBorrow.setOnAction(e -> {
            try {
                facade.borrowBookByBarcode(
                        Integer.parseInt(txtUserId.getText().trim()),
                        txtBarcode.getText().trim()
                );
                showAlert(Alert.AlertType.INFORMATION, "Başarılı", "Kitap barkod ile ödünç verildi.");
                txtBarcode.clear();
                loadActiveLoans.run();
            } catch (Exception ex) {
                showAlert(Alert.AlertType.ERROR, "Ödünç Verme Hatası", ex.getMessage());
            }
        });

        TextField txtLoanId = new TextField(); txtLoanId.setPromptText("İade Edilecek Ödünç (Loan) ID");
        Button btnReturn = new Button("İade Al ve Ceza Hesapla");

        btnReturn.setOnAction(e -> {
            try {
                double fine = facade.returnBook(Integer.parseInt(txtLoanId.getText().trim()));
                showAlert(Alert.AlertType.INFORMATION, "İade Alındı", "İade tamamlandı. Gecikme cezası: " + fine + " TL");
                txtLoanId.clear();
                loadActiveLoans.run();
            } catch (Exception ex) {
                showAlert(Alert.AlertType.ERROR, "İade Hatası", ex.getMessage());
            }
        });

        btnRefresh.setOnAction(e -> loadActiveLoans.run());
        txtSearchLoan.setOnAction(e -> loadActiveLoans.run()); // Enter'a basınca da arar
        tab.setOnSelectionChanged(e -> { if (tab.isSelected()) loadActiveLoans.run(); });
        loadActiveLoans.run();

        HBox searchBar = new HBox(8, txtSearchLoan, btnRefresh);
        HBox.setHgrow(txtSearchLoan, Priority.ALWAYS);

        VBox box = new VBox(10,
                new Label("Ödünç Verme (Barkod ile)"),
                new HBox(8, txtUserId, txtBarcode, btnBorrow),
                new Separator(),
                new Label("İade Alma"),
                new HBox(8, txtLoanId, btnReturn),
                new Separator(),
                new Label("Aktif Ödünç Kitaplar (Barkod veya Kullanıcı ID ile ara)"),
                searchBar,
                activeLoansArea);
        box.setPadding(new Insets(15));
        tab.setContent(box);
        return tab;
    }

    // PERSONEL / YÖNETİCİ: Rezervasyon Eşleştirme ve Durum Güncelleme
    private Tab createStaffReservationsTab() {
        Tab tab = new Tab("Rezervasyon Talepleri");
        tab.setClosable(false);

        TextArea area = new TextArea();
        area.setEditable(false);
        Button btnRefresh = new Button("Yenile");

        // 1. Kopya atama (WAITING -> READY + Observer bildirimi)
        TextField txtResId = new TextField(); txtResId.setPromptText("Rezervasyon ID");
        TextField txtBarcode = new TextField(); txtBarcode.setPromptText("Atanacak Kopya Barkodu");
        Button btnAssign = new Button("Kopyayı Rezervasyona Ata");

        // 2. Durum güncelleme (WAITING / READY / COMPLETED / CANCELLED)
        TextField txtStatusResId = new TextField(); txtStatusResId.setPromptText("Rezervasyon ID");
        ComboBox<String> cmbResStatus = new ComboBox<>();
        cmbResStatus.getItems().addAll("WAITING", "READY", "COMPLETED", "CANCELLED");
        cmbResStatus.setValue("CANCELLED");
        Button btnUpdateStatus = new Button("Durumu Güncelle");

        Runnable load = () -> {
            StringBuilder sb = new StringBuilder();
            String sql = """
                SELECT r.id, u.user_number, u.full_name, b.title,
                       COALESCE(c.barcode, '-') AS assigned_barcode,
                       r.request_date, r.status
                FROM reservations r
                JOIN users u ON r.user_id = u.id
                JOIN books b ON r.book_id = b.id
                LEFT JOIN book_copies c ON r.assigned_copy_id = c.id
                ORDER BY r.id DESC
            """;
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ResultSet rs = ps.executeQuery();
                while (rs.next()) {
                    sb.append(String.format(
                            "Rez ID: %d | Üye: %s (%s) | Kitap: %s | Atanan Barkod: %s | Tarih: %s | Durum: %s%n",
                            rs.getInt("id"), rs.getString("full_name"), rs.getString("user_number"),
                            rs.getString("title"), rs.getString("assigned_barcode"),
                            rs.getString("request_date"), rs.getString("status")));
                }
                area.setText(sb.isEmpty() ? "Rezervasyon talebi yok." : sb.toString());
            } catch (Exception ex) {
                area.setText("Hata: " + ex.getMessage());
            }
        };

        btnAssign.setOnAction(e -> {
            try {
                facade.assignReservationToCopy(Integer.parseInt(txtResId.getText().trim()), txtBarcode.getText().trim());
                showAlert(Alert.AlertType.INFORMATION, "Başarılı", "Kopya rezervasyona atandı ve üyeye bildirim gönderildi.");
                txtResId.clear(); txtBarcode.clear();
                load.run();
            } catch (Exception ex) {
                showAlert(Alert.AlertType.ERROR, "Hata", ex.getMessage());
            }
        });

        btnUpdateStatus.setOnAction(e -> {
            try {
                int resId = Integer.parseInt(txtStatusResId.getText().trim());
                String newStatus = cmbResStatus.getValue();

                // Önce rezervasyona atanmış bir kopya var mı kontrol et
                Integer assignedCopyId = null;
                try (PreparedStatement check = conn.prepareStatement(
                        "SELECT assigned_copy_id FROM reservations WHERE id = ?")) {
                    check.setInt(1, resId);
                    ResultSet rs = check.executeQuery();
                    if (!rs.next()) {
                        showAlert(Alert.AlertType.WARNING, "Bulunamadı", "Bu ID'ye sahip rezervasyon yok.");
                        return;
                    }
                    int cid = rs.getInt("assigned_copy_id");
                    if (!rs.wasNull()) assignedCopyId = cid;
                }

                // Durumu güncelle
                try (PreparedStatement ps = conn.prepareStatement(
                        "UPDATE reservations SET status = ? WHERE id = ?")) {
                    ps.setString(1, newStatus);
                    ps.setInt(2, resId);
                    ps.executeUpdate();
                }

                // İptal edildiyse ve ayrılmış bir kopya varsa kopyayı tekrar AVAILABLE (Rafta) yap
                if ("CANCELLED".equals(newStatus) && assignedCopyId != null) {
                    try (PreparedStatement psCopy = conn.prepareStatement(
                            "UPDATE book_copies SET status = 'AVAILABLE' WHERE id = ? AND status = 'RESERVED'")) {
                        psCopy.setInt(1, assignedCopyId);
                        psCopy.executeUpdate();
                    }
                }

                showAlert(Alert.AlertType.INFORMATION, "Başarılı", "Rezervasyon durumu güncellendi: " + newStatus);
                txtStatusResId.clear();
                load.run();
            } catch (Exception ex) {
                showAlert(Alert.AlertType.ERROR, "Hata", ex.getMessage());
            }
        });

        btnRefresh.setOnAction(e -> load.run());
        tab.setOnSelectionChanged(e -> { if (tab.isSelected()) load.run(); });
        load.run();

        VBox box = new VBox(10,
                btnRefresh,
                area,
                new Separator(),
                new HBox(8, new Label("Kopya Ata:"), txtResId, txtBarcode, btnAssign),
                new HBox(8, new Label("Durum Güncelle:"), txtStatusResId, cmbResStatus, btnUpdateStatus));
        box.setPadding(new Insets(15));
        tab.setContent(box);
        return tab;
    }

    // SADECE YÖNETİCİ: Sistem Ayarları
    private Tab createSystemSettingsTab() {
        Tab tab = new Tab("Sistem Ayarları");
        tab.setClosable(false);

        TextField txtMaxBorrow = new TextField();
        TextField txtDuration = new TextField();
        TextField txtFineRate = new TextField();
        Button btnSave = new Button("Ayarları Kaydet");

        Runnable load = () -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT max_borrow_limit, loan_duration_days, daily_fine_rate FROM system_settings WHERE id = 1")) {
                ResultSet rs = ps.executeQuery();
                if (rs.next()) {
                    txtMaxBorrow.setText(String.valueOf(rs.getInt("max_borrow_limit")));
                    txtDuration.setText(String.valueOf(rs.getInt("loan_duration_days")));
                    txtFineRate.setText(String.valueOf(rs.getDouble("daily_fine_rate")));
                }
            } catch (Exception ignored) {}
        };

        btnSave.setOnAction(e -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE system_settings SET max_borrow_limit = ?, loan_duration_days = ?, daily_fine_rate = ? WHERE id = 1")) {
                ps.setInt(1, Integer.parseInt(txtMaxBorrow.getText().trim()));
                ps.setInt(2, Integer.parseInt(txtDuration.getText().trim()));
                ps.setDouble(3, Double.parseDouble(txtFineRate.getText().trim()));
                ps.executeUpdate();
                showAlert(Alert.AlertType.INFORMATION, "Başarılı", "Sistem ayarları güncellendi.");
            } catch (Exception ex) {
                showAlert(Alert.AlertType.ERROR, "Hata", "Geçerli sayısal değerler girin: " + ex.getMessage());
            }
        });

        tab.setOnSelectionChanged(e -> { if (tab.isSelected()) load.run(); });
        load.run();

        VBox box = new VBox(12,
                new Label("Maksimum Ödünç Kitap Sayısı:"), txtMaxBorrow,
                new Label("Ödünç Süresi (Gün):"), txtDuration,
                new Label("Günlük Gecikme Cezası (TL):"), txtFineRate,
                btnSave);
        box.setPadding(new Insets(20));
        tab.setContent(box);
        return tab;
    }

    // ÜYE: Ödünçlerim, Cezalarım, Geçmiş, Bildirimler
    private Tab createMyLoansTab(int userId) {
        Tab tab = new Tab("Ödünçlerim & Cezalarım");
        tab.setClosable(false);

        TextArea output = new TextArea();
        output.setEditable(false);
        Button btnRefresh = new Button("Yenile");

        Runnable load = () -> {
            StringBuilder sb = new StringBuilder("=== MEVCUT ÖDÜNÇ KİTAPLARIM ===\n");
            double dailyRate = facade.getDailyFineRate();
            try (PreparedStatement ps = conn.prepareStatement("""
                SELECT l.id, b.title, c.barcode, l.borrow_date, l.due_date
                FROM loans l JOIN book_copies c ON l.copy_id = c.id JOIN books b ON c.book_id = b.id
                WHERE l.user_id = ? AND l.return_date IS NULL
            """)) {
                ps.setInt(1, userId);
                ResultSet rs = ps.executeQuery();
                while (rs.next()) {
                    LocalDate due = LocalDate.parse(rs.getString("due_date"));
                    long overdue = Math.max(0, ChronoUnit.DAYS.between(due, LocalDate.now()));
                    String st = overdue > 0 ? String.format("GECİKMİŞ (%d gün | %.2f TL)", overdue, overdue * dailyRate) : "Zamanında";
                    sb.append(String.format("Loan ID: %d | %s (%s) | Alış: %s | Son Tarih: %s | %s%n",
                            rs.getInt("id"), rs.getString("title"), rs.getString("barcode"),
                            rs.getString("borrow_date"), rs.getString("due_date"), st));
                }
            } catch (Exception ex) { sb.append(ex.getMessage()); }

            sb.append("\n=== GEÇMİŞ İADE İŞLEMLERİM ===\n");
            try (PreparedStatement ps = conn.prepareStatement("""
                SELECT l.id, b.title, l.borrow_date, l.return_date, l.fine_amount
                FROM loans l JOIN book_copies c ON l.copy_id = c.id JOIN books b ON c.book_id = b.id
                WHERE l.user_id = ? AND l.return_date IS NOT NULL ORDER BY l.id DESC
            """)) {
                ps.setInt(1, userId);
                ResultSet rs = ps.executeQuery();
                while (rs.next()) {
                    sb.append(String.format("Loan ID: %d | %s | Alış: %s | İade: %s | Ceza: %.2f TL%n",
                            rs.getInt("id"), rs.getString("title"), rs.getString("borrow_date"),
                            rs.getString("return_date"), rs.getDouble("fine_amount")));
                }
            } catch (Exception ex) { sb.append(ex.getMessage()); }

            sb.append("\n=== BİLDİRİMLERİM ===\n");
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT message, created_at FROM notifications WHERE user_id = ? ORDER BY id DESC")) {
                ps.setInt(1, userId);
                ResultSet rs = ps.executeQuery();
                while (rs.next()) {
                    sb.append("[").append(rs.getString("created_at")).append("] ").append(rs.getString("message")).append("\n");
                }
            } catch (Exception ex) { sb.append(ex.getMessage()); }

            output.setText(sb.toString());
        };

        btnRefresh.setOnAction(e -> load.run());
        tab.setOnSelectionChanged(e -> { if (tab.isSelected()) load.run(); });
        load.run();

        VBox box = new VBox(10, btnRefresh, output);
        box.setPadding(new Insets(15));
        tab.setContent(box);
        return tab;
    }

    // ÜYE: Rezervasyonlarım (WAITING ve READY olanları iptal edebilir)
    private Tab createMyReservationsTab(int userId) {
        Tab tab = new Tab("Rezervasyonlarım");
        tab.setClosable(false);

        TextArea output = new TextArea();
        output.setEditable(false);
        Button btnRefresh = new Button("Yenile");
        TextField txtCancelId = new TextField();
        txtCancelId.setPromptText("İptal edilecek Rez ID");
        Button btnCancel = new Button("İptal Et");

        Runnable load = () -> {
            StringBuilder sb = new StringBuilder();
            String sql = """
                SELECT r.id, b.title, COALESCE(c.barcode, '-') AS assigned_barcode,
                       r.request_date, r.status
                FROM reservations r
                JOIN books b ON r.book_id = b.id
                LEFT JOIN book_copies c ON r.assigned_copy_id = c.id
                WHERE r.user_id = ?
                ORDER BY r.id DESC
            """;
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, userId);
                ResultSet rs = ps.executeQuery();
                while (rs.next()) {
                    sb.append(String.format("Rez ID: %d | %s | Ayrılan Barkod: %s | Tarih: %s | Durum: %s%n",
                            rs.getInt("id"), rs.getString("title"),
                            rs.getString("assigned_barcode"),
                            rs.getString("request_date"), rs.getString("status")));
                }
                output.setText(sb.isEmpty() ? "Rezervasyon yok." : sb.toString());
            } catch (Exception ex) {
                output.setText(ex.getMessage());
            }
        };

        btnCancel.setOnAction(e -> {
            try {
                int resId = Integer.parseInt(txtCancelId.getText().trim());

                // 1. Rezervasyon bu üyeye mi ait ve iptal edilebilir durumda mı (WAITING veya READY) kontrol et
                Integer assignedCopyId = null;
                try (PreparedStatement check = conn.prepareStatement(
                        "SELECT assigned_copy_id, status FROM reservations WHERE id = ? AND user_id = ?")) {
                    check.setInt(1, resId);
                    check.setInt(2, userId);
                    ResultSet rs = check.executeQuery();
                    if (!rs.next()) {
                        showAlert(Alert.AlertType.WARNING, "Bulunamadı", "Size ait böyle bir rezervasyon bulunamadı.");
                        return;
                    }
                    String status = rs.getString("status");
                    if (!"WAITING".equals(status) && !"READY".equals(status)) {
                        showAlert(Alert.AlertType.WARNING, "İptal Edilemez",
                                "Bu rezervasyon zaten tamamlanmış veya iptal edilmiş (" + status + ").");
                        return;
                    }
                    int cid = rs.getInt("assigned_copy_id");
                    if (!rs.wasNull()) assignedCopyId = cid;
                }

                // 2. Rezervasyonu CANCELLED yap
                try (PreparedStatement ps = conn.prepareStatement(
                        "UPDATE reservations SET status = 'CANCELLED' WHERE id = ? AND user_id = ?")) {
                    ps.setInt(1, resId);
                    ps.setInt(2, userId);
                    ps.executeUpdate();
                }

                // 3. Kopya atanmışsa onu tekrar AVAILABLE (Rafta) yap
                if (assignedCopyId != null) {
                    try (PreparedStatement psCopy = conn.prepareStatement(
                            "UPDATE book_copies SET status = 'AVAILABLE' WHERE id = ? AND status = 'RESERVED'")) {
                        psCopy.setInt(1, assignedCopyId);
                        psCopy.executeUpdate();
                    }
                }

                showAlert(Alert.AlertType.INFORMATION, "İptal Edildi",
                        "Rezervasyon iptal edildi" + (assignedCopyId != null ? " ve ayrılan kopya tekrar rafa açıldı." : "."));
                txtCancelId.clear();
                load.run();
            } catch (Exception ex) {
                showAlert(Alert.AlertType.ERROR, "Hata", ex.getMessage());
            }
        });

        btnRefresh.setOnAction(e -> load.run());
        tab.setOnSelectionChanged(e -> { if (tab.isSelected()) load.run(); });
        load.run();

        VBox box = new VBox(10, btnRefresh, output, new HBox(8, txtCancelId, btnCancel));
        box.setPadding(new Insets(15));
        tab.setContent(box);
        return tab;
    }
    // ÜYE: Profilim
    private Tab createProfileTab(int userId) {
        Tab tab = new Tab("Profilim");
        tab.setClosable(false);

        Label lblInfo = new Label();
        TextField txtEmail = new TextField();
        TextField txtPhone = new TextField();
        Button btnUpdate = new Button("İletişim Bilgilerini Güncelle");

        Runnable load = () -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT user_number, full_name, email, phone FROM users WHERE id = ?")) {
                ps.setInt(1, userId);
                ResultSet rs = ps.executeQuery();
                if (rs.next()) {
                    lblInfo.setText("Üye No: " + rs.getString("user_number") + " | Ad Soyad: " + rs.getString("full_name"));
                    txtEmail.setText(rs.getString("email") == null ? "" : rs.getString("email"));
                    txtPhone.setText(rs.getString("phone") == null ? "" : rs.getString("phone"));
                }
            } catch (Exception ignored) {}
        };

        btnUpdate.setOnAction(e -> {
            try (PreparedStatement ps = conn.prepareStatement("UPDATE users SET email = ?, phone = ? WHERE id = ?")) {
                ps.setString(1, txtEmail.getText().trim());
                ps.setString(2, txtPhone.getText().trim());
                ps.setInt(3, userId);
                ps.executeUpdate();
                showAlert(Alert.AlertType.INFORMATION, "Başarılı", "Bilgileriniz güncellendi.");
            } catch (Exception ex) { showAlert(Alert.AlertType.ERROR, "Hata", ex.getMessage()); }
        });

        tab.setOnSelectionChanged(e -> { if (tab.isSelected()) load.run(); });
        load.run();

        VBox box = new VBox(12, lblInfo, new Label("E-posta:"), txtEmail, new Label("Telefon:"), txtPhone, btnUpdate);
        box.setPadding(new Insets(20));
        tab.setContent(box);
        return tab;
    }

    private void showMemberDetailDialog(int userId) {
        StringBuilder sb = new StringBuilder();
        double totalFine = 0;

        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT user_number, full_name, email, phone, role FROM users WHERE id = ?")) {
            ps.setInt(1, userId);
            ResultSet rs = ps.executeQuery();
            if (!rs.next()) {
                showAlert(Alert.AlertType.WARNING, "Bulunamadı", "Üye bulunamadı.");
                return;
            }
            sb.append(String.format("Üye: %s (%s) | Rol: %s%nE-posta: %s | Tel: %s%n%n",
                    rs.getString("full_name"), rs.getString("user_number"),
                    rs.getString("role"), rs.getString("email"), rs.getString("phone")));
        } catch (Exception ex) { return; }

        sb.append("=== MEVCUT ÖDÜNÇLER ===\n");
        try (PreparedStatement ps = conn.prepareStatement("""
            SELECT l.id, b.title, c.barcode, l.borrow_date, l.due_date
            FROM loans l JOIN book_copies c ON l.copy_id = c.id JOIN books b ON c.book_id = b.id
            WHERE l.user_id = ? AND l.return_date IS NULL
        """)) {
            ps.setInt(1, userId);
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                LocalDate due = LocalDate.parse(rs.getString("due_date"));
                long overdue = Math.max(0, ChronoUnit.DAYS.between(due, LocalDate.now()));
                sb.append(String.format("Loan ID: %d | %s (%s) | Son Tarih: %s | %s%n",
                        rs.getInt("id"), rs.getString("title"), rs.getString("barcode"),
                        rs.getString("due_date"), overdue > 0 ? "GECİKMİŞ (" + overdue + " gün)" : "Zamanında"));
            }
        } catch (Exception ignored) {}

        sb.append("\n=== GEÇMİŞ & CEZALAR ===\n");
        try (PreparedStatement ps = conn.prepareStatement("""
            SELECT l.id, b.title, l.return_date, l.fine_amount
            FROM loans l JOIN book_copies c ON l.copy_id = c.id JOIN books b ON c.book_id = b.id
            WHERE l.user_id = ? AND l.return_date IS NOT NULL
        """)) {
            ps.setInt(1, userId);
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                double f = rs.getDouble("fine_amount");
                totalFine += f;
                sb.append(String.format("Loan ID: %d | %s | İade: %s | Ceza: %.2f TL%n",
                        rs.getInt("id"), rs.getString("title"), rs.getString("return_date"), f));
            }
        } catch (Exception ignored) {}
        sb.append(String.format("%nTOPLAM CEZA: %.2f TL", totalFine));

        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle("Üye Detayı - ID: " + userId);
        alert.setHeaderText(null);
        TextArea area = new TextArea(sb.toString());
        area.setEditable(false);
        area.setPrefSize(600, 340);
        alert.getDialogPane().setContent(area);
        alert.showAndWait();
    }

    private void showAlert(Alert.AlertType type, String title, String msg) {
        Alert alert = new Alert(type, msg, ButtonType.OK);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.showAndWait();
    }

    public static void main(String[] args) {
        launch(args);
    }
}