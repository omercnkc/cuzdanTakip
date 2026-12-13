# Cüzdan Takip – Kişisel Bütçe ve Ortak Harcama Takip Uygulaması
## Proje Planlama Dokümanı (v1 – Onay Bekliyor)

> Bu doküman, kodlamaya başlamadan önce mimariyi, servisleri, tabloları, API uç noktalarını (endpoint), servisler arası iletişimi, ekranları, rolleri, filtrelemeyi ve zamanlanmış işleri (job) netleştirmek için hazırlandı. Onaylandıktan sonra **Bölüm 16 – Geliştirme Yol Haritası** sırasıyla ilerlenecek. Kararı sizin vermeniz gereken noktalar **Bölüm 17 – Açık Kararlar** başlığında toplandı.

---

## İçindekiler
1. [Kapsam ve Hedefler](#1-kapsam-ve-hedefler)
2. [Teknoloji Yığını](#2-teknoloji-yığını)
3. [Genel Mimari](#3-genel-mimari)
4. [Servisler ve Sorumlulukları](#4-servisler-ve-sorumlulukları)
5. [Servisler Arası İletişim (Senkron / Asenkron)](#5-servisler-arası-iletişim)
6. [Güvenlik (Spring Security + JWT)](#6-güvenlik)
7. [Veritabanı Tasarımı (Tablolar)](#7-veritabanı-tasarımı)
8. [API Endpoint Listesi](#8-api-endpoint-listesi)
9. [Global Hata Yönetimi](#9-global-hata-yönetimi)
10. [Redis Kullanımı](#10-redis-kullanımı)
11. [RabbitMQ Olay (Event) Tasarımı](#11-rabbitmq-olay-tasarımı)
12. [Zamanlanmış İşler (Job)](#12-zamanlanmış-işler)
13. [Roller: Kullanıcı ve Admin](#13-roller-kullanıcı-ve-admin)
14. [Frontend: Ekranlar ve Kullanıcı Deneyimi](#14-frontend-ekranlar)
15. [Filtreleme Stratejisi (Frontend mi Backend mi?)](#15-filtreleme-stratejisi)
16. [Geliştirme Yol Haritası](#16-geliştirme-yol-haritası)
17. [Açık Kararlar](#17-açık-kararlar)
18. [Ekler: Proje Yapısı, Docker, Portlar, Kurallar](#18-ekler)

---

## 1. Kapsam ve Hedefler

### 1.1 Fonksiyonel gereksinimler (dokümandan)
| # | Gereksinim | Karşılayan servis |
|---|---|---|
| F1 | Bireysel bütçe yönetimi (aylık/kategori bazlı limit) | budget-service |
| F2 | Gelir takibi | budget-service |
| F3 | Fatura, market vb. giderlerin takibi | budget-service |
| F4 | Düzenli aboneliklerin takibi | budget-service (+ job) |
| F5 | ApexCharts ile harcama dağılımı grafikleri | budget-service (rapor uç noktaları) + Angular |
| F6 | Grup içi ortak harcamalar ve bölüştürme | group-service |
| F7 | Grup üyelerinin borç/alacak durumları | group-service |

### 1.2 Ek olarak önerilen özellikler (gereksinimleri güçlendirmek için)
- **Bildirim sistemi**: bütçe aşımı, abonelik/fatura hatırlatması, grup harcaması, borç hatırlatması (notification-service + RabbitMQ).
- **Fatura vade takibi**: faturanın son ödeme tarihi, “ödendi” işaretleme, gecikme bildirimi.
- **Grup davetleri**: e-posta ile davet ya da davet kodu ile katılma.
- **Borç kapatma (settlement)**: borçlu “ödedim” der, alacaklı onaylar.
- **Borç sadeleştirme**: “kim kime ne kadar ödemeli” en az sayıda işlemle hesaplanır.
- **Grup harcamasının kişisel bütçeye yansıması**: grupta bana düşen pay, kişisel giderlerime otomatik eklenir (asenkron).
- **Admin paneli**: kullanıcı yönetimi, sistem kategorileri, duyurular, genel istatistikler.

### 1.3 Kapsam dışı (MVP'de yok, ileride eklenebilir)
- Çoklu para birimi ve kur çevirimi (MVP: tek para birimi **TRY**, alanlar hazır tutulur).
- Banka entegrasyonu, fiş/fatura görseli yükleme (OCR).
- Mobil uygulama, gerçek zamanlı WebSocket (MVP'de bildirimler periyodik istekle (polling) alınır).

---

## 2. Teknoloji Yığını

| Katman | Teknoloji | Kullanım amacı |
|---|---|---|
| Dil / Çatı | **Java 21**, **Spring Boot 4.x** | Tüm backend servisleri |
| Mikroservis altyapısı | **Spring Cloud Gateway**, **Eureka (Discovery)**, **OpenFeign**, **Resilience4j** | Yönlendirme, servis keşfi, senkron REST çağrısı, devre kesici (circuit breaker) |
| Güvenlik | **Spring Security**, **JWT (jjwt)**, BCrypt | Kimlik doğrulama ve yetkilendirme |
| Veritabanı | **MySQL 8** (servis başına ayrı şema), **Spring Data JPA**, **Flyway** | Kalıcı veri, şema sürümleme (migration) |
| Önbellek | **Redis** | Cache, refresh token, token kara listesi, rate limit, job kilidi |
| Mesajlaşma | **RabbitMQ** (Spring AMQP) | Asenkron olaylar, bildirimler |
| Job | **Spring `@Scheduled`** + **ShedLock (Redis)** | Zamanlanmış işler, çoklu instance'ta tek çalışma |
| Dokümantasyon | **springdoc-openapi (Swagger UI)** | API dokümantasyonu |
| Eşleme / Yardımcı | **MapStruct**, **Lombok**, Bean Validation | DTO↔Entity dönüşümü, doğrulama |
| Frontend | **Angular (güncel sürüm, standalone component)**, **Bootstrap 5**, **SCSS**, **ng-apexcharts** | Arayüz, grafikler |
| Konteyner | **Docker**, **Docker Compose** | Tüm sistemin tek komutla ayağa kalkması |
| Test | JUnit 5, Mockito, (opsiyonel) Testcontainers | Birim ve entegrasyon testleri |
| Geliştirme e-postası (opsiyonel) | **MailHog** | E-posta bildirimlerini yerelde görmek |

---

## 3. Genel Mimari

```mermaid
flowchart LR
    U[Kullanıcı / Admin<br/>Tarayıcı] --> FE[Angular SPA<br/>Nginx :80]
    FE -->|HTTPS REST + JWT| GW[API Gateway :8080<br/>JWT doğrulama, rate limit,<br/>correlation-id]

    GW --> AUTH[auth-service :8081]
    GW --> BUD[budget-service :8082]
    GW --> GRP[group-service :8083]
    GW --> NOT[notification-service :8084]

    AUTH & BUD & GRP & NOT -. kayıt / keşif .-> EUR[(Eureka :8761)]
    GW -. keşif .-> EUR

    GRP -- Feign --> AUTH
    BUD -- Feign --> GRP
    NOT -- Feign --> AUTH
    AUTH -- Feign --> BUD
    AUTH -- Feign --> GRP

    AUTH -- event --> MQ{{RabbitMQ<br/>cuzdan.events}}
    BUD -- event --> MQ
    GRP -- event --> MQ
    MQ -- consume --> BUD
    MQ -- consume --> GRP
    MQ -- consume --> NOT

    AUTH --- DB1[(auth_db)]
    BUD --- DB2[(budget_db)]
    GRP --- DB3[(group_db)]
    NOT --- DB4[(notification_db)]

    GW & AUTH & BUD & GRP & NOT --- R[(Redis)]
```

**Temel ilkeler**
- **Database per service**: her servisin kendi şeması vardır; başka servisin tablosuna **asla** doğrudan erişilmez. Veri gerekiyorsa Feign (senkron) ya da olay (asenkron) ile alınır.
- **Tek giriş noktası**: Frontend sadece Gateway'e (`/api/**`) konuşur. `/internal/**` uç noktaları Gateway'den dışarı açılmaz.
- **Kullanıcı verisi kopyası (snapshot)**: group-service, üyelerin ad/e-posta bilgisini kendi tablosunda kopya olarak tutar ve `user.updated` olayıyla günceller. Böylece her listelemede auth-service'e gidilmez.
- **Gevşek bağlılık**: “Bir şey oldu, ilgilenen tepki versin” türü işler (bildirim, kişisel bütçeye yansıma) **asenkron** yapılır. “Cevabı hemen lazım” türü işler (davet edilen e-posta kayıtlı mı?) **senkron** yapılır.

---

## 4. Servisler ve Sorumlulukları

| Servis | Port | Sorumluluk | Veritabanı |
|---|---|---|---|
| **discovery-server** | 8761 | Eureka sunucusu. Servisler adlarıyla birbirini bulur (Feign `lb://`). | – |
| **api-gateway** | 8080 | Yönlendirme, JWT doğrulama, Redis kara liste kontrolü, rate limit, CORS, `X-Correlation-Id` üretimi, `/internal/**` engelleme. | – (Redis) |
| **auth-service** | 8081 | Kayıt, giriş, refresh/logout, profil, şifre değişimi, rol yönetimi, admin kullanıcı yönetimi, duyuru oluşturma, admin özet paneli (Feign ile toplar). | auth_db |
| **budget-service** | 8082 | Kategoriler, gelir/gider işlemleri, faturalar, abonelikler, bütçe limitleri, dashboard ve rapor (grafik) verileri, abonelik/fatura job'ları. | budget_db |
| **group-service** | 8083 | Gruplar, üyeler, davetler, ortak harcamalar, paylaşım (split), bakiye ve borç sadeleştirme, borç kapatma, grup raporları, borç hatırlatma job'u. | group_db |
| **notification-service** | 8084 | RabbitMQ olaylarını dinleyip kullanıcı bildirimi üretir, bildirim tercihleri, (opsiyonel) e-posta gönderimi, eski bildirim temizleme job'u. | notification_db |
| **common-lib** (Maven modülü) | – | Ortak hata yönetimi, `ErrorResponse`, istisna sınıfları, JWT doğrulama filtresi, Feign interceptor/ErrorDecoder, olay (event) DTO'ları, `BaseEntity`. | – |

> **Neden ayrı bir report-service yok?** Grafik verileri bütçe verisinin üzerinde basit toplama (aggregation) sorgularıdır; ayrı servis yapmak her sorgu için Feign trafiği yaratır. Rapor uç noktaları budget-service ve group-service içinde tutulur.

---

## 5. Servisler Arası İletişim

### 5.1 Senkron (REST / OpenFeign) çağrı matrisi

| # | Çağıran → Çağrılan | Uç nokta | Ne gönderir | Ne alır | Neden / Ne zaman | Hata durumunda (fallback) |
|---|---|---|---|---|---|---|
| S1 | group → auth | `GET /internal/users/by-email?email=` | e-posta | `{id, firstName, lastName, email, status}` | E-posta ile gruba davet ederken kullanıcının kayıtlı olup olmadığını anlamak | Davet yine oluşturulur, `invitee_user_id = null` (kullanıcı kayıt olunca eşleşir) |
| S2 | group → auth | `GET /internal/users/batch?ids=1,2,3` | id listesi | kullanıcı özet listesi | Üye eklenirken ad/e-posta kopyasını (snapshot) almak. Sonuç Redis'te cache'lenir | Cache'teki veri; yoksa `503 SERVICE_UNAVAILABLE` |
| S3 | budget → group | `GET /internal/groups/users/{userId}/balance-summary` | userId | `{totalOwed, totalReceivable, groupCount}` | Kişisel dashboard'da “grup borç/alacak özeti” kartını doldurmak | `groupSummary = null` döner, dashboard yine açılır (kart “şu an yüklenemedi” gösterir) |
| S4 | notification → auth | `GET /internal/users/{id}/contact` | userId | `{email, firstName}` | E-posta bildirimi göndermek için adres almak (opsiyonel e-posta özelliği) | E-posta atlanır, uygulama içi bildirim yine oluşur |
| S5 | notification → auth | `GET /internal/users/active-ids` | – | aktif kullanıcı id listesi | Admin duyurusunu tüm kullanıcılara dağıtmak | Mesaj yeniden denenir (retry), olmazsa DLQ |
| S6 | auth → budget | `GET /internal/stats` | – | `{totalTransactions, totalSubscriptions, monthlyVolume}` | Admin özet paneli | İlgili alanlar `null` |
| S7 | auth → group | `GET /internal/stats` | – | `{totalGroups, activeGroups, totalGroupExpenses}` | Admin özet paneli | İlgili alanlar `null` |
| S8 | auth → group | `GET /internal/groups/users/{userId}/balance-summary` | userId | `{totalOwed, totalReceivable, groupCount}` | Kullanıcı hesabını kapatmadan önce tüm grup bakiyelerinin 0 olduğunu doğrulamak | İşlem reddedilir (`503`). Bakiye doğrulanamadan hesap kapatılmaz |

**Feign kuralları**
- Servis adlarıyla çağrılır (`@FeignClient(name = "auth-service")`), Eureka üzerinden çözülür.
- `FeignRequestInterceptor`: `X-Internal-Api-Key` ve `X-Correlation-Id` başlıklarını ekler.
- `FeignErrorDecoder`: karşı servisin `ErrorResponse` gövdesini okuyup bizim istisna sınıflarımıza (`ResourceNotFoundException` vb.) çevirir.
- Her Feign istemcisinde Resilience4j **circuit breaker + timeout (2 sn) + retry (2 deneme, sadece GET)**.

### 5.2 Asenkron (RabbitMQ) olay matrisi

| # | Üretici | Olay (routing key) | Tüketici(ler) | Tüketicinin yaptığı iş |
|---|---|---|---|---|
| A1 | auth | `user.registered` | notification | Hoş geldin bildirimi, varsayılan bildirim tercihleri kaydı |
| A2 | auth | `user.updated` | group | `group_members` tablosundaki ad/e-posta kopyalarını günceller |
| A3 | auth | `user.deactivated` | group, notification | group: üyeyi “pasif” gösterir; notification: bildirim üretmeyi durdurur |
| A4 | auth | `admin.announcement.created` | notification | Tüm aktif kullanıcılara `SYSTEM` bildirimi oluşturur (S5 ile id listesi alır) |
| A5 | group | `group.member.invited` | notification | Davet edilen kullanıcıya bildirim (+ opsiyonel e-posta) |
| A6 | group | `group.member.joined` / `group.member.left` | notification | Grup üyelerine bilgi bildirimi (alıcılar olaydaki `memberIds`: notification-service grup üyeliğini tutmaz); çıkarılan kişiye ayrıca bildirim |
| A7 | group | `group.expense.created` | budget, notification | budget: her üyenin payını kişisel gider olarak ekler (`source=GROUP`); notification: üyelere “X, Y TL harcama ekledi, payın Z TL” |
| A8 | group | `group.expense.updated` | budget, notification | budget: yansıyan gider kayıtlarını günceller |
| A9 | group | `group.expense.deleted` | budget, notification | budget: yansıyan gider kayıtlarını siler |
| A10 | group | `group.settlement.created` | notification | Alacaklıya “X sana Y TL ödediğini bildirdi, onayla” |
| A11 | group | `group.settlement.confirmed` / `rejected` | notification | Borçluya sonuç bildirimi |
| A12 | group (job) | `group.debt.reminder` | notification | Borçlu üyeye haftalık hatırlatma |
| A13 | budget | `budget.threshold.exceeded` | notification | “Market bütçenin %80'ine ulaştın” / “%100 aşıldı” |
| A14 | budget (job) | `subscription.charged` | notification | “Netflix 229,99 TL gider olarak eklendi” |
| A15 | budget (job) | `subscription.reminder` | notification | “Spotify 3 gün sonra yenilenecek” |
| A16 | budget (job) | `bill.due.reminder` / `bill.overdue` | notification | Fatura son gün yaklaşıyor / gecikti |
| A17 | budget (job) | `monthly.summary.ready` | notification | Geçen ayın özet bildirimi |

### 5.3 Örnek akışlar (sequence)

**Giriş ve korumalı istek**
```mermaid
sequenceDiagram
    participant FE as Angular
    participant GW as Gateway
    participant A as auth-service
    participant R as Redis
    participant B as budget-service
    FE->>GW: POST /api/auth/login {email, password}
    GW->>A: yönlendir (public route)
    A->>R: login deneme sayacı kontrol (brute force)
    A->>A: BCrypt doğrula, access(15dk)+refresh(7g) üret
    A->>R: refresh token kaydet (TTL 7g)
    A-->>FE: 200 {accessToken, user} + Set-Cookie: refreshToken (HttpOnly)
    FE->>GW: GET /api/transactions (Authorization: Bearer ...)
    GW->>GW: JWT imza + süre kontrolü
    GW->>R: jti kara listede mi?
    GW->>B: yönlendir + X-User-Id, X-User-Role, X-Correlation-Id
    B->>B: common-lib JWT filtresi tekrar doğrular, SecurityContext doldurur
    B-->>FE: 200 sayfalı liste
```

**Grup harcaması ekleme (senkron + asenkron birlikte)**
```mermaid
sequenceDiagram
    participant FE as Angular
    participant G as group-service
    participant MQ as RabbitMQ
    participant B as budget-service
    participant N as notification-service
    FE->>G: POST /api/groups/5/expenses {amount:900, splitType:EQUAL, participants:[1,2,3]}
    G->>G: Üyelik kontrolü, pay hesapla (300/300/300), DB'ye yaz
    G->>G: Redis'teki group:5:balances cache'ini sil
    G-->>FE: 201 Created (kullanıcı beklemez)
    G--)MQ: group.expense.created (transaction commit SONRASI)
    MQ--)B: budget.group-expense.queue
    B->>B: Her katılımcı için 300 TL gider (source=GROUP, kategori "Grup Harcaması")
    B--)MQ: (gerekirse) budget.threshold.exceeded
    MQ--)N: notification.queue
    N->>N: Diğer üyelere bildirim kaydı
```

**Abonelik job'u**
```mermaid
sequenceDiagram
    participant J as SubscriptionChargeJob (00:10)
    participant L as ShedLock (Redis)
    participant DB as budget_db
    participant MQ as RabbitMQ
    J->>L: kilit al "subscriptionChargeJob"
    L-->>J: OK (diğer instance'lar atlar)
    J->>DB: next_billing_date <= bugün AND status=ACTIVE
    loop her abonelik
        J->>DB: gider kaydı ekle (source=SUBSCRIPTION)
        J->>DB: next_billing_date ileri al (aylık +1 ay)
        J--)MQ: subscription.charged
    end
```

---

## 6. Güvenlik

### 6.1 Kimlik doğrulama
- **Access token**: JWT, 15 dk ömür, HS256 (gizli anahtar `.env` üzerinden). İçerik (claims): `sub=userId`, `email`, `role`, `jti`, `iat`, `exp`.
- **Refresh token**: rastgele UUID, 7 gün, **Redis**'te `auth:refresh:{tokenId} → userId` olarak tutulur, tarayıcıya **HttpOnly + Secure + SameSite=Strict cookie** olarak verilir. Her refresh'te yenisi verilir, eskisi silinir (rotation).
- **Access token frontend'de**: bellekte (service signal) tutulur; sayfa yenilenince sessizce `/api/auth/refresh` çağrılır.
- **Logout**: refresh token Redis'ten silinir, access token'ın `jti`'si kalan ömrü kadar `auth:blacklist:{jti}` olarak eklenir.
- **Brute force koruması**: 15 dk içinde 5 hatalı girişte hesap geçici kilitlenir (`auth:login-attempts:{email}`).
- Şifre: BCrypt (strength 10), en az 8 karakter, harf + rakam.

### 6.2 Yetkilendirme
- Roller: `ROLE_USER`, `ROLE_ADMIN`.
- Gateway seviyesi: `/api/admin/**` sadece `ADMIN`; `/api/auth/register|login|refresh` herkese açık; `/internal/**` dışarıya kapalı (404).
- Servis seviyesi (savunma derinliği): her servis common-lib içindeki `JwtAuthenticationFilter` ile token'ı tekrar doğrular; `@PreAuthorize` ile metot bazlı kontrol yapılır.
- **Veri sahipliği (ownership)**: her sorgu `userId` ile filtrelenir (`findByIdAndUserId`). Başkasının kaydına erişim → `404` (varlığını sızdırmamak için 403 değil).
- **Grup yetkisi**: grup verisine sadece aktif üyeler erişir; grubu düzenleme/silme ve üye çıkarma sadece `OWNER`; harcamayı düzenleme/silme sadece harcamayı ekleyen kişi veya `OWNER`.
- **Servisler arası**: `/internal/**` uç noktaları `X-Internal-Api-Key` başlığı ile korunur (job'lar ve olay tüketicileri kullanıcı token'ı olmadan da çağırabilsin diye).

### 6.3 Diğer
- CORS sadece Gateway'de, frontend origin'ine izinli.
- Rate limit: Gateway'de Redis tabanlı, kullanıcı başına 20 istek/sn, login için IP başına 10 istek/dk.
- Hassas veri loglanmaz (şifre, token).

---

## 7. Veritabanı Tasarımı

> Ortak kurallar: Tüm tablolarda `id BIGINT AUTO_INCREMENT PK`, `created_at`, `updated_at` (`BaseEntity`). Para alanları `DECIMAL(15,2)`. Para birimi `CHAR(3)` (varsayılan `TRY`). Tarihler `DATE`, zaman damgaları `DATETIME(6)` (UTC saklanır, Europe/Istanbul gösterilir). Enum'lar `VARCHAR` olarak saklanır (`@Enumerated(STRING)`). Şemalar **Flyway** ile oluşturulur.
>
> ⚠️ MySQL 8'de `groups` **ayrılmış kelimedir**; bu yüzden tablo adı `expense_groups` seçildi.

### 7.1 auth_db

```mermaid
erDiagram
    users ||--o{ announcements : "oluşturur (admin)"
    users {
        bigint id PK
        varchar email UK
        varchar password_hash
        varchar first_name
        varchar last_name
        varchar role "USER | ADMIN"
        varchar status "ACTIVE | PASSIVE | BANNED"
        char default_currency
        datetime last_login_at
        datetime created_at
        datetime updated_at
    }
    announcements {
        bigint id PK
        varchar title
        text message
        bigint created_by FK
        datetime created_at
    }
```

| Tablo | Açıklama | Önemli kısıtlar / index |
|---|---|---|
| `users` | Kullanıcılar ve rolleri | `UK(email)`, `IDX(status)`, `IDX(created_at)` |
| `announcements` | Admin duyuruları (geçmiş kaydı) | `IDX(created_at)` |

> Refresh token, kara liste ve giriş deneme sayacı **Redis**'te tutulur (TTL ile kendiliğinden silinir, temizleme job'una gerek kalmaz).

### 7.2 budget_db

```mermaid
erDiagram
    categories ||--o{ transactions : ""
    categories ||--o{ subscriptions : ""
    categories ||--o{ bills : ""
    categories ||--o{ budgets : ""
    subscriptions ||--o{ transactions : "otomatik üretir"
    bills ||--o| transactions : "ödenince üretir"

    categories {
        bigint id PK
        bigint user_id "NULL = sistem kategorisi"
        varchar name
        varchar type "INCOME | EXPENSE"
        varchar icon
        varchar color
        boolean active
    }
    transactions {
        bigint id PK
        bigint user_id
        bigint category_id FK
        varchar type "INCOME | EXPENSE"
        decimal amount
        char currency
        varchar description
        date transaction_date
        varchar payment_method "CASH | CARD | TRANSFER"
        varchar source "MANUAL | SUBSCRIPTION | BILL | GROUP"
        bigint source_ref_id
        datetime deleted_at
    }
    subscriptions {
        bigint id PK
        bigint user_id
        bigint category_id FK
        varchar name
        decimal amount
        char currency
        varchar billing_cycle "WEEKLY | MONTHLY | YEARLY"
        date start_date
        date next_billing_date
        date end_date
        int reminder_days_before
        boolean auto_create_expense
        varchar status "ACTIVE | PAUSED | CANCELLED"
    }
    bills {
        bigint id PK
        bigint user_id
        bigint category_id FK
        varchar name
        decimal amount
        date due_date
        varchar status "PENDING | PAID | OVERDUE"
        varchar recurrence "NONE | MONTHLY"
        bigint paid_transaction_id
        date paid_date
    }
    budgets {
        bigint id PK
        bigint user_id
        bigint category_id "NULL = toplam bütçe"
        date period "ayın 1'i"
        decimal limit_amount
        int alert_threshold "varsayılan 80"
        int last_alert_level "0 | 80 | 100"
    }
    processed_events {
        varchar event_id PK
        datetime processed_at
    }
```

| Tablo | Açıklama | Önemli kısıtlar / index |
|---|---|---|
| `categories` | Sistem (admin tanımlı, `user_id NULL`) + kullanıcıya özel kategoriler. Örn: Maaş, Ek Gelir, Market, Fatura, Kira, Ulaşım, Eğlence, Abonelik, Sağlık, Grup Harcaması | `UK(user_id, name, type)` |
| `transactions` | **Gelir ve gider tek tabloda** (`type` alanı ile). Filtreleme, sayfalama ve grafik sorguları tek yerden yapılır. `source` kaydın nereden geldiğini, `source_ref_id` ilgili abonelik/fatura/grup harcaması id'sini tutar. `source=GROUP` kayıtları kullanıcı tarafından düzenlenemez. Soft delete (`deleted_at`). | `IDX(user_id, transaction_date)`, `IDX(user_id, type, category_id)`, `IDX(source, source_ref_id)` |
| `subscriptions` | Düzenli abonelikler (Netflix, Spotify, spor salonu...) | `IDX(status, next_billing_date)` (job sorgusu için) |
| `bills` | Vadeli faturalar (elektrik, su, internet, kredi kartı). Tutar her ay değişebilir; ödendiğinde gider kaydı oluşur, `MONTHLY` ise bir sonraki ayın faturası otomatik açılır. | `IDX(user_id, status, due_date)` |
| `budgets` | Aylık bütçe limitleri (kategori bazlı veya toplam). `last_alert_level` aynı uyarının tekrar tekrar gitmesini engeller. | `UK(user_id, category_id, period)` |
| `processed_events` | RabbitMQ tüketicilerinde aynı olayın iki kez işlenmesini engeller (idempotency) | PK(event_id) |

**Neden gelir/gider tek tablo?** Aynı alanlara sahipler; “tüm işlemler”, “net bakiye”, “gelir-gider trend grafiği” gibi sorgular tek tablodan, birleştirme (UNION) olmadan yapılır. Ekranlarda “Gelirler” ve “Giderler” ayrı sayfa olarak görünür (aynı API, farklı `type` filtresi).

### 7.3 group_db

```mermaid
erDiagram
    expense_groups ||--o{ group_members : ""
    expense_groups ||--o{ group_invitations : ""
    expense_groups ||--o{ group_expenses : ""
    expense_groups ||--o{ settlements : ""
    group_expenses ||--|{ expense_shares : ""

    expense_groups {
        bigint id PK
        varchar name
        varchar description
        bigint owner_id
        char currency
        varchar invite_code UK
        varchar status "ACTIVE | ARCHIVED"
    }
    group_members {
        bigint id PK
        bigint group_id FK
        bigint user_id
        varchar role "OWNER | MEMBER"
        varchar display_name "snapshot"
        varchar email "snapshot"
        varchar status "ACTIVE | LEFT | USER_PASSIVE"
        datetime joined_at
    }
    group_invitations {
        bigint id PK
        bigint group_id FK
        bigint inviter_id
        varchar invitee_email
        bigint invitee_user_id
        varchar status "PENDING | ACCEPTED | REJECTED | EXPIRED"
        datetime expires_at
    }
    group_expenses {
        bigint id PK
        bigint group_id FK
        bigint paid_by_user_id
        decimal amount
        char currency
        varchar description
        varchar category "FOOD | RENT | TRAVEL | BILLS | SHOPPING | OTHER"
        date expense_date
        varchar split_type "EQUAL | EXACT | PERCENTAGE"
        bigint created_by
        datetime deleted_at
    }
    expense_shares {
        bigint id PK
        bigint group_expense_id FK
        bigint user_id
        decimal share_amount
        decimal share_percent
    }
    settlements {
        bigint id PK
        bigint group_id FK
        bigint from_user_id "borçlu (ödeyen)"
        bigint to_user_id "alacaklı"
        decimal amount
        varchar note
        varchar status "PENDING | CONFIRMED | REJECTED"
        datetime confirmed_at
    }
```

| Tablo | Açıklama | Önemli kısıtlar / index |
|---|---|---|
| `expense_groups` | Gruplar (ev arkadaşları, tatil, ofis yemeği...) | `UK(invite_code)` |
| `group_members` | Üyelik; ad/e-posta kopyası tutulur | `UK(group_id, user_id)`, `IDX(user_id)` |
| `group_invitations` | E-posta davetleri, 7 gün geçerli | `IDX(invitee_email, status)`, `IDX(status, expires_at)` |
| `group_expenses` | Ortak harcamalar | `IDX(group_id, expense_date)` |
| `expense_shares` | Harcamanın kişi başı payları. **Payların toplamı = harcama tutarı** (servis katmanında doğrulanır) | `UK(group_expense_id, user_id)` |
| `settlements` | Borç kapatma kayıtları; sadece `CONFIRMED` olanlar bakiyeye etki eder | `IDX(group_id, status)` |
| `processed_events` | Idempotency | PK(event_id) |

**Bakiye hesaplama mantığı (tabloda saklanmaz, hesaplanır ve Redis'te cache'lenir)**
```
net(u) = Σ(u'nun ödediği harcamalar)
       − Σ(u'nun payları)
       + Σ(u'nun yaptığı onaylı ödemeler [from=u])
       − Σ(u'nun aldığı onaylı ödemeler [to=u])

net > 0  → alacaklı,  net < 0 → borçlu
```
**Borç sadeleştirme (simplify debts)**: alacaklılar ve borçlular iki listeye ayrılır, her adımda en büyük borçlu en büyük alacaklıya `min(|borç|, alacak)` kadar öder. Sonuç: “Ali → Ayşe 150 TL, Mehmet → Ayşe 75 TL” gibi en az sayıda ödeme listesi.

**Kuruş yuvarlama**: 100 TL / 3 kişi = 33,33 + 33,33 + 33,34 → artan kuruş ödeyen kişinin (ya da listedeki ilk kişinin) payına eklenir; toplam her zaman tutara eşittir.

### 7.4 notification_db

| Tablo | Alanlar | Açıklama / index |
|---|---|---|
| `notifications` | `id, user_id, type, title, message, ref_type, ref_id, is_read, read_at, created_at` | `type`: `BUDGET_ALERT, SUBSCRIPTION, BILL, GROUP_EXPENSE, GROUP_INVITE, GROUP_MEMBER, SETTLEMENT, DEBT_REMINDER, MONTHLY_SUMMARY, SYSTEM` (`GROUP_MEMBER`: katılma/ayrılma). `ref_type/ref_id` tıklandığında ilgili sayfaya gitmek için. `IDX(user_id, is_read, created_at)` |
| `notification_preferences` | `user_id PK, email_enabled, budget_alerts, subscription_reminders, bill_reminders, group_updates, debt_reminders, deactivated_at` | Kullanıcı hangi bildirimleri almak istediğini seçer. `group_updates` grup harcaması, davet, üyelik ve ödeme bildirimlerini birlikte açıp kapatır; `MONTHLY_SUMMARY` ve `SYSTEM` kapatılamaz. Satırı olmayan kullanıcıya varsayılanlar (hepsi açık) uygulanır. `deactivated_at` dolu (hesap kapandı, A3) ise hiç bildirim üretilmez |
| `processed_events` | `event_id PK, processed_at` | Idempotency |

---

## 8. API Endpoint Listesi

> Tüm dış uç noktalar Gateway üzerinden `http://localhost:8080/api/...` ile çağrılır. Liste uç noktaları sayfalıdır: `?page=0&size=20&sort=transactionDate,desc`. Sayfalı yanıt formatı:
> ```json
> { "content": [ ... ], "page": 0, "size": 20, "totalElements": 134, "totalPages": 7 }
> ```

### 8.1 auth-service

| Metot | Yol | Rol | Açıklama |
|---|---|---|---|
| POST | `/api/auth/register` | Public | Kayıt `{firstName, lastName, email, password}` → `user.registered` olayı |
| POST | `/api/auth/login` | Public | Giriş → `{accessToken, expiresIn, user}` + refresh cookie |
| POST | `/api/auth/refresh` | Public (cookie) | Yeni access token + yeni refresh cookie |
| POST | `/api/auth/logout` | USER | Token'ları geçersiz kılar |
| GET | `/api/users/me` | USER | Profilim |
| PUT | `/api/users/me` | USER | Profil güncelle → `user.updated` |
| PUT | `/api/users/me/password` | USER | `{currentPassword, newPassword}` |
| DELETE | `/api/users/me` | USER | Hesabı pasifleştir (grup bakiyeleri sıfır olmalı) → `user.deactivated` |
| GET | `/api/admin/dashboard` | ADMIN | Toplam/yeni kullanıcı + Feign ile budget & group istatistikleri |
| GET | `/api/admin/users` | ADMIN | `?search=&role=&status=&registeredFrom=&registeredTo=&page&size&sort` |
| GET | `/api/admin/users/{id}` | ADMIN | Kullanıcı detayı (finansal veri **yok**) |
| PATCH | `/api/admin/users/{id}/status` | ADMIN | `{status: ACTIVE/BANNED}` (kendi hesabını banlayamaz) |
| PATCH | `/api/admin/users/{id}/role` | ADMIN | `{role}` (son admin rolünü kaldıramaz) |
| GET | `/api/admin/users/registrations?months=12` | ADMIN | Aylık kayıt grafiği verisi |
| GET | `/api/admin/announcements` | ADMIN | Duyuru geçmişi |
| POST | `/api/admin/announcements` | ADMIN | Duyuru oluştur → `admin.announcement.created` |
| GET | `/internal/users/{id}` | Internal | |
| GET | `/internal/users/{id}/contact` | Internal | |
| GET | `/internal/users/batch?ids=` | Internal | |
| GET | `/internal/users/by-email?email=` | Internal | |
| GET | `/internal/users/active-ids` | Internal | |

### 8.2 budget-service

**Kategoriler**
| Metot | Yol | Açıklama |
|---|---|---|
| GET | `/api/categories?type=EXPENSE` | Sistem + benim kategorilerim |
| POST | `/api/categories` | `{name, type, icon, color}` |
| PUT | `/api/categories/{id}` | Sadece kendi kategorim |
| DELETE | `/api/categories/{id}` | Kullanılıyorsa pasifleştirilir, değilse silinir |

**İşlemler (gelir + gider)**
| Metot | Yol | Açıklama |
|---|---|---|
| GET | `/api/transactions` | Filtreler: `type, categoryIds, startDate, endDate, minAmount, maxAmount, paymentMethod, source, q` (açıklamada arama) + sayfalama/sıralama |
| GET | `/api/transactions/{id}` | Detay |
| POST | `/api/transactions` | `{type, categoryId, amount, transactionDate, description, paymentMethod}` → bütçe eşiği kontrolü |
| PUT | `/api/transactions/{id}` | `source=GROUP/SUBSCRIPTION` kayıtlar düzenlenemez (`409 TRANSACTION_NOT_EDITABLE`) |
| DELETE | `/api/transactions/{id}` | Soft delete |
| GET | `/api/transactions/export?format=csv&...filtreler` | (Opsiyonel) CSV dışa aktarma |

**Abonelikler**
| Metot | Yol | Açıklama |
|---|---|---|
| GET | `/api/subscriptions?status=ACTIVE` | Liste + toplam aylık maliyet |
| GET | `/api/subscriptions/upcoming?days=30` | Yaklaşan yenilemeler |
| POST | `/api/subscriptions` | `{name, categoryId, amount, billingCycle, startDate, reminderDaysBefore, autoCreateExpense}` |
| PUT | `/api/subscriptions/{id}` | Güncelle |
| PATCH | `/api/subscriptions/{id}/status` | `{status: PAUSED/ACTIVE/CANCELLED}` |
| DELETE | `/api/subscriptions/{id}` | Sil (geçmiş giderler kalır) |

**Faturalar**
| Metot | Yol | Açıklama |
|---|---|---|
| GET | `/api/bills?status=&startDate=&endDate=` | Liste |
| POST | `/api/bills` | `{name, categoryId, amount, dueDate, recurrence}` |
| PUT | `/api/bills/{id}` | Güncelle (sadece PENDING/OVERDUE) |
| POST | `/api/bills/{id}/pay` | `{paidAmount, paidDate, paymentMethod}` → gider kaydı oluşur, `MONTHLY` ise sonraki ay faturası açılır |
| DELETE | `/api/bills/{id}` | Sil |

**Bütçeler**
| Metot | Yol | Açıklama |
|---|---|---|
| GET | `/api/budgets?period=2026-12` | O ayın limitleri |
| GET | `/api/budgets/status?period=2026-12` | Limit / harcanan / kalan / yüzde (ilerleme çubukları için) |
| POST | `/api/budgets` | `{categoryId|null, period, limitAmount, alertThreshold}` |
| POST | `/api/budgets/copy?from=2026-11&to=2026-12` | Geçen ayın bütçesini kopyala |
| PUT | `/api/budgets/{id}` | Güncelle |
| DELETE | `/api/budgets/{id}` | Sil |

**Dashboard ve raporlar (ApexCharts verisi)**
| Metot | Yol | Grafik türü | Yanıt şekli |
|---|---|---|---|
| GET | `/api/dashboard/summary?period=2026-12` | KPI kartları | `{totalIncome, totalExpense, net, budgetUsagePercent, upcomingSubscriptions[], upcomingBills[], recentTransactions[], groupSummary}` (groupSummary Feign S3) |
| GET | `/api/reports/category-distribution?type=EXPENSE&startDate&endDate` | Donut / Pie | `{labels:[...], series:[...], colors:[...]}` |
| GET | `/api/reports/monthly-trend?months=12` | Çizgi / Sütun (gelir vs gider) | `{categories:["2026-01",...], series:[{name:"Gelir",data:[]},{name:"Gider",data:[]}]}` |
| GET | `/api/reports/daily-spending?period=2026-12` | Alan (area) | günlük toplamlar |
| GET | `/api/reports/budget-vs-actual?period=2026-12` | Yatay sütun | kategori başına limit vs gerçekleşen |
| GET | `/api/reports/subscriptions-breakdown` | Pie | aboneliklerin aylığa normalize maliyeti |
| GET | `/api/reports/payment-methods?startDate&endDate` | Donut | ödeme yöntemi dağılımı |

> Rapor uç noktaları veriyi **ApexCharts'ın beklediği şekilde** döner; frontend'de ek dönüşüm minimumdur.

**Admin**
| Metot | Yol | Açıklama |
|---|---|---|
| GET/POST/PUT/DELETE | `/api/admin/categories` | Sistem kategorileri yönetimi |
| GET | `/internal/stats` | Admin paneli için (Feign S6) |

**Örnek istek / yanıt**
```http
POST /api/transactions
{
  "type": "EXPENSE",
  "categoryId": 4,
  "amount": 845.50,
  "transactionDate": "2026-12-05",
  "description": "Haftalık market",
  "paymentMethod": "CARD"
}

201 Created
{
  "id": 1021, "type": "EXPENSE", "category": {"id":4,"name":"Market","color":"#22c55e"},
  "amount": 845.50, "currency": "TRY", "transactionDate": "2026-12-05",
  "description": "Haftalık market", "paymentMethod": "CARD", "source": "MANUAL", "editable": true
}
```

### 8.3 group-service

**Gruplar ve üyeler**
| Metot | Yol | Yetki | Açıklama |
|---|---|---|---|
| GET | `/api/groups` | Üye | Gruplarım + her grupta benim bakiyem |
| POST | `/api/groups` | USER | `{name, description}` → oluşturan OWNER olur, davet kodu üretilir |
| GET | `/api/groups/{id}` | Üye | Detay |
| PUT | `/api/groups/{id}` | OWNER | Güncelle |
| DELETE | `/api/groups/{id}` | OWNER | Arşivle (tüm bakiyeler 0 olmalı) |
| GET | `/api/groups/{id}/members` | Üye | Üyeler + bakiyeleri |
| DELETE | `/api/groups/{id}/members/{userId}` | OWNER | Üye çıkar (bakiyesi 0 olmalı) |
| POST | `/api/groups/{id}/leave` | Üye | Gruptan ayrıl (bakiye 0 olmalı, OWNER önce devretmeli) |
| PATCH | `/api/groups/{id}/owner` | OWNER | `{newOwnerId}` sahipliği devret |
| POST | `/api/groups/{id}/invite-code/regenerate` | OWNER | Davet kodunu yenile |

**Davetler**
| Metot | Yol | Açıklama |
|---|---|---|
| POST | `/api/groups/{id}/invitations` | Sadece OWNER. `{email}` → Feign S1 → `group.member.invited` |
| GET | `/api/groups/{id}/invitations` | Sadece OWNER. Grubun bekleyen davetleri |
| DELETE | `/api/groups/{id}/invitations/{invId}` | Sadece OWNER. Bekleyen daveti iptal et |
| GET | `/api/invitations/me` | Bekleyen davetlerim |
| POST | `/api/invitations/{id}/accept` | Kabul → üye olur → `group.member.joined` |
| POST | `/api/invitations/{id}/reject` | Reddet |
| POST | `/api/groups/join` | `{inviteCode}` ile katıl |

**Ortak harcamalar**
| Metot | Yol | Açıklama |
|---|---|---|
| GET | `/api/groups/{id}/expenses` | Filtreler: `paidBy, participantId, category, startDate, endDate, minAmount, maxAmount, q` + sayfalama |
| GET | `/api/groups/{id}/expenses/{expenseId}` | Detay + paylar |
| POST | `/api/groups/{id}/expenses` | Aşağıdaki örnek |
| PUT | `/api/groups/{id}/expenses/{expenseId}` | Ekleyen veya OWNER → `group.expense.updated` |
| DELETE | `/api/groups/{id}/expenses/{expenseId}` | Ekleyen veya OWNER → `group.expense.deleted` |

```http
POST /api/groups/5/expenses
{
  "description": "Cumartesi akşam yemeği",
  "amount": 1200.00,
  "paidByUserId": 1,
  "category": "FOOD",
  "expenseDate": "2026-12-06",
  "splitType": "EXACT",            // EQUAL | EXACT | PERCENTAGE
  "shares": [
    { "userId": 1, "amount": 500.00 },
    { "userId": 2, "amount": 400.00 },
    { "userId": 3, "amount": 300.00 }
  ]
}
```
Doğrulama kuralları: tutar > 0; ödeyen ve paylaşanlar grubun aktif üyesi; `EXACT` → payların toplamı = tutar; `PERCENTAGE` → yüzdeler toplamı = 100; `EQUAL` → sadece `participantIds` listesi gönderilir.

**Bakiyeler ve borç kapatma**
| Metot | Yol | Açıklama |
|---|---|---|
| GET | `/api/groups/{id}/balances` | Her üyenin net bakiyesi |
| GET | `/api/groups/{id}/balances/simplified` | “Kim kime ne kadar ödemeli” (sadeleştirilmiş) |
| GET | `/api/groups/me/summary` | Tüm gruplarımda toplam borç/alacak + kişi bazlı döküm |
| GET | `/api/groups/{id}/settlements?status=` | Ödeme geçmişi |
| POST | `/api/groups/{id}/settlements` | `{toUserId, amount, note}` (borçlu “ödedim” der) → `group.settlement.created` |
| POST | `/api/groups/{id}/settlements/{sid}/confirm` | Sadece alacaklı onaylar → bakiye güncellenir |
| POST | `/api/groups/{id}/settlements/{sid}/reject` | Alacaklı reddeder |

**Grup raporları**
| Metot | Yol | Grafik |
|---|---|---|
| GET | `/api/groups/{id}/reports/category-distribution` | Donut |
| GET | `/api/groups/{id}/reports/member-contribution` | Sütun (kim ne kadar ödedi vs payı ne kadar) |
| GET | `/api/groups/{id}/reports/monthly-trend` | Çizgi |

**Internal**: `GET /internal/groups/users/{userId}/balance-summary`, `GET /internal/stats`

### 8.4 notification-service

| Metot | Yol | Açıklama |
|---|---|---|
| GET | `/api/notifications?isRead=&type=&page&size` | Bildirimlerim |
| GET | `/api/notifications/unread-count` | Zil ikonundaki sayı (Redis cache, frontend 30 sn'de bir sorar) |
| PATCH | `/api/notifications/{id}/read` | Okundu |
| PATCH | `/api/notifications/read-all` | Tümünü okundu yap |
| DELETE | `/api/notifications/{id}` | Sil |
| GET | `/api/notifications/preferences` | Tercihlerim |
| PUT | `/api/notifications/preferences` | Tercihleri güncelle |

### 8.5 Gateway yönlendirme tablosu

| Yol | Hedef |
|---|---|
| `/api/auth/**`, `/api/users/**`, `/api/admin/users/**`, `/api/admin/dashboard`, `/api/admin/announcements/**` | auth-service |
| `/api/categories/**`, `/api/transactions/**`, `/api/subscriptions/**`, `/api/bills/**`, `/api/budgets/**`, `/api/dashboard/**`, `/api/reports/**`, `/api/admin/categories/**` | budget-service |
| `/api/groups/**`, `/api/invitations/**` | group-service |
| `/api/notifications/**` | notification-service |
| `/internal/**` | **Engelli (404)** |

---

## 9. Global Hata Yönetimi

### 9.1 Standart hata yanıtı (tüm servisler + gateway aynı formatı döner)
```json
{
  "timestamp": "2026-12-07T10:15:30.123Z",
  "status": 400,
  "error": "Bad Request",
  "code": "VALIDATION_FAILED",
  "message": "İstek doğrulanamadı",
  "path": "/api/transactions",
  "correlationId": "c0a8012e-7f3a-4c1d-9e2b-1a2b3c4d5e6f",
  "validationErrors": [
    { "field": "amount", "message": "Tutar 0'dan büyük olmalıdır" }
  ]
}
```

### 9.2 İstisna hiyerarşisi (common-lib)
```
BaseException (code, httpStatus, args)
 ├── ResourceNotFoundException      → 404
 ├── BusinessException              → 422  (iş kuralı ihlali)
 ├── ConflictException              → 409
 ├── ForbiddenException             → 403
 ├── UnauthorizedException          → 401
 └── ServiceUnavailableException    → 503  (Feign / circuit breaker)
```
`@RestControllerAdvice GlobalExceptionHandler` şunları yakalar: `BaseException`, `MethodArgumentNotValidException`, `ConstraintViolationException`, `HttpMessageNotReadableException`, `AccessDeniedException`, `DataIntegrityViolationException`, `FeignException`, `CallNotPermittedException` ve son çare olarak `Exception` (500 – detay loglanır, kullanıcıya genel mesaj).

### 9.3 Hata kodları (örnekler)
| Kod | HTTP | Anlamı |
|---|---|---|
| `AUTH_INVALID_CREDENTIALS` | 401 | E-posta veya şifre hatalı |
| `AUTH_ACCOUNT_LOCKED` | 423 | Çok fazla hatalı deneme |
| `AUTH_TOKEN_EXPIRED` | 401 | Token süresi doldu (frontend refresh dener) |
| `USER_EMAIL_EXISTS` | 409 | E-posta kayıtlı |
| `USER_BANNED` | 403 | Hesap engelli |
| `CATEGORY_NOT_FOUND` | 404 | |
| `TRANSACTION_NOT_EDITABLE` | 409 | Grup/abonelik kaynaklı kayıt düzenlenemez |
| `BUDGET_ALREADY_EXISTS` | 409 | Aynı ay/kategori için limit var |
| `GROUP_NOT_MEMBER` | 403 | Grubun üyesi değilsin |
| `GROUP_OWNER_REQUIRED` | 403 | Sadece grup sahibi yapabilir |
| `GROUP_BALANCE_NOT_ZERO` | 422 | Bakiye sıfır değil (ayrılma/silme) |
| `SPLIT_SUM_MISMATCH` | 422 | Paylar toplamı tutara eşit değil |
| `INVITATION_EXPIRED` | 410 | Davet süresi doldu |
| `SETTLEMENT_EXCEEDS_DEBT` | 422 | Ödenen tutar borçtan fazla |
| `SERVICE_UNAVAILABLE` | 503 | Bağımlı servis yanıt vermiyor |

### 9.4 Diğer katmanlar
- **Feign**: `FeignErrorDecoder` → karşı servisin `ErrorResponse`'u aynen bizim istisnamıza çevrilir (hata kodu korunur).
- **Gateway**: `ErrorWebExceptionHandler` → JWT hatası (401), servis kapalı (503), rate limit (429) aynı formatta.
- **RabbitMQ**: tüketicide hata → 3 deneme (aralar 1 sn → 2 sn, üstel bekleme) → hâlâ hata varsa **DLQ** (`*.dlq`) kuyruğuna; loglanır.
- **Frontend**: `ErrorInterceptor` → 401'de refresh dener, başarısızsa login'e atar; 403/404/422/409'da `message` toast olarak gösterilir; `validationErrors` form alanlarının altına basılır; 500/503'te genel “Bir sorun oluştu” mesajı.
- **Correlation ID**: Gateway üretir, tüm servis loglarında (MDC), Feign başlıklarında ve RabbitMQ mesaj başlıklarında taşınır. Hata yanıtında da döner; kullanıcı bu kodu bildirince log'da iz sürülebilir.

---

## 10. Redis Kullanımı

| Anahtar | Servis | TTL | Amaç | Ne zaman silinir |
|---|---|---|---|---|
| `auth:refresh:{tokenId}` | auth | 7 gün | Refresh token | Logout / rotation |
| `auth:blacklist:{jti}` | auth, gateway | access token'ın kalan ömrü | Çıkış yapılmış token'ı geçersiz kılma | TTL |
| `auth:login-attempts:{email}` | auth | 15 dk | Brute force koruması | Başarılı girişte |
| `rate-limit:{userId|ip}` | gateway | saniyeler | Rate limit | TTL |
| `budget:categories:{userId}` | budget | 1 saat | Kategori listesi | Kategori değişince |
| `budget:dashboard:{userId}:{yyyy-MM}` | budget | 10 dk | Dashboard özeti | O kullanıcının işlem/bütçe değişince |
| `budget:report:{userId}:{rapor}:{parametreHash}` | budget | 10 dk | Grafik verileri | İşlem değişince (kullanıcı bazlı pattern silme) |
| `group:balances:{groupId}` | group | 30 dk | Grup bakiyeleri | Harcama/ödeme değişince |
| `group:user-info:{userId}` | group | 1 saat | Feign ile alınan kullanıcı bilgisi | `user.updated` olayında |
| `notif:unread:{userId}` | notification | 5 dk | Okunmamış sayısı | Yeni bildirim / okundu işaretleme |
| `job-lock:{jobName}` | tümü | job süresi | ShedLock kilidi | Job bitince |

Spring Cache (`@Cacheable`, `@CacheEvict`) + `RedisCacheManager` kullanılır; değerler JSON olarak saklanır.

---

## 11. RabbitMQ Olay Tasarımı

### 11.1 Topoloji
- **Exchange**: `cuzdan.events` (topic, durable)
- **Dead-letter exchange**: `cuzdan.dlx`

| Kuyruk | Bağlandığı routing key'ler | Tüketici |
|---|---|---|
| `budget.group-expense.queue` | `group.expense.*` | budget-service |
| `group.user-events.queue` | `user.updated`, `user.deactivated` | group-service |
| `notification.queue` | `user.registered`, `user.deactivated`, `admin.announcement.*`, `group.member.*`, `group.expense.*`, `group.settlement.*`, `group.debt.*`, `budget.#`, `subscription.#`, `bill.#`, `monthly.#` | notification-service |
| her kuyruğun `.dlq` karşılığı (`budget.group-expense.dlq`, `group.user-events.dlq`, `notification.dlq`); `cuzdan.dlx`'e kuyruk adıyla bağlı | – | Manuel inceleme |

> `*` tam bir kelimeyle, `#` sıfır veya daha fazla kelimeyle eşleşir. `bill.due.reminder`, `budget.threshold.exceeded`, `monthly.summary.ready` üç kelimeli olduğu için bu ailelerde `#` kullanılır. Kuyruk kataloğu: common-lib `ConsumerQueue`.

### 11.2 Olay zarfı (envelope)
```json
{
  "eventId": "6f1c2a9e-...",
  "eventType": "group.expense.created",
  "occurredAt": "2026-12-06T19:42:10Z",
  "producer": "group-service",
  "correlationId": "c0a8012e-...",
  "payload": {
    "groupId": 5, "groupName": "Ev Arkadaşları", "expenseId": 88,
    "description": "Cumartesi akşam yemeği", "amount": 1200.00, "currency": "TRY",
    "paidByUserId": 1, "expenseDate": "2026-12-06",
    "shares": [ {"userId":1,"amount":500.00}, {"userId":2,"amount":400.00}, {"userId":3,"amount":300.00} ]
  }
}
```

### 11.3 Güvenilirlik kuralları
- Olay, veritabanı işlemi **commit edildikten sonra** yayınlanır (`@TransactionalEventListener(phase = AFTER_COMMIT)`). Böylece geri alınan (rollback) bir işlem için olay gitmez. (İleri seviye iyileştirme: Transactional Outbox tablosu.)
- Tüketiciler **idempotent**: `eventId` `processed_events` tablosunda varsa mesaj atlanır.
- Mesajlar JSON (`JacksonJsonMessageConverter`, Jackson 3; tüketici gövdeyi kendi parametre tipine açar), kuyruklar durable, mesajlar persistent.
- Tüketici hata verirse toplam 3 deneme (aralar 1 sn → 2 sn), sonra mesaj reddedilir → `cuzdan.dlx` → DLQ. Ortak ayarlar common-lib'den varsayılan olarak gelir.
- Publisher confirms açık; hiçbir kuyruğa yönlenemeyen mesaj (mandatory) geri döner ve log'lanır.

---

## 12. Zamanlanmış İşler

> Tüm job'lar `@Scheduled(cron = "${jobs.xxx.cron}")` ile tanımlanır, cron ifadeleri `application.yml`'dan okunur (test için değiştirilebilir), saat dilimi **Europe/Istanbul**. Her job **ShedLock (Redis)** ile kilitlenir: servisin 2 kopyası çalışsa bile job tek kez çalışır. Her job başlangıç/bitiş/işlenen kayıt sayısını loglar. Admin, job'ları elle tetikleyemez (MVP); geliştirme için `dev` profilinde `POST /internal/jobs/{name}/run` açılabilir.

| Job | Servis | Ne zaman (cron) | Ne yapar | Ürettiği olay |
|---|---|---|---|---|
| **SubscriptionChargeJob** | budget | Her gün 00:10 | `status=ACTIVE AND next_billing_date <= bugün` abonelikleri bulur; `auto_create_expense` ise gider kaydı ekler; `next_billing_date`'i periyot kadar ileri alır. Kaçırılmış günleri de telafi eder (döngü). `end_date` geçtiyse `CANCELLED` yapar. | `subscription.charged` |
| **SubscriptionReminderJob** | budget | Her gün 09:00 | `next_billing_date = bugün + reminder_days_before` olanlara hatırlatma | `subscription.reminder` |
| **BillReminderJob** | budget | Her gün 09:00 | Son ödeme tarihine 3 gün kalan ve bugün olan `PENDING` faturalar | `bill.due.reminder` |
| **BillOverdueJob** | budget | Her gün 00:20 | `due_date < bugün AND status=PENDING` → `OVERDUE` | `bill.overdue` |
| **MonthlySummaryJob** | budget | Her ayın 1'i 08:00 | Her aktif kullanıcının geçen ay gelir/gider/net, en çok harcanan kategori ve bütçe durumunu hesaplar | `monthly.summary.ready` |
| **InvitationExpiryJob** | group | Her saat başı | Süresi geçen `PENDING` davetleri `EXPIRED` yapar | – |
| **DebtReminderJob** | group | Her Pazartesi 10:00 | Herhangi bir grupta net borcu olan kullanıcılara “X grubunda Y TL borcun var” hatırlatması (kullanıcı tercihi kapalıysa notification-service atlar) | `group.debt.reminder` |
| **NotificationCleanupJob** | notification | Her gün 03:00 | 90 günden eski okunmuş bildirimleri siler | – |

> **Job'a gerek kalmayan işler**: refresh token / kara liste / giriş sayacı temizliği (Redis TTL ile kendiliğinden silinir). Bütçe eşiği kontrolü job değil, **gider eklendiği anda** yapılır (anında uyarı için).

---

## 13. Roller: Kullanıcı ve Admin

### 13.1 Kullanıcı (USER) neler yapar?
- Kayıt olur, giriş yapar, profilini ve şifresini yönetir, hesabını kapatabilir.
- Gelir ve gider ekler/düzenler/siler, kendi kategorilerini oluşturur.
- Abonelik ve fatura tanımlar, faturayı “ödendi” yapar.
- Aylık (toplam veya kategori bazlı) bütçe limiti belirler.
- Dashboard ve raporlarda grafiklerini görür.
- Grup kurar, davet eder, davete katılır, ortak harcama ekler, borç/alacak durumunu görür, ödeme bildirir/onaylar.
- Bildirimlerini görür, bildirim tercihlerini ayarlar.

### 13.2 Admin olacak mı? → **Evet**, ama sınırlı yetkili.
**Gizlilik kuralı**: Admin **hiçbir kullanıcının kişisel işlemlerini, tutarlarını veya grup harcama detaylarını göremez.** Sadece toplu (anonim) istatistik görür. Bu, finans uygulaması için önemli bir tasarım kararıdır.

| Admin görevi | Açıklama |
|---|---|
| **Kullanıcı yönetimi** | Kullanıcıları listeleme, arama, filtreleme; hesabı engelleme (BANNED) / tekrar aktif etme; rol atama (USER ↔ ADMIN). Kendi hesabını engelleyemez, son admin'in rolünü kaldıramaz. |
| **Sistem kategorileri** | Herkesin gördüğü varsayılan kategorileri (Market, Fatura, Kira...) eklemek/düzenlemek/pasifleştirmek. |
| **Duyurular** | Tüm kullanıcılara sistem bildirimi göndermek (bakım duyurusu, yeni özellik vb.). |
| **Sistem paneli** | Toplam kullanıcı, bu ay yeni kayıt, aktif grup sayısı, toplam işlem sayısı, aylık kayıt grafiği. |

> İlk admin, Flyway seed (başlangıç verisi) ile oluşturulur; şifresi `.env` üzerinden verilir.

### 13.3 Grup içi roller: OWNER ve MEMBER
**Sistem rolü ile grup rolü farklı şeylerdir.**
- `USER` / `ADMIN` → **sistem rolü**. `auth_db.users` tablosunda tutulur, JWT içinde taşınır, tüm uygulama için geçerlidir.
- `OWNER` / `MEMBER` → **grup rolü**. `group_db.group_members.role` alanında tutulur ve **her grup için ayrıdır**. Aynı kullanıcı bir grupta OWNER, başka bir grupta MEMBER olabilir. JWT içinde taşınmaz; group-service her istekte veritabanından kontrol eder.
- Her grubun **tek bir OWNER'ı** vardır: grubu oluşturan kişi. Sahiplik başka bir üyeye devredilebilir.
- **ADMIN'in gruplarda özel yetkisi yoktur.** Bir gruba üye değilse o grubu göremez (Bölüm 13.2'deki gizlilik kuralı).

| İşlem | OWNER | MEMBER |
|---|:-:|:-:|
| Grubu, harcamaları, bakiyeleri, ödemeleri ve grup raporlarını görme | ✅ | ✅ |
| Harcama ekleme (ödeyen kişi grubun herhangi bir üyesi seçilebilir) | ✅ | ✅ |
| **Kendi eklediği** harcamayı düzenleme / silme | ✅ | ✅ |
| **Başkasının eklediği** harcamayı düzenleme / silme | ✅ | ❌ |
| E-posta ile davet gönderme | ✅ | ❌ |
| Davet kodunu görme / paylaşma | ✅ | ❌ |
| Davet kodunu yenileme (eski kodu geçersiz kılma) | ✅ | ❌ |
| Grup adını / açıklamasını düzenleme | ✅ | ❌ |
| Üyeyi gruptan çıkarma (üyenin bakiyesi 0 olmalı) | ✅ | ❌ |
| Sahipliği başka bir üyeye devretme | ✅ | ❌ |
| Grubu arşivleme / silme (tüm bakiyeler 0 olmalı) | ✅ | ❌ |
| Gruptan ayrılma (bakiyesi 0 olmalı) | ⚠️ Önce sahipliği devretmeli | ✅ |
| “Ödedim” bildirimi (settlement) oluşturma | ✅ (borçluysa) | ✅ (borçluysa) |
| Ödemeyi onaylama / reddetme | Sadece **alacaklı olduğu** ödemeler | Sadece **alacaklı olduğu** ödemeler |

> **Neden davet sadece OWNER'da?** Gruba kimin gireceğine tek kişi karar verir; bilmediği biri gruba eklenip harcamaları görmez. Kısıtlamanın delinmemesi için davet kodu da sadece OWNER'a döner: `GET /api/groups/{id}` yanıtındaki `inviteCode` alanı MEMBER için `null` gelir. Bir MEMBER birini eklemek isterse OWNER'dan ister.
>
> **Neden OWNER başkalarının ödemesini onaylayamıyor?** Para alındığını sadece parayı alan kişi bilebilir. OWNER yönetimsel bir roldür, finansal bir hakem değildir.
>
> **OWNER hesabını kapatırsa** (`user.deactivated`): sahiplik, gruba en eski katılan aktif üyeye otomatik devredilir. Grupta başka aktif üye yoksa grup arşivlenir.

---

## 14. Frontend Ekranlar

### 14.1 Genel yapı
- **Düzen (layout)**: sol menü (sidebar, mobilde açılır-kapanır) + üst bar (sayfa başlığı, bildirim zili ve okunmamış sayısı, profil menüsü, açık/koyu tema düğmesi – opsiyonel).
- **Tasarım**: Bootstrap 5 grid ve bileşenleri + SCSS ile özelleştirilmiş tema (`_variables.scss`: renkler, gelir yeşil / gider kırmızı, kategori renkleri, köşe yuvarlaklıkları). Tüm ekranlar mobil uyumlu (responsive).
- **Ortak bileşenler**: sayfalı tablo, filtre paneli, onay modalı, boş durum (empty state), yükleniyor iskeleti (skeleton), para formatı pipe'ı (`1.234,56 ₺`), tarih aralığı seçici, kategori rozeti, toast.
- **Angular yapısı**: `core/` (interceptor'lar, guard'lar, auth servisi), `shared/` (ortak bileşenler, pipe'lar), `features/` (her modül lazy load), state yönetimi servis + **signals**, formlar **Reactive Forms**.
- **Guard'lar**: `authGuard` (giriş yapmamışsa login'e), `guestGuard` (girişliyse dashboard'a), `adminGuard` (rol kontrolü).

### 14.2 Kullanıcı ekranları

| # | Ekran | İçerik | Grafikler (ApexCharts) |
|---|---|---|---|
| 1 | **Giriş / Kayıt** | Form, doğrulama mesajları, “şifreyi göster” | – |
| 2 | **Dashboard** | KPI kartları: Bu ay gelir, gider, net, bütçe kullanımı %. Grup özeti kartı (toplam borcum / alacağım). Yaklaşan abonelikler ve faturalar (7 gün). Son 5 işlem. Bütçe ilerleme çubukları. Ay seçici. | Kategori dağılımı (donut), son 6 ay gelir-gider (sütun), bu ay günlük harcama (area) |
| 3 | **Gelirler** | Sayfalı tablo, filtre paneli (tarih aralığı, kategori, tutar aralığı, arama), ekle/düzenle modalı, silme onayı, toplam tutar | Gelir kaynak dağılımı (pie) |
| 4 | **Giderler** | Gelirler ile aynı bileşen + ödeme yöntemi ve kaynak (Manuel/Abonelik/Fatura/Grup) filtresi; grup/abonelik kaynaklı kayıtlar rozetli ve düzenlenemez | – |
| 5 | **Faturalar** | Durum sekmeleri (Bekleyen / Gecikmiş / Ödenmiş), son ödeme tarihine kalan gün rozeti (kırmızı/sarı/yeşil), “Öde” butonu → ödeme modalı | – |
| 6 | **Abonelikler** | Kart görünümü (ikon, ad, tutar, periyot, sonraki ödeme tarihi), durdur/devam/iptal, toplam aylık ve yıllık maliyet | Aboneliklerin maliyet payı (donut) |
| 7 | **Bütçeler** | Ay seçici, kategori başına limit / harcanan / kalan ilerleme çubuğu (yeşil <%80, sarı %80–100, kırmızı >%100), “geçen ayı kopyala” | Bütçe vs gerçekleşen (yatay sütun) |
| 8 | **Raporlar** | Tarih aralığı filtresi; tüm grafiklerin büyük hali | Kategori dağılımı, 12 aylık trend, günlük harcama, ödeme yöntemi, bütçe vs gerçekleşen |
| 9 | **Kategoriler** | Sistem kategorileri (salt okunur) + benim kategorilerim (ikon ve renk seçici ile CRUD) | – |
| 10 | **Gruplar** | Grup kartları: ad, üye sayısı, benim bakiyem (yeşil alacak / kırmızı borç). “Grup oluştur”, “Kod ile katıl”. Bekleyen davetler üstte. | – |
| 11 | **Grup Detay** | Sekmeler: **Harcamalar** (liste, filtre, harcama ekleme modalı – EQUAL/EXACT/PERCENTAGE pay editörü, canlı toplam kontrolü), **Bakiyeler** (“kim kime ne kadar” listesi, “Ödeme yap” butonu), **Ödemeler** (geçmiş + onay bekleyenler için Onayla/Reddet), **Üyeler** (üye listesi; OWNER için ek olarak: davet et, davet kodunu kopyala, bekleyen davetler, üye çıkar), **İstatistik** | Grup kategori dağılımı (donut), üye katkısı (ödediği vs payı – sütun) |
| 12 | **Bildirimler** | Liste, okunmuş/okunmamış filtresi, tür filtresi, tümünü okundu yap, tıklayınca ilgili sayfaya git | – |
| 13 | **Profil & Ayarlar** | Profil bilgileri, şifre değiştir, bildirim tercihleri (aç/kapa), hesabı kapat | – |

### 14.3 Admin ekranları (ayrı menü, `/admin/**`)
| # | Ekran | İçerik |
|---|---|---|
| A1 | **Admin Dashboard** | Kartlar: toplam kullanıcı, bu ay yeni kayıt, aktif grup, toplam işlem sayısı. Aylık kayıt grafiği (çizgi). |
| A2 | **Kullanıcı Yönetimi** | Sayfalı tablo; arama (ad/e-posta), rol, durum, kayıt tarihi filtresi; engelle/aktif et, rol değiştir (onay modalı ile). |
| A3 | **Sistem Kategorileri** | CRUD tablosu. |
| A4 | **Duyurular** | Duyuru oluşturma formu + geçmiş listesi. |

### 14.4 Kullanıcı akışı örneği
Kayıt → Dashboard (boş durum: “İlk gelirini ekle”) → Gelir ekle (maaş) → Bütçe tanımla → Gider ekle (market) → Dashboard'da grafikler dolar → Grup kur, arkadaşını davet et → Arkadaş bildirimle daveti kabul eder → Harcama ekle → Arkadaşın bildirim alır, payı kişisel giderine düşer → Arkadaş “ödedim” der → Sen onaylarsın → Bakiye sıfırlanır.

---

## 15. Filtreleme Stratejisi

**Kural**: Veri büyüyebilen, sayfalı listeler **backend**'de filtrelenir. Küçük, tamamı zaten yüklenmiş listeler **frontend**'de filtrelenir.

| Ekran / Liste | Nerede? | Neden | Nasıl |
|---|---|---|---|
| Gelir / gider listesi | **Backend** | Yıllar içinde binlerce kayıt olur; sayfalama + toplam tutar backend'de hesaplanmalı | Spring Data JPA **Specification** (dinamik WHERE), `Pageable`, query param'lar URL'e yazılır (sayfa yenilenince filtre korunur) |
| Grup harcamaları | **Backend** | Büyüyebilir | Specification + Pageable |
| Bildirimler | **Backend** | Büyüyebilir | Pageable |
| Admin kullanıcı listesi | **Backend** | Büyüyebilir | Specification + Pageable |
| Raporlar / grafikler | **Backend** | Toplama (SUM/GROUP BY) DB'de yapılmalı | Tarih aralığı parametresi |
| Abonelikler | **Frontend** | Kişi başı en fazla birkaç düzine kayıt, hepsi tek seferde gelir | Durum sekmesi + arama kutusu, `computed` signal |
| Faturalar (durum sekmeleri) | Backend (`status` parametresi) | Geçmiş faturalar birikir | |
| Kategoriler, grup üyeleri, gruplarım | **Frontend** | Az kayıt | Arama kutusu |
| Grafikte seri gizle/göster | **Frontend** | ApexCharts'ın kendi özelliği | Legend tıklama |

**Frontend kuralları**: arama kutusunda 400 ms **debounce**, filtre değişince sayfa 0'a dönülür, “Filtreleri temizle” butonu, aktif filtre sayısı rozeti.
**Backend kuralları**: `startDate <= endDate` kontrolü, tarih aralığı en fazla 2 yıl, `size` en fazla 100, sıralanabilir alanlar beyaz liste ile sınırlı (SQL injection ve hatalı alan adına karşı).

---

## 16. Geliştirme Yol Haritası

> Her fazın alt görevleri ve “bitti” kriterleri: **[GOREVLER.md](GOREVLER.md)**

| Faz | İçerik | Çıktı |
|---|---|---|
| **0 – Altyapı** | Repo yapısı, Maven parent pom, `common-lib` (hata yönetimi, ErrorResponse, JWT filtresi), discovery-server, api-gateway, docker-compose (MySQL, Redis, RabbitMQ), Angular iskeleti (layout, Bootstrap/SCSS tema, interceptor'lar) | `docker compose up` ile altyapı ayağa kalkar |
| **1 – Kimlik** | auth-service (kayıt, giriş, refresh, logout, profil), gateway JWT kontrolü, Angular login/kayıt/guard'lar | Giriş yapılabilir |
| **2 – Bütçe çekirdeği** | Kategoriler, gelir/gider CRUD + backend filtreleme + sayfalama; Angular Gelirler/Giderler/Kategoriler | Gelir-gider takibi çalışır |
| **3 – Abonelik, fatura, bütçe** | Abonelik, fatura, bütçe limitleri; ShedLock + job'lar | Otomatik abonelik gideri, bütçe durumu |
| **4 – Dashboard & grafikler** | Rapor uç noktaları, Redis cache, ApexCharts ekranları | Dashboard ve Raporlar |
| **5 – Grup** | group-service: grup, üye, davet, harcama, split, bakiye, sadeleştirme, settlement; Feign (S1, S2, S3); Angular grup ekranları | Ortak harcama yönetimi |
| **6 – Olaylar & bildirim** | RabbitMQ topolojisi, olaylar, DLQ, idempotency; notification-service; grup harcamasının kişisel bütçeye yansıması; Angular bildirim zili ve sayfası | Asenkron akışlar çalışır |
| **7 – Admin** | Admin uç noktaları, Feign istatistik (S6, S7), duyurular, Angular admin paneli | Admin paneli |
| **8 – Sağlamlaştırma** | Birim/entegrasyon testleri, Swagger, tüm servislerin Dockerfile'ı, README, örnek veri (seed), son kontroller | Teslim edilebilir sürüm |

---

## 17. Açık Kararlar

Onay vermeden önce aşağıdakilere bakmanızı rica ederim. Her birinde **önerim** belirtildi.

| # | Karar | Seçenekler | Önerim |
|---|---|---|---|
| K1 | Servis keşfi | Eureka / Docker DNS (sabit adres) | **Eureka** – Feign + load balancing'i öğrenmek için değerli, eklemesi kolay |
| K2 | Merkezi config (Spring Cloud Config Server) | Var / Yok | **Yok** (MVP) – `application.yml` + `.env` yeterli |
| K3 | Para birimi | Tek (TRY) / Çoklu + kur | **Tek (TRY)**, alanlar ileride çoklu birim için hazır |
| K4 | Grup payının kişisel gidere yansıması | Otomatik / Kullanıcı tercihine bağlı / Hiç | **Otomatik** (kategori “Grup Harcaması”, düzenlenemez) |
| K5 | E-posta bildirimi | Var (MailHog) / Yok | **Opsiyonel**, Faz 6 sonunda zaman kalırsa |
| K6 | Bildirimlerin frontend'e ulaşması | Polling (30 sn) / SSE / WebSocket | **Polling** (MVP), ileride SSE |
| K7 | JWT imzalama | HS256 (ortak gizli anahtar) / RS256 (açık-gizli anahtar) | **HS256** ile başla, Faz 8'de RS256'ya geçilebilir |
| K8 | Gelir/gider tablosu | Tek tablo (`transactions`) / İki ayrı tablo | **Tek tablo** (Bölüm 7.2'deki gerekçe) |
| K9 | Settlement onayı | Alacaklı onaylasın / Direkt geçerli olsun | **Alacaklı onaylasın** |
| K10 | Admin kullanıcı finans verisi görsün mü? | Evet / Hayır | **Hayır** (gizlilik) |
| K11 | Tekrarlayan gelir (maaş otomatik eklensin mi) | Var / Yok | **Yok** (MVP); istenirse abonelik mantığıyla `INCOME` tipi eklenir |

---

## 18. Ekler

### 18.1 Klasör yapısı (monorepo)
```
cuzdanTakip/
├── PROJE_PLANI.md
├── docker-compose.yml
├── .env.example
├── infra/
│   └── mysql/init.sql                 # 4 veritabanı + servis kullanıcıları
├── backend/
│   ├── pom.xml                        # parent pom (sürüm yönetimi)
│   ├── common-lib/
│   │   └── .../exception, security, feign, event, entity
│   ├── discovery-server/
│   ├── api-gateway/
│   ├── auth-service/
│   ├── budget-service/
│   ├── group-service/
│   └── notification-service/
└── frontend/
    └── src/app/
        ├── core/        (auth, interceptors, guards, layout)
        ├── shared/      (components, pipes, directives, models)
        └── features/    (dashboard, transactions, bills, subscriptions,
                          budgets, reports, categories, groups,
                          notifications, profile, admin)
```

**Servis içi paket yapısı (katmanlı)**
```
com.cuzdan.budget
├── config/          (Security, Redis, RabbitMQ, Feign, ShedLock, OpenAPI)
├── controller/      (sadece HTTP; iş mantığı yok)
├── service/         (iş kuralları, @Transactional)
├── repository/      (JPA + Specification)
├── entity/
├── dto/request, dto/response
├── mapper/          (MapStruct)
├── client/          (Feign istemcileri)
├── messaging/       (publisher, listener)
└── job/             (@Scheduled sınıflar)
```

### 18.2 Docker Compose servisleri ve portlar
| Konteyner | İmaj | Port(lar) |
|---|---|---|
| mysql | mysql:8 | 3306 |
| redis | redis:7 | 6379 |
| rabbitmq | rabbitmq:3-management | 5672, 15672 (panel) |
| discovery-server | build | 8761 |
| api-gateway | build | 8080 |
| auth-service | build | 8081 |
| budget-service | build | 8082 |
| group-service | build | 8083 |
| notification-service | build | 8084 |
| frontend | build (nginx) | 4200 → 80 |
| mailhog (opsiyonel) | mailhog/mailhog | 1025, 8025 |

- Her servisin `healthcheck`'i (`/actuator/health`) ve `depends_on: condition: service_healthy` tanımlı olacak.
- Java servisleri **multi-stage Dockerfile** (Maven build → JRE 21 slim); frontend **multi-stage** (Node build → nginx).
- Gizli bilgiler (DB şifresi, JWT secret, internal API key, admin şifresi) `.env` dosyasında; `.env` git'e eklenmez, `.env.example` eklenir.

### 18.3 Kodlama kuralları
- Controller'lar entity değil **DTO** döner; doğrulama DTO üzerinde (`@NotNull`, `@Positive`, `@Size`...).
- Para hesapları **`BigDecimal`** ile (`RoundingMode.HALF_UP`, ölçek 2); `double` kullanılmaz.
- Her yazma işlemi `@Transactional` service metodunda.
- Loglarda `correlationId` ve `userId` bulunur.
- API sürümleme: gerekirse `/api/v1/...` (MVP'de yok).
- Swagger: her servis `/swagger-ui.html`; Gateway üzerinden toplu görünüm.
- Git: `main` + `feature/*` dalları, anlamlı commit mesajları.

### 18.4 Test stratejisi
- **Birim test**: split hesaplama, kuruş yuvarlama, borç sadeleştirme algoritması, bütçe eşiği, abonelik sonraki tarih hesaplama (aylık 31 Ocak → 28/29 Şubat gibi uç durumlar).
- **Entegrasyon testi**: controller + repository (H2 veya Testcontainers MySQL), güvenlik (yetkisiz erişim 401/403/404).
- **Uçtan uca akış**: grup harcaması → olay → kişisel gider + bildirim (Testcontainers RabbitMQ, opsiyonel).

---

> **Sonraki adım**: Bölüm 17'deki kararları onaylayın veya değiştirin. Onaydan sonra **Faz 0 – Altyapı** ile başlayacağız.
