# Cüzdan Takip – Görev Listesi

> [PROJE_PLANI.md](PROJE_PLANI.md) Bölüm 16'daki fazların alt görevlere bölünmüş hali. Görevler sırayla yapılır; aynı faz içinde bağımsız olanlar paralel ilerleyebilir. Tamamlanan görev `[x]` ile işaretlenir.
>
> **Çalışma düzeni:** Ayrı dal açılmaz; işler anlamlı commit'ler halinde doğrudan `main`'e gönderilir. Bir faz, altındaki **“Bitti sayılır”** maddelerinin hepsi elle denenip doğrulanınca kapanır.
>
> **Olaylar hakkında not:** RabbitMQ Faz 6'da kurulur. Faz 1–5'te servisler olayları Spring `ApplicationEvent` olarak yayınlar (`UserRegisteredEvent` gibi). Faz 6'da bu olaylar bir adaptör ile RabbitMQ'ya bağlanır. Böylece önceki fazlardaki iş kodu değişmez.

---

## Faz 0 – Altyapı

**Hedef:** Tüm servislerin üzerine kurulacağı ortak zemin. Henüz iş özelliği yok.

### Repo ve ortam
- [x] **0.1 Repo düzeni:** `.gitignore` (Java, Node, IDE, `.env`), `.gitattributes` (satır sonlarını LF'e sabitler), `.editorconfig`, `.env.example`
- [x] **0.2 Docker altyapısı:** `docker-compose.yml` içinde MySQL 8, Redis 7 ve RabbitMQ (management) konteynerleri, healthcheck'leri ve kalıcı volume'ları. `infra/mysql/init.sql` ile 4 veritabanı ve her servise ayrı DB kullanıcısı

### Backend ortak yapı
- [x] **0.3 Maven parent pom:** Java 21, Spring Boot 4.x parent, Spring Cloud BOM, ortak sürümler (MapStruct, Lombok, jjwt, springdoc, ShedLock), modül listesi
- [x] **0.4 common-lib, hata yönetimi:** `ErrorResponse`, `BaseException` ve alt sınıfları, `ErrorCode` arayüzü, `GlobalExceptionHandler` (Spring Boot auto-configuration ile her serviste otomatik devreye girer), `PageResponse<T>`
- [x] **0.5 common-lib, güvenlik:** JWT doğrulama (`JwtValidator`), `JwtAuthenticationFilter`, `CurrentUser` (giriş yapmış kullanıcının id/rol bilgisi), `/internal/**` için `InternalApiKeyFilter`, varsayılan `SecurityFilterChain`
- [x] **0.6 common-lib, diğer:** `BaseEntity` (`created_at`/`updated_at` audit), `CorrelationIdFilter` + MDC log deseni, Feign `RequestInterceptor` (internal key + correlation id) ve `FeignErrorDecoder`, `EventEnvelope`

### Servisler
- [x] **0.7 discovery-server:** Eureka sunucusu
- [x] **0.8 api-gateway:** route tablosu (PROJE_PLANI §8.5), JWT global filtresi, `/internal/**` engeli, CORS, correlation id üretimi, standart formatta hata yanıtı (`ErrorWebExceptionHandler`)
- [x] **0.9 Servis iskeletleri:** auth, budget, group ve notification için boş Spring Boot uygulamaları. Her biri Eureka'ya kaydolur; actuator health, Flyway bağlantısı ve Swagger hazır. Her birinde test için `GET /api/{servis}/ping`

### Frontend
- [x] **0.10 Angular iskeleti:** proje oluşturma, Bootstrap 5 + SCSS tema (`_variables.scss`: renkler, gelir yeşil / gider kırmızı), ng-apexcharts kurulumu, `core/shared/features` klasörleri, `environment` (apiUrl), geliştirme proxy'si
- [x] **0.11 Layout:** sidebar (mobilde açılır-kapanır), üst bar, lazy-loaded route yapısı, 404 sayfası
- [x] **0.12 Ortak altyapı:** `ErrorInterceptor`, toast servisi, global loading göstergesi, `ConfirmModal`, `EmptyState`, para formatı pipe'ı (`1.234,56 ₺`), Türkçe locale

**Bitti sayılır:**
- `docker compose up -d` ile MySQL, Redis ve RabbitMQ sağlıklı (healthy) çalışıyor
- 4 servis ve gateway Eureka panelinde görünüyor
- `GET localhost:8080/api/budget/ping` gateway üzerinden yanıt veriyor; `/internal/**` isteği 404 dönüyor
- Bir serviste bilerek fırlatılan istisna standart `ErrorResponse` formatında dönüyor
- Angular layout açılıyor, menü mobilde çalışıyor

---

## Faz 1 – Kimlik Doğrulama

**Hedef:** Kayıt, giriş, oturum yönetimi ve profil.

### auth-service
- [x] **1.1 Şema:** Flyway `V1` ile `users` ve `announcements` tabloları. İlk admin, açılışta `.env`'deki bilgilerle oluşturulur (`ApplicationRunner`; şifre BCrypt ile hash'lenir, admin zaten varsa atlanır)
- [x] **1.2 Katmanlar:** `User` entity, repository, DTO'lar, MapStruct mapper
- [x] **1.3 Kayıt:** doğrulama (e-posta formatı; şifre en az 8 karakter, harf + rakam), e-posta tekilliği (`USER_EMAIL_EXISTS`), BCrypt, `UserRegisteredEvent`
- [x] **1.4 Giriş:** access token üretimi (15 dk), refresh token (Redis, 7 gün, HttpOnly cookie), engelli (`BANNED`) ve pasif hesap kontrolü, `last_login_at` güncelleme
- [x] **1.5 Brute force:** 15 dk içinde 5 hatalı giriş → `AUTH_ACCOUNT_LOCKED`
- [x] **1.6 Refresh ve logout:** refresh token rotasyonu; logout'ta refresh token silinir, access token'ın `jti`'si kara listeye eklenir
- [x] **1.7 Profil:** `GET/PUT /api/users/me` (`UserUpdatedEvent`), şifre değiştirme. *Hesap kapatma Faz 5'te eklenir (grup bakiyesi kontrolü gerekiyor).*
- [x] **1.8 Internal uç noktalar:** `/internal/users/{id}`, `/batch`, `/by-email`, `/{id}/contact`, `/active-ids`
- [x] **1.9 Testler:** kayıt/giriş servis testleri; güvenlik testleri (token yok → 401, süresi dolmuş token → 401, kara listedeki token → 401)

### api-gateway
- [x] **1.10 Gateway güvenliği:** Redis kara liste kontrolü, Redis rate limiter (kullanıcı başına ve login için IP başına), herkese açık route'lar

### Frontend
- [x] **1.11 AuthService:** access token bellekte (signal), kullanıcı bilgisi, uygulama açılırken sessiz refresh (`provideAppInitializer`)
- [x] **1.12 AuthInterceptor:** `Bearer` başlığı; 401 gelince tek bir refresh isteği atılır, bekleyen istekler sıraya alınıp yeni token'la tekrar gönderilir; refresh başarısızsa login'e yönlendirir
- [x] **1.13 Guard'lar:** `authGuard`, `guestGuard`, `adminGuard`
- [x] **1.14 Ekranlar:** Giriş, Kayıt (sunucudan gelen doğrulama hatalarını form alanlarına basar), Profil (bilgiler + şifre değiştir), üst bardaki çıkış butonu

**Bitti sayılır:**
- Kayıt ol → giriş yap → sayfayı yenile → oturum korunuyor
- Çıkış yaptıktan sonra eski access token gateway'de reddediliyor
- 5 hatalı denemede hesap 15 dk kilitleniyor
- Giriş yapmamış kullanıcı korumalı sayfaya giremiyor; USER, `/admin`'e giremiyor

---

## Faz 2 – Bütçe Çekirdeği (Kategoriler, Gelir/Gider)

**Hedef:** Gelir ve gider takibi; filtreleme ve sayfalama.

### budget-service
- [x] **2.1 Şema:** `categories`, `transactions`, `processed_events` tabloları ve sistem kategorileri seed'i (Maaş, Ek Gelir, Market, Fatura, Kira, Ulaşım, Eğlence, Abonelik, Sağlık, Grup Harcaması, Diğer)
- [x] **2.2 Redis cache konfigürasyonu:** `RedisCacheManager`, JSON serializer, cache başına TTL
- [x] **2.3 Kategoriler:** sistem kategorileri + kullanıcının kendi kategorileri. Kullanılan kategori silinmek istenirse pasifleştirilir. `@Cacheable` / `@CacheEvict`
- [x] **2.4 İşlem CRUD:** sahiplik kontrolü (`findByIdAndUserId`; başkasının kaydı → 404), soft delete, `source`'a göre `editable` bayrağı ve `TRANSACTION_NOT_EDITABLE` kontrolü, kategori tipi ile işlem tipinin uyumu
- [x] **2.5 Filtreleme:** JPA `Specification` (tip, kategori, tarih aralığı, tutar aralığı, ödeme yöntemi, kaynak, metin arama), `Pageable`, sıralama alanları için beyaz liste, en fazla 2 yıllık tarih aralığı, `size` en fazla 100. Yanıtta filtrelenmiş kayıtların toplam tutarı
- [x] **2.6 Admin sistem kategorileri:** `/api/admin/categories` CRUD
- [x] **2.7 Testler:** Specification testleri, sahiplik testleri, doğrulama testleri

### Frontend
- [x] **2.8 Ortak bileşenler:** sayfalı tablo, filtre paneli (aktif filtre sayısı rozeti, “Temizle” butonu), tarih aralığı seçici, kategori rozeti. Filtreler URL query param'larıyla senkron; arama kutusunda 400 ms debounce
- [x] **2.9 Gelirler / Giderler:** aynı bileşen, `type` route parametresiyle. Ekle/düzenle modalı (Reactive Forms), silme onayı, filtrelenmiş toplam. Düzenlenemeyen kayıtlarda kaynak rozeti gösterilir
- [x] **2.10 Kategoriler:** sistem kategorileri (salt okunur) + kendi kategorilerim (ikon ve renk seçici)

**Bitti sayılır:**
- Gelir ve gider eklenebiliyor, düzenlenebiliyor, silinebiliyor
- Filtreler sayfa yenilendiğinde korunuyor; sayfalama ve sıralama çalışıyor
- Başka kullanıcının işlem id'si ile istek atılınca 404 dönüyor

---

## Faz 3 – Abonelik, Fatura, Bütçe ve Job'lar

**Hedef:** Düzenli ödemeler, bütçe limitleri ve zamanlanmış işler.

### budget-service
- [x] **3.1 Şema:** `subscriptions`, `bills`, `budgets` tabloları. *Not: `CategoryService.isUsed` şu an yalnızca `transactions`'a bakıyor; bu üç tablo da kontrol edilecek şekilde genişletilmeli (yoksa kullanılan kategori silinmeye çalışılınca FK hatası alınır).*
- [x] **3.2 Tarih yardımcısı:** sonraki ödeme tarihi hesaplama (haftalık/aylık/yıllık; ay sonu durumları: 31 Ocak → 28/29 Şubat → 31 Mart) ve birim testleri
- [x] **3.3 Abonelikler:** CRUD, durum değiştirme (durdur/devam/iptal), yaklaşan yenilemeler, aylığa normalize edilmiş toplam maliyet
- [x] **3.4 Faturalar:** CRUD, `pay` (gider kaydı oluşur; `MONTHLY` ise sonraki ayın faturası açılır), durum geçiş kuralları
- [x] **3.5 Bütçeler:** CRUD, geçen ayı kopyalama, `status` uç noktası (limit / harcanan / kalan / yüzde)
- [x] **3.6 Bütçe eşiği kontrolü:** işlem eklenince veya güncellenince %80 ve %100 eşiklerini kontrol eder. `last_alert_level` aynı uyarının tekrar gitmesini engeller. `BudgetThresholdExceededEvent`
- [x] **3.7 ShedLock:** Redis lock provider, `@EnableSchedulerLock`, saat dilimi Europe/Istanbul
- [x] **3.8 Job'lar:** `SubscriptionChargeJob` (kaçırılmış günleri telafi eder, `end_date` kontrolü), `SubscriptionReminderJob`, `BillReminderJob`, `BillOverdueJob`. Cron ifadeleri `application.yml`'da. Job'ları elle tetiklemek için sadece `dev` profilinde `POST /internal/jobs/{name}/run`
- [x] **3.9 Testler:** job senaryoları (3 gün kapalı kalan servisin telafisi, bitiş tarihi geçmiş abonelik), bütçe eşik testleri

### Frontend
- [x] **3.10 Abonelikler:** kart görünümü, durum sekmeleri ve arama (frontend'de filtrelenir), aylık ve yıllık toplam maliyet
- [x] **3.11 Faturalar:** durum sekmeleri, kalan gün rozeti (kırmızı/sarı/yeşil), ödeme modalı
- [x] **3.12 Bütçeler:** ay seçici, renkli ilerleme çubukları (<%80 yeşil, %80–100 sarı, >%100 kırmızı), “geçen ayı kopyala”

**Bitti sayılır:**
- Job elle tetiklenince, tarihi gelmiş abonelik için gider kaydı oluşuyor ve sonraki ödeme tarihi doğru ilerliyor
- Faturayı ödeyince gider kaydı oluşuyor; aylık faturanın sonraki ayı otomatik açılıyor
- Bütçenin %80'i aşılınca olay bir kez yayınlanıyor (log'da görülür), tekrar gitmiyor

---

## Faz 4 – Dashboard ve Grafikler

**Hedef:** ApexCharts ile görsel raporlama.

### budget-service
- [x] **4.1 Rapor sorguları:** kategori dağılımı, aylık trend (verisi olmayan aylar 0 ile doldurulur), günlük harcama, bütçe vs gerçekleşen, abonelik dağılımı, ödeme yöntemleri. `GROUP BY` sorguları, ApexCharts'ın beklediği formatta DTO'lar
- [x] **4.2 Dashboard özeti:** KPI'lar, yaklaşan abonelik ve faturalar, son işlemler, bütçe durumu. *`groupSummary` Faz 5'te eklenir.*
- [x] **4.3 Cache:** dashboard ve raporlar Redis'te; işlem veya bütçe değişince o kullanıcının anahtarları silinir
- [x] **4.4 MonthlySummaryJob:** geçen ayın özeti, `MonthlySummaryReadyEvent`
- [x] **4.5 Performans:** ~10.000 işlemlik test verisi üreten betik; ana sorgular `EXPLAIN` ile kontrol edilir, index'ler doğrulanır

### Frontend
- [x] **4.6 Grafik bileşenleri:** donut, bar, line ve area için sarmalayıcı bileşenler. Ortak tema: ₺ formatı, Türkçe ay adları, kategori renkleri, boş veri ve yükleniyor durumları
- [x] **4.7 Dashboard:** KPI kartları, 3 grafik, yaklaşan ödemeler, son işlemler, bütçe çubukları, ay seçici; ilk kullanım için boş durum (“İlk gelirini ekle”)
- [x] **4.8 Raporlar:** tarih aralığı filtresiyle tüm grafiklerin büyük hali

**Bitti sayılır:**
- Grafikler gerçek veriyle doğru toplamları gösteriyor (elle hesapla karşılaştırılır)
- Yeni gider eklenince dashboard güncel veriyi gösteriyor (cache doğru temizleniyor)
- 10.000 işlemde dashboard 500 ms'nin altında yükleniyor

---

## Faz 5 – Grup ve Ortak Harcamalar

**Hedef:** Grup yönetimi, harcama bölüştürme, borç ve alacak.

### group-service
- [x] **5.1 Şema:** `expense_groups`, `group_members`, `group_invitations`, `group_expenses`, `expense_shares`, `settlements`, `processed_events`
- [x] **5.2 Yetki servisi:** `GroupAccessService` (`requireMember`, `requireOwner`, `requireExpenseEditor`). Tüm grup uç noktaları bu kontrolleri kullanır
- [x] **5.3 Gruplar:** CRUD, davet kodu üretimi ve yenileme, arşivleme (bakiyeler 0 olmalı), sahiplik devri. `inviteCode` alanı sadece OWNER'a döner
- [x] **5.4 Feign → auth (S1, S2):** Resilience4j (circuit breaker, timeout, retry), kullanıcı bilgisi Redis cache'i, fallback davranışları
- [x] **5.5 Davetler:** gönderme ve iptal (OWNER), grubun bekleyen davetleri, davetlerim, kabul/ret, kod ile katılma, `InvitationExpiryJob`. Kayıtlı olmayan e-postaya gönderilen davet, kullanıcı kayıt olunca eşleşir
- [x] **5.6 Üyeler:** listeleme, çıkarma (OWNER; üyenin bakiyesi 0 olmalı), ayrılma (OWNER önce sahipliği devretmeli)
- [x] **5.7 Bölüştürme hesaplayıcı:** `SplitCalculator` (EQUAL / EXACT / PERCENTAGE, kuruş yuvarlama). Bağımsız sınıf; kapsamlı birim testleri (100 TL / 3 kişi, %33,33 senaryoları)
- [x] **5.8 Grup harcamaları:** CRUD, filtreleme ve sayfalama, düzenleme yetkisi (harcamayı ekleyen veya OWNER), `GroupExpenseCreated/Updated/DeletedEvent`
- [x] **5.9 Bakiye ve borç sadeleştirme:** net bakiye hesabı, sadeleştirme algoritması, Redis cache (harcama veya ödeme değişince silinir), birim testleri
- [x] **5.10 Borç kapatma (settlement):** oluşturma (tutar borçtan fazla olamaz), onaylama ve reddetme (sadece alacaklı)
- [x] **5.11 Özetler ve raporlar:** `/api/groups/me/summary`, `/internal/groups/users/{id}/balance-summary`, `/internal/stats`, grup grafik uç noktaları
- [x] **5.12 DebtReminderJob:** borçlu üyeleri bulur, `DebtReminderEvent`

### Diğer servisler
- [x] **5.13 budget → group Feign (S3):** dashboard'daki `groupSummary`; group-service kapalıysa `null` döner
- [x] **5.14 auth → group Feign (S8):** hesap kapatma (`DELETE /api/users/me`); grup bakiyesi 0 değilse `GROUP_BALANCE_NOT_ZERO`

### Frontend
- [x] **5.15 Gruplar:** grup kartları (benim bakiyem yeşil/kırmızı), grup oluşturma modalı, kod ile katılma, bekleyen davetler
- [x] **5.16 Grup detayı, Harcamalar sekmesi:** liste ve filtre; harcama modalı ve pay editörü (bölüştürme tipine göre alanlar değişir, kalan tutar canlı gösterilir, toplam tutmazsa kaydet butonu pasif)
- [x] **5.17 Grup detayı, Bakiyeler ve Ödemeler sekmeleri:** “kim kime ne kadar” listesi, “Ödeme yap” modalı, onay bekleyen ödemeler için Onayla/Reddet
- [x] **5.18 Grup detayı, Üyeler ve İstatistik sekmeleri:** OWNER'a özel bölümler (davet et, kodu kopyala, bekleyen davetler, üye çıkar, sahiplik devri, grubu düzenle/arşivle); grup grafikleri
- [x] **5.19 Dashboard grup kartı** ve Profil'de “hesabı kapat”

**Bitti sayılır:**
- 3 kullanıcıyla uçtan uca: grup kur → davet et → kabul et → farklı bölüştürme tipleriyle harcama ekle → bakiyeler elle hesapla tutuyor → ödeme bildir → alacaklı onaylıyor → bakiye sıfırlanıyor
- MEMBER; davet gönderemiyor, davet kodunu göremiyor, başkasının harcamasını düzenleyemiyor (API seviyesinde 403)
- group-service kapatılınca kişisel dashboard yine açılıyor

---

## Faz 6 – RabbitMQ Olayları ve Bildirimler

**Hedef:** Asenkron akışlar ve bildirim sistemi.

### Ortak
- [x] **6.1 common-lib mesajlaşma:** `EventEnvelope`; `ApplicationEvent` → RabbitMQ adaptörü (`@TransactionalEventListener(AFTER_COMMIT)`); correlation id'nin mesaj başlığında taşınması; idempotent tüketici yardımcısı (`processed_events`)
- [x] **6.2 Topoloji:** `cuzdan.events` exchange, kuyruklar, bağlamalar (binding), `cuzdan.dlx` ve DLQ'lar, retry ayarı (3 deneme, üstel bekleme), JSON converter, publisher confirms
- [x] **6.3 Üreticileri bağlama:** auth (`user.*`, `admin.announcement.created`), group (`group.*`), budget (`budget.*`, `subscription.*`, `bill.*`, `monthly.*`) — `admin.announcement.created` yayını, duyuru oluşturma ile birlikte 7.3'te

### Tüketiciler
- [x] **6.4 budget, grup harcamasını yansıtma:** `group.expense.*` → her katılımcının payı için `source=GROUP` gider kaydı oluşturma, güncelleme ve silme (“Grup Harcaması” kategorisi). Bütçe eşiği kontrolü de çalışır
- [x] **6.5 group, kullanıcı olayları:** `user.updated` → ad/e-posta kopyalarını günceller; `user.deactivated` → üye durumunu `USER_PASSIVE` yapar, gerekirse sahipliği otomatik devreder
- [x] **6.6 notification-service:** şema (`notifications`, `notification_preferences`, `processed_events`); `user.registered` ile varsayılan tercihler; her olay tipi için Türkçe bildirim şablonu; tercih kontrolü
- [x] **6.7 Duyuru dağıtımı:** `admin.announcement.created` → Feign S5 ile aktif kullanıcılar alınır, bildirimler toplu (batch) eklenir
- [x] **6.8 Bildirim API'si:** liste, okunmamış sayısı (Redis), okundu işaretleme, tümünü okundu yapma, silme, tercihler
- [x] **6.9 NotificationCleanupJob**
- [x] **6.10 Hata senaryosu testi:** tüketicide bilerek hata üretilir → 3 deneme → mesaj DLQ'ya düşer; aynı olay iki kez gönderilince bir kez işlenir
- [x] **6.11 (Opsiyonel) E-posta:** MailHog, Feign S4, tercih kontrolü

### Frontend
- [x] **6.12 Bildirim zili:** okunmamış sayısı rozeti; 30 sn'de bir sorar, sekme arka plandayken durur; açılır menüde son 5 bildirim
- [x] **6.13 Bildirimler sayfası:** okunmuş/okunmamış ve tür filtresi, tümünü okundu yap; tıklayınca `ref_type`/`ref_id`'ye göre ilgili sayfaya gider
- [x] **6.14 Bildirim tercihleri:** Profil sayfasında aç/kapa düğmeleri

**Bitti sayılır:**
- Grup harcaması eklenince her katılımcının kişisel giderlerinde payı görünüyor; harcama silinince yansıyan kayıtlar da siliniyor
- Diğer üyeler bildirim alıyor; tercihi kapalı olan almıyor
- Notification-service kapalıyken oluşan olaylar, servis açılınca işleniyor (mesaj kaybı yok)

---

## Faz 7 – Admin Paneli

**Hedef:** Sınırlı yetkili yönetim paneli (finansal veriye erişim yok).

### Backend
- [x] **7.1 Kullanıcı yönetimi:** filtreli ve sayfalı liste, detay, durum ve rol değiştirme. Kurallar: admin kendini engelleyemez, son admin'in rolü kaldırılamaz. Engellenen kullanıcının oturumu hemen düşer (`auth:banned:{userId}` anahtarı gateway'de kontrol edilir; refresh token'ları silinir)
- [x] **7.2 İstatistikler:** budget ve group'ta `/internal/stats`; auth'ta Feign S6 ve S7 (fallback ile) üzerinden `/api/admin/dashboard`; aylık kayıt grafiği verisi
- [x] **7.3 Duyurular:** oluşturma ve geçmiş listesi; `admin.announcement.created`
- [x] **7.4 Testler:** admin yetki testleri (USER → 403), kural testleri

### Frontend
- [x] **7.5 Admin layout:** ayrı menü, `adminGuard`
- [x] **7.6 Ekranlar:** Admin Dashboard, Kullanıcı Yönetimi (onay modalları ile), Sistem Kategorileri, Duyurular

**Bitti sayılır:**
- Engellenen kullanıcı en geç bir sonraki isteğinde dışarı atılıyor
- Duyuru tüm aktif kullanıcılara bildirim olarak düşüyor
- Admin hiçbir uç noktadan kullanıcının işlem veya grup verisine ulaşamıyor

---

## Faz 8 – Sağlamlaştırma ve Teslim

**Hedef:** Tek komutla çalışan, test edilmiş, belgelenmiş sürüm.

- [x] **8.1 Dockerfile'lar:** her servis için multi-stage (Maven build → JRE 21); frontend için Node build → nginx (SPA fallback ve `/api` proxy'si)
- [x] **8.2 Tam docker-compose:** tüm servisler, healthcheck'ler, `depends_on: service_healthy`, `.env` değişkenleri
- [ ] **8.3 Swagger:** gateway üzerinden tüm servislerin API dokümanları tek yerde
- [ ] **8.4 Demo verisi:** sadece `dev` profilinde demo kullanıcılar, grup ve işlemler (sunum için)
- [ ] **8.5 Test tamamlama:** kritik iş kurallarında eksik testler; (opsiyonel) Testcontainers ile entegrasyon testleri
- [ ] **8.6 Güvenlik gözden geçirmesi:** tüm uç noktalarda sahiplik kontrolü, `/internal/**` kapalı, gizli bilgiler `.env`'de, CORS, loglarda token veya şifre yok
- [ ] **8.7 Arayüz cilası:** mobil kontrol; boş, yükleniyor ve hata durumları; erişilebilirlik (etiketler, kontrast, klavye ile gezinme)
- [ ] **8.8 README güncellemesi:** kurulum, ortam değişkenleri tablosu, ekran görüntüleri, Swagger bağlantısı
- [ ] **8.9 Son prova:** PROJE_PLANI §14.4'teki kullanıcı akışı temiz bir `docker compose up` sonrası baştan sona denenir

**Bitti sayılır:**
- Repo'yu ilk kez klonlayan biri, README'yi izleyerek `docker compose up` ile sistemi çalıştırabiliyor
- Tüm testler geçiyor
- §14.4 akışı hatasız tamamlanıyor
