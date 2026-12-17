# Kütüphane Yönetim Sistemi (Library Management System)

Kırklareli Üniversitesi Mühendislik Fakültesi Yazılım Mimarisi ve Tasarımı dersi kapsamında **Java**, **JavaFX** ve **SQLite** kullanılarak geliştirilmiş masaüstü tabanlı Kütüphane Yönetim Sistemi.

## Projenin Amacı
Bir kütüphanenin kitap kataloğu, fiziksel kopya/envanter takibi, üyelik yönetimi, barkodlu ödünç/iade işlemleri, gecikme cezası hesaplama ve rezervasyon süreçlerini rol tabanlı yetkilendirme ve kalıcı veritabanı ile merkezi olarak yönetmektir.

## Temel Özellikler
- **CRUD İşlemleri:** Kitaplar, fiziksel kopyalar, kullanıcılar, ödünç kayıtları ve rezervasyonlar üzerinde ekleme, okuma, güncelleme ve silme işlemleri.
- **Rol Bazlı Yetkilendirme (RBAC):** `ADMIN`, `STAFF` ve `MEMBER` rollerine göre dinamik olarak sınırlandırılmış arayüz ve işlemler.
- **İş Kuralları ve Doğrulama:** Aynı ISBN/barkod tekrarı, ödünçteki kopyanın tekrar verilmesi veya ödünç limitinin aşılması gibi geçersiz işlemlerin engellenmesi ve bilgilendirme mesajları.
- **Rezervasyon ve Bildirim Sistemi:** Üyelerin rezervasyon talebi oluşturması, personelin rezervasyona kopya ataması ve üyeye otomatik bildirim düşmesi.
- **Kalıcı Veritabanı:** Tüm veriler `library.db` (SQLite) dosyasında saklanır; uygulama kapatılıp açıldığında veriler korunur.

## Kullanıcı Rolleri
| Rol | Yetki Özeti |
| :--- | :--- |
| **ADMIN (Yönetici)** | Tüm sekmelere ve işlemlere tam erişim. Tüm kullanıcıları yönetme, rol değiştirme, tüm şifreleri güncelleme ve sistem ayarlarını (limit, süre, günlük ceza) düzenleme. |
| **STAFF (Personel)** | Kitap/kopya CRUD, barkodla ödünç/iade, rezervasyona kopya atama, `MEMBER` ekleme/güncelleme/silme ve `MEMBER` veya kendi şifresini güncelleme. |
| **MEMBER (Üye)** | Katalog arama, rezervasyon oluşturma ve kendi bekleyen/hazır rezervasyonunu iptal etme, ödünç/geçmiş/ceza ve bildirim görüntüleme, profil ve şifre güncelleme. |

## Kullanılan Teknolojiler ve Mimari
- **Dil:** Java (JDK 17+)
- **Arayüz:** JavaFX
- **Veritabanı:** SQLite (`library.db`)
- **Mimari:** Facade tabanlı katmanlı mimari
- **Tasarım Desenleri (6 Adet):**
  - **Singleton:** `DatabaseConnection` (Tek veritabanı bağlantısı)
  - **Factory:** `UserFactory`, `BaseUser` (Role göre kullanıcı nesnesi üretimi)
  - **Observer:** `NotificationObserver`, `DatabaseNotificationObserver` (Otomatik bildirim)
  - **State:** `BookCopy`, `CopyState`, `AvailableState`, `BorrowedState`, `ReservedState` (Kopya durum yönetimi)
  - **Strategy:** `FineStrategy`, `StandardFineStrategy` (Gecikme cezası hesabı)
  - **Facade:** `LibraryFacade` (Arayüzü karmaşık iş mantığından izole etme)
- **Abstract Sınıflar (2 Adet):** `BaseUser` ve `CopyState`

## Kurulum ve Çalıştırma
1. **Gereksinimler:** Bilgisayarınızda Java JDK (17 veya üzeri) ve JavaFX SDK kurulu olmalıdır.
2. **Depoyu Klonlayın:**
   ```bash
   git clone [https://github.com/Thyilmaz/Kutuphane-Yonetim-Sistemi.git](https://github.com/Thyilmaz/Kutuphane-Yonetim-Sistemi.git)

   Ekip Üyeleri
Taha Yılmaz (1240505082) – (https://github.com/Thyilmaz)

Eyüp Ensar Temel (1240505032) – 
