<p align="center"><img src="docs/brand/logo-256.png" alt="Cüzdan Takip logosu" width="128"></p>

<h1 align="center">Cüzdan Takip</h1>

**Kişisel bütçe ve grup içi ortak harcama takip uygulaması.** Gelirlerinizi, giderlerinizi, faturalarınızı ve aboneliklerinizi tek yerden yönetin. Arkadaşlarınızla yaptığınız ortak harcamaları bölüştürün ve kimin kime ne kadar borcu olduğunu anında görün.

> ✅ **Durum:** Faz 0–7 tamamlandı; Faz 8'de (testler ve son kontroller) son prova kaldı. Ayrıntılı tasarım: [PROJE_PLANI.md](PROJE_PLANI.md)

**Hızlı bağlantılar:** [Kurulum](#-kurulum) · [Ortam değişkenleri](#-ortam-değişkenleri) · [Ekran görüntüleri](#-ekran-görüntüleri) · [API dokümanı (Swagger)](#-api-dokümanı-swagger) · [Testler](#-testler)

---

## 📸 Ekran Görüntüleri

Görüntüler `dev` profilindeki demo verisiyle (`ayse@demo.local`) alınmıştır.

| Dashboard | Raporlar |
|---|---|
| ![Dashboard: aylık özet, ortak harcama bakiyesi, kategori dağılımı ve 6 aylık gelir–gider grafiği](docs/screenshots/dashboard.png) | ![Raporlar: tarih aralığı filtresi, kategori ve ödeme yöntemi dağılımı, gelir–gider trendi](docs/screenshots/reports.png) |
| **Bütçeler** | **Faturalar** |
| ![Bütçeler: kategori bütçeleri, aşılan ve uyarı eşiğindeki limitler](docs/screenshots/budgets.png) | ![Faturalar: bekleyen, gecikmiş ve ödenmiş sekmeleri, kalan gün etiketleri](docs/screenshots/bills.png) |
| **Grup bakiyeleri** | **Yönetim paneli** |
| ![Grup bakiyeleri: sadeleştirilmiş "kim kime ne kadar ödemeli" listesi ve üye bakiyeleri](docs/screenshots/group-balances.png) | ![Yönetim özeti: yalnızca toplu sayılar, kişisel finans verisi yok](docs/screenshots/admin-dashboard.png) |

<details>
<summary>Mobil görünüm</summary>

<img src="docs/screenshots/mobile-dashboard.png" alt="Dashboard'un telefon genişliğinde (390 px) görünümü" width="300">

</details>

---

## ✨ Özellikler

**Bireysel bütçe**
- Gelir ve gider takibi (kategori, tarih, ödeme yöntemi)
- Fatura takibi: son ödeme tarihi, “ödendi” işaretleme, gecikme uyarısı
- Düzenli abonelikler: yenileme tarihinde otomatik gider kaydı ve hatırlatma
- Aylık bütçe limitleri: %80'e ulaşınca ve limit aşılınca uyarı
- ApexCharts ile grafikler: kategori dağılımı, aylık trend, günlük harcama, bütçe ile gerçekleşenin karşılaştırması

**Ortak harcamalar**
- Grup oluşturma; e-posta veya davet koduyla üye ekleme
- Harcamayı eşit, tutar bazlı veya yüzde bazlı bölüştürme
- Üye bakiyeleri ve sadeleştirilmiş “kim kime ne kadar ödemeli” listesi
- Borç kapatma: borçlu “ödedim” der, alacaklı onaylar
- Gruptaki payınız kişisel giderlerinize otomatik eklenir

**Sistem**
- Uygulama içi bildirimler (bütçe, fatura, abonelik, grup, borç hatırlatma)
- Admin paneli: kullanıcı yönetimi, sistem kategorileri, duyurular, toplu istatistikler

**Arayüz**
- Lacivert "cüzdan" kabuğu, mavi-gri zemin üzerinde beyaz paneller, Geist yazı tipi; kurallar [DESIGN.md](DESIGN.md)'de
- Düğme animasyonları (hepsi işletim sistemindeki "hareketi azalt" tercihinde kapanır):

| Nerede | Animasyon | Teknik |
|---|---|---|
| Dashboard "Gelir ekle" / "Gider ekle" | Tıklanan noktadan yayılan dalga (ripple) | Angular attribute directive (`appRipple`) + `@keyframes` |
| Sayfa başlığındaki "… ekle" düğmeleri | Artı çeyrek tur döner, üzerinden ışık süpürür | CSS `transition` + `::after` |
| Faturalar "Öde" | Onay işareti yaylanarak büyür | CSS `linear()` easing (yay eğrisi) |
| Kullanıcı ve bildirim menüleri | Düğmenin altından büyüyerek açılır, küçülerek kapanır; ok ters döner | Angular `animate.enter` / `animate.leave`, `aria-expanded` seçicisi |
| Bildirim zili | Yeni bildirim gelince (ve üzerine gelince) sallanır, rozet "pop" ile belirir | Signal + `effect` (`onChange`), `@keyframes` |
| Giriş "Giriş yap" | Hatalı şifrede sağa sola sallanır | Signal ile sınıf + `(animationend)` |
| Ay seçici | Ok gittiği yöne kayar; ay adı o yönden kayarak gelir | Tek elemanlı `@for` + `track` ile `animate.enter` |

## 🧱 Teknoloji Yığını

| Katman | Teknolojiler |
|---|---|
| Backend | Java 21, Spring Boot 4, Spring Security (JWT), Spring Data JPA, Flyway |
| Mikroservis | Spring Cloud Gateway, Eureka, OpenFeign, Resilience4j |
| Veri | MySQL 8, Redis |
| Mesajlaşma | RabbitMQ |
| Frontend | Angular 22 (signals, `animate.enter`), Bootstrap 5, SCSS, ApexCharts, Geist yazı tipi |
| Altyapı | Docker, Docker Compose |

## 🏗️ Mimari

```mermaid
flowchart LR
    FE[Angular] --> GW[API Gateway :8080]
    GW --> AUTH[auth-service]
    GW --> BUD[budget-service]
    GW --> GRP[group-service]
    GW --> NOT[notification-service]
    GRP -- Feign --> AUTH
    BUD -- Feign --> GRP
    AUTH & BUD & GRP -- event --> MQ{{RabbitMQ}}
    MQ --> BUD & GRP & NOT
```

| Servis | Port | Sorumluluk |
|---|---|---|
| `discovery-server` | 8761 | Eureka servis keşfi |
| `api-gateway` | 8080 | Tek giriş noktası, JWT doğrulama, rate limit |
| `auth-service` | 8081 | Kayıt, giriş, kullanıcı ve rol yönetimi |
| `budget-service` | 8082 | Gelir/gider, fatura, abonelik, bütçe, raporlar |
| `group-service` | 8083 | Gruplar, ortak harcamalar, borç/alacak |
| `notification-service` | 8084 | Olaylardan bildirim üretimi |

Her servisin kendi veritabanı vardır. Anında yanıt gereken istekler **Feign (REST)** ile yapılır; bildirim ve kişisel bütçeye yansıtma gibi işler **RabbitMQ** olaylarıyla asenkron yürür.

## 👥 Roller

| Rol | Kapsam | Yetkiler |
|---|---|---|
| **USER** | Sistem | Kendi bütçesini yönetir, grup kurar veya gruba katılır |
| **ADMIN** | Sistem | Kullanıcı ve kategori yönetimi, duyurular. Kullanıcıların finansal verilerini **göremez** |
| **OWNER** | Grup | Üye davet eder, üye çıkarır, grubu ve tüm harcamaları düzenler, sahipliği devreder |
| **MEMBER** | Grup | Harcama ekler, kendi harcamalarını düzenler, bakiyeleri görür |

Ayrıntılı yetki tablosu: [PROJE_PLANI.md § 13.3](PROJE_PLANI.md#133-grup-içi-roller-owner-ve-member)

## 🚀 Kurulum

### Docker ile (önerilen)

**Gereksinim:** yalnızca Docker (Compose v2 ile).

```bash
git clone https://github.com/omercnkc/cuzdanTakip.git
cd cuzdanTakip
cp .env.example .env              # şifreleri ve JWT secret'ı değiştirin
docker compose up -d --build      # ilk derleme birkaç dakika sürer
```

Uygulama: **http://localhost** (port meşgulse `.env` içinde `APP_PORT=8088` gibi bir değer verin).
Servisler birbirini bekleyerek açılır (`depends_on: service_healthy`); `docker compose ps` ile hepsinin
`healthy` olduğunu görebilirsiniz. Gateway yeni açılan servisleri ~30 sn içinde görür; bu sürede 503 dönebilir.

İlk admin hesabı `.env` içindeki `ADMIN_EMAIL` / `ADMIN_PASSWORD` ile açılışta oluşturulur; giriş yaptıktan sonra
kenar menüsünün altındaki **Yönetim paneli** bağlantısıyla panele geçilir. API dokümanı için [aşağıya](#-api-dokümanı-swagger) bakın.

Durdurmak için `docker compose down`; veritabanı dahil her şeyi silmek için `docker compose down -v`.

Dışarıya yalnızca frontend (nginx) açılır; gateway ve servisler yalnızca Docker ağında erişilebilir.
Oturum çerezi `Secure` olduğundan uygulamayı `localhost` üzerinden açın (tarayıcılar yalnızca localhost'u
HTTPS'siz güvenli sayar).

### Demo verisi (sunum için)

`dev` profiliyle açınca `demo-seed` konteyneri servisler hazır olduğunda demo verisini API üzerinden yükleyip çıkar:

```bash
docker compose --profile dev up -d --build
docker logs -f cuzdan-demo-seed          # "Tamam." yazınca hazır
```

| Kullanıcı | İçerik |
|---|---|
| `ayse@demo.local` | Son 4 ayın gelir/giderleri, 4 bütçe (biri aşılmış, biri uyarıda), 4 abonelik, 3 fatura (ödenmiş, gecikmiş, yaklaşan); "Ev Arkadaşları" grubunun sahibi |
| `mehmet@demo.local` | Kişisel işlemler; "Ev Arkadaşları"na davet koduyla katılır, onay bekleyen bir ödemesi var; "Kaş Tatili" grubunun sahibi |
| `zeynep@demo.local` | Kişisel işlemler; "Ev Arkadaşları"na e-posta davetiyle katılır, onaylanmış bir ödemesi var |

Şifre `.env` içindeki `DEMO_PASSWORD` (varsayılan `Demo12345`). Tekrar çalıştırmak veriyi çoğaltmaz. Demo verisini
silip baştan yüklemek için:

```bash
docker exec -i cuzdan-mysql sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD"' < infra/demo/reset.sql
docker compose --profile dev up demo-seed
```

Yerel geliştirmede aynı betik doğrudan çalışır (Node 22+): `API_URL=http://localhost:8080 node infra/demo/seed.mjs`

### Yerel geliştirme (servisler IDE'den)

**Gereksinimler:** Docker, Java 21, Node.js 22+. Maven kurmanız gerekmez: proje Maven Wrapper (`backend/mvnw`) ile gelir.

```bash
docker compose up -d mysql redis rabbitmq mailhog   # yalnızca altyapı
cd backend && ./mvnw clean install                   # tüm modülleri derler (Windows: mvnw.cmd)
```

Servisleri **repo kökünden** başlatın (`.env` dosyasını oradan okurlar). Önce Eureka, sonra diğerleri:

```bash
java -jar backend/discovery-server/target/discovery-server-0.0.1-SNAPSHOT.jar
java -jar backend/api-gateway/target/api-gateway-0.0.1-SNAPSHOT.jar
java -jar backend/auth-service/target/auth-service-0.0.1-SNAPSHOT.jar
java -jar backend/budget-service/target/budget-service-0.0.1-SNAPSHOT.jar
java -jar backend/group-service/target/group-service-0.0.1-SNAPSHOT.jar
java -jar backend/notification-service/target/notification-service-0.0.1-SNAPSHOT.jar
```

Frontend (`/api` istekleri proxy ile gateway'e gider):

```bash
cd frontend && npm install && npm start
```

Hızlı kontrol: `curl localhost:8080/api/budget/ping` → `{"service":"budget-service","status":"UP",...}`. Servis yeni açıldıysa gateway'in onu görmesi ~10 sn sürebilir (bu sürede 503 döner).

| Adres | Açıklama |
|---|---|
| http://localhost:4200 | Uygulama |
| http://localhost:8080 | API Gateway |
| http://localhost:8761 | Eureka paneli |
| http://localhost:15672 | RabbitMQ paneli |
| http://localhost:4200/api/docs | Swagger: dört servisin API dokümanı tek sayfada (Docker'da http://localhost/api/docs) |
| http://localhost:8025 | MailHog: `MAIL_ENABLED=true` iken gönderilen e-postalar |

## 🔧 Ortam Değişkenleri

Tüm değerler repo kökündeki `.env` dosyasından okunur (`cp .env.example .env`); `.env` git'e eklenmez.
Docker Compose, **Zorunlu** işaretli bir değer eksikse sistemi açmadan hata verir. Yerel geliştirmede servisler
aynı dosyayı repo kökünden okur.

| Değişken | Zorunlu | Örnek / varsayılan | Açıklama |
|---|:---:|---|---|
| `MYSQL_ROOT_PASSWORD` | ✔ | `change_me_root` | MySQL root şifresi; yalnızca ilk açılışta veritabanlarını ve kullanıcıları oluşturmak için |
| `AUTH_DB_PASSWORD` | ✔ | `change_me_auth` | auth-service'in yalnızca `auth_db`'ye erişen kullanıcısının şifresi |
| `BUDGET_DB_PASSWORD` | ✔ | `change_me_budget` | budget-service → `budget_db` |
| `GROUP_DB_PASSWORD` | ✔ | `change_me_group` | group-service → `group_db` |
| `NOTIFICATION_DB_PASSWORD` | ✔ | `change_me_notification` | notification-service → `notification_db` |
| `REDIS_PASSWORD` | ✔ | `change_me_redis` | Redis şifresi (refresh token, rate limit, önbellek) |
| `RABBITMQ_USER` | ✔ | `cuzdan` | RabbitMQ kullanıcı adı (panel girişi de bununla) |
| `RABBITMQ_PASSWORD` | ✔ | `change_me_rabbit` | RabbitMQ şifresi |
| `JWT_SECRET` | ✔ | — | Access token imza anahtarı (HS256); **en az 32 karakter**. Üretmek için `openssl rand -base64 48` |
| `INTERNAL_API_KEY` | ✔ | — | Servisler arası `/internal/**` çağrılarındaki `X-Internal-Api-Key` başlığı |
| `ADMIN_EMAIL` | | `admin@cuzdan.local` | Açılışta oluşturulan ilk admin hesabı; boş bırakılırsa admin oluşturulmaz |
| `ADMIN_PASSWORD` | | `Admin12345` | İlk admin şifresi |
| `APP_PORT` | | `80` | Uygulamanın açılacağı port (`http://localhost:APP_PORT`); 80 meşgulse ör. `8088`. CORS kökeni ve e-posta bağlantıları buna göre ayarlanır |
| `FRONTEND_ORIGIN` | | `http://localhost:4200` | Yalnızca yerel geliştirme: CORS için izin verilen köken (Docker'da compose kendisi ayarlar) |
| `APP_URL` | | `http://localhost:4200` | Yalnızca yerel geliştirme: e-postalardaki bağlantıların açılacağı adres |
| `MAIL_ENABLED` | | `false` | `true` ise bazı bildirimler e-posta olarak da gönderilir (Docker'da MailHog'a) |
| `MAIL_HOST` / `MAIL_PORT` | | `localhost` / `1025` | Yalnızca yerel geliştirme: SMTP sunucusu (Docker'da `mailhog:1025`) |
| `JOBS_ENABLED` | | `true` | Zamanlanmış işler (abonelik yenileme, fatura ve borç hatırlatma); `false` ile kapatılır |
| `DEMO_PASSWORD` | | `Demo12345` | `dev` profilindeki demo kullanıcılarının şifresi |

> ⚠️ `change_me` ile başlayan değerler yalnızca yerel deneme içindir; örnek değerlerle açılan servisler loga uyarı
> yazar. Sunucuya kurmadan önce hepsini değiştirin.

Servislerin kendi aralarında kullandığı adresler (`MYSQL_HOST`, `REDIS_HOST`, `RABBITMQ_HOST`, `EUREKA_URL` vb.)
Docker'da compose tarafından verilir; yerelde varsayılanları `localhost`'tur, `.env`'e yazmanız gerekmez.

## 📘 API Dokümanı (Swagger)

Dört servisin (auth, budget, group, notification) OpenAPI dokümanı gateway üzerinden tek sayfada toplanır:

| Ortam | Adres |
|---|---|
| Docker | **http://localhost/api/docs** (`APP_PORT` değiştiyse `http://localhost:APP_PORT/api/docs`) |
| Yerel geliştirme | http://localhost:4200/api/docs veya doğrudan gateway: http://localhost:8080/api/docs |

1. Sağ üstteki listeden servisi seçin.
2. Korumalı uçlar için önce `POST /api/auth/login` ile giriş yapın ve yanıttaki `accessToken` değerini kopyalayın.
3. **Authorize** düğmesine basıp token'ı yapıştırın; artık "Try it out" ile istek atabilirsiniz.

Ham OpenAPI JSON'u: `/api/docs/{servis-adı}/v3/api-docs` (ör. `/api/docs/auth-service/v3/api-docs`). Yerel geliştirmede gateway'e
`SWAGGER_ENABLED=false` verilerek kapatılabilir.

## 🧪 Testler

```bash
cd backend && ./mvnw verify              # birim + entegrasyon testleri (Docker gerekir: Testcontainers)
cd backend && ./mvnw verify -Pcoverage   # + kapsam raporu: her modülde target/site/jacoco/index.html
cd frontend && npm test -- --watch=false # Vitest
```

Entegrasyon testleri gerçek MySQL, Redis ve RabbitMQ konteynerleriyle çalışır (Docker yoksa atlanır). Servisler arası
akışlar da böyle sınanır: ör. grup harcaması olayının RabbitMQ üzerinden kişisel gidere yansıması, bütçe eşiği
bildirimi, oturumun kayıt → giriş → refresh → çıkış döngüsü.

## 🔒 Güvenlik

Sahiplik kontrolleri, `/internal/**` katmanları, sırlar, CORS ve loglar için yapılan gözden geçirme:
[GUVENLIK.md](GUVENLIK.md). **Sunucuya kurmadan önce** `.env` içindeki tüm `change_me` değerlerini
değiştirin (`openssl rand -base64 48`); örnek değerlerle açılan servisler loga uyarı yazar.

## 📁 Proje Yapısı

```
cuzdanTakip/
├── backend/
│   ├── common-lib/            # Ortak hata yönetimi, güvenlik, event DTO'ları
│   ├── discovery-server/
│   ├── api-gateway/
│   ├── auth-service/
│   ├── budget-service/
│   ├── group-service/
│   └── notification-service/
├── frontend/                  # Angular uygulaması
├── infra/                     # MySQL init, performans ve demo verisi betikleri
├── docs/
│   ├── brand/                 # Logo: ana görsel ve README için küçük kopya
│   └── screenshots/           # README ekran görüntüleri
├── .env.example               # Ortam değişkenleri şablonu
├── docker-compose.yml
├── PRODUCT.md                 # Ürün özeti: kullanıcılar, amaç, sınırlar
├── DESIGN.md                  # Arayüz tasarım sistemi: renkler, yazı, bileşenler
└── PROJE_PLANI.md             # Detaylı tasarım dokümanı
```

## 🗺️ Yol Haritası

Alt görevler ve her fazın “bitti” kriterleri: [GOREVLER.md](GOREVLER.md)

- [x] Proje planlaması ve mimari tasarım
- [x] Faz 0 – Altyapı (gateway, discovery, common-lib, docker-compose)
- [x] Faz 1 – Kimlik doğrulama
- [x] Faz 2 – Gelir/gider ve kategoriler
- [x] Faz 3 – Abonelik, fatura, bütçe ve job'lar
- [x] Faz 4 – Dashboard ve grafikler
- [x] Faz 5 – Grup ve ortak harcamalar
- [x] Faz 6 – RabbitMQ olayları ve bildirimler
- [x] Faz 7 – Admin paneli
- [ ] Faz 8 – Testler ve son kontroller (son prova kaldı)

---

## 📄 Daha Fazlası

API uç noktaları, veritabanı tabloları, servisler arası iletişim, job'lar ve ekran tasarımları [PROJE_PLANI.md](PROJE_PLANI.md) dosyasında yer alır.

Kafein staj projesi olarak geliştirilmektedir.
