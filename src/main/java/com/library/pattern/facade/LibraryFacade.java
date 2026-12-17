package com.library.pattern.facade;

import com.library.config.DatabaseConnection;
import com.library.model.PenaltyNotification;
import com.library.model.ReservationNotification;
import com.library.pattern.observer.LibraryEventPublisher;
import com.library.pattern.state.BookCopyContext;
import com.library.pattern.strategy.FineCalculationStrategy;
import com.library.pattern.strategy.StandardFineStrategy;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

public class LibraryFacade {
    private final Connection conn;
    private final LibraryEventPublisher publisher;
    private FineCalculationStrategy fineStrategy;

    public LibraryFacade() {
        this.conn = DatabaseConnection.getInstance().getConnection();
        this.publisher = new LibraryEventPublisher();
        this.fineStrategy = new StandardFineStrategy();

        this.publisher.addObserver(notification -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO notifications (user_id, type, message, created_at) VALUES (?, ?, ?, ?)")) {
                ps.setInt(1, notification.getUserId());
                ps.setString(2, notification.getType());
                ps.setString(3, notification.formatMessage());
                ps.setString(4, LocalDate.now().toString());
                ps.executeUpdate();
            } catch (Exception e) {
                e.printStackTrace();
            }
        });
    }

    public int[] getSettings() {
        int maxBorrow = 3, durationDays = 14;
        try (PreparedStatement ps = conn.prepareStatement("SELECT max_borrow_limit, loan_duration_days FROM system_settings WHERE id = 1")) {
            ResultSet rs = ps.executeQuery();
            if (rs.next()) {
                maxBorrow = rs.getInt("max_borrow_limit");
                durationDays = rs.getInt("loan_duration_days");
            }
        } catch (Exception ignored) {}
        return new int[]{maxBorrow, durationDays};
    }

    public double getDailyFineRate() {
        try (PreparedStatement ps = conn.prepareStatement("SELECT daily_fine_rate FROM system_settings WHERE id = 1")) {
            ResultSet rs = ps.executeQuery();
            if (rs.next()) return rs.getDouble("daily_fine_rate");
        } catch (Exception ignored) {}
        return 5.0;
    }

    // BARKOD İLE ÖDÜNÇ VERME (Üye limiti + Kopya müsaitliği + State geçişi)
    public void borrowBookByBarcode(int userId, String barcode) throws Exception {
        int[] settings = getSettings();
        int maxBorrow = settings[0];
        int durationDays = settings[1];

        // 1. Üyenin aktif ödünç sayısı kontrolü
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT COUNT(*) FROM loans WHERE user_id = ? AND return_date IS NULL")) {
            ps.setInt(1, userId);
            ResultSet rs = ps.executeQuery();
            if (rs.next() && rs.getInt(1) >= maxBorrow) {
                throw new Exception("Üye maksimum ödünç limitine (" + maxBorrow + " kitap) ulaşmış!");
            }
        }

        // 2. Barkoda göre kopyayı bul
        int copyId = -1;
        String status = null;
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT id, status FROM book_copies WHERE barcode = ?")) {
            ps.setString(1, barcode);
            ResultSet rs = ps.executeQuery();
            if (rs.next()) {
                copyId = rs.getInt("id");
                status = rs.getString("status");
            }
        }
        if (copyId == -1) throw new Exception("Bu barkoda sahip kitap kopyası bulunamadı: " + barcode);
        if ("LOST".equals(status) || "DAMAGED".equals(status)) {
            throw new Exception("Bu kopya KAYIP veya HASARLI olduğu için ödünç verilemez!");
        }

        // 3. State deseni ile durum geçişi
        BookCopyContext copy = new BookCopyContext(copyId, status);
        copy.borrow(); // Ödünçteyse burada hata fırlatır

        // 4. Kopyayı güncelle
        try (PreparedStatement ps = conn.prepareStatement("UPDATE book_copies SET status = ? WHERE id = ?")) {
            ps.setString(1, copy.getStatusName());
            ps.setInt(2, copyId);
            ps.executeUpdate();
        }

        // 5. Ödünç kaydı ekle (Sistem ayarlarındaki süre kadar)
        LocalDate today = LocalDate.now();
        LocalDate dueDate = today.plusDays(durationDays);
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO loans (user_id, copy_id, borrow_date, due_date) VALUES (?, ?, ?, ?)")) {
            ps.setInt(1, userId);
            ps.setInt(2, copyId);
            ps.setString(3, today.toString());
            ps.setString(4, dueDate.toString());
            ps.executeUpdate();
        }
    }

    // İADE ALMA (Gecikme gün ve ceza hesabı + Observer bildirimi)
    public double returnBook(int loanId) throws Exception {
        int userId = 0, copyId = 0;
        String dueDateStr = null;

        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT user_id, copy_id, due_date FROM loans WHERE id = ? AND return_date IS NULL")) {
            ps.setInt(1, loanId);
            ResultSet rs = ps.executeQuery();
            if (!rs.next()) throw new Exception("Aktif ödünç kaydı bulunamadı.");
            userId = rs.getInt("user_id");
            copyId = rs.getInt("copy_id");
            dueDateStr = rs.getString("due_date");
        }

        LocalDate today = LocalDate.now();
        LocalDate dueDate = LocalDate.parse(dueDateStr);
        long overdueDays = Math.max(0, ChronoUnit.DAYS.between(dueDate, today));
        double dailyRate = getDailyFineRate();
        double fine = fineStrategy.calculateFine(overdueDays, dailyRate);

        BookCopyContext copy = new BookCopyContext(copyId, "BORROWED");
        copy.returnCopy();

        try (PreparedStatement ps = conn.prepareStatement("UPDATE book_copies SET status = ? WHERE id = ?")) {
            ps.setString(1, copy.getStatusName());
            ps.setInt(2, copyId);
            ps.executeUpdate();
        }

        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE loans SET return_date = ?, fine_amount = ? WHERE id = ?")) {
            ps.setString(1, today.toString());
            ps.setDouble(2, fine);
            ps.setInt(3, loanId);
            ps.executeUpdate();
        }

        if (fine > 0) {
            publisher.notifyAllObservers(new PenaltyNotification(userId,
                    overdueDays + " gün gecikme nedeniyle ceza: " + fine + " TL"));
        }

        return fine;
    }

    // Rezervasyonu uygun kopyayla eşleştir (Observer ile üyeye bildirim)
    public void assignReservationToCopy(int reservationId, String barcode) throws Exception {
        int userId = -1, copyId = -1;
        String copyStatus = null;

        try (PreparedStatement ps = conn.prepareStatement("SELECT user_id FROM reservations WHERE id = ? AND status = 'WAITING'")) {
            ps.setInt(1, reservationId);
            ResultSet rs = ps.executeQuery();
            if (!rs.next()) throw new Exception("Bekleyen (WAITING) rezervasyon bulunamadı.");
            userId = rs.getInt("user_id");
        }

        try (PreparedStatement ps = conn.prepareStatement("SELECT id, status FROM book_copies WHERE barcode = ?")) {
            ps.setString(1, barcode);
            ResultSet rs = ps.executeQuery();
            if (!rs.next()) throw new Exception("Barkod bulunamadı: " + barcode);
            copyId = rs.getInt("id");
            copyStatus = rs.getString("status");
        }

        if (!"AVAILABLE".equals(copyStatus)) {
            throw new Exception("Sadece Rafta/Mevcut (AVAILABLE) durumundaki bir kopya rezervasyona atanabilir.");
        }

        BookCopyContext copy = new BookCopyContext(copyId, copyStatus);
        copy.reserve();

        try (PreparedStatement ps = conn.prepareStatement("UPDATE book_copies SET status = ? WHERE id = ?")) {
            ps.setString(1, copy.getStatusName());
            ps.setInt(2, copyId);
            ps.executeUpdate();
        }

        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE reservations SET assigned_copy_id = ?, status = 'READY' WHERE id = ?")) {
            ps.setInt(1, copyId);
            ps.setInt(2, reservationId);
            ps.executeUpdate();
        }

        publisher.notifyAllObservers(new ReservationNotification(userId,
                "Rezervasyonunuz (#" + reservationId + ") hazır! Ayrılan kopya barkodu: " + barcode));
    }
}