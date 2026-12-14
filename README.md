# 💰 Cüzdan Takip

**Kişisel bütçe ve grup içi ortak harcama takip uygulaması.** Gelirlerinizi, giderlerinizi, faturalarınızı ve aboneliklerinizi tek yerden yönetin. Arkadaşlarınızla yaptığınız ortak harcamaları bölüştürün ve kimin kime ne kadar borcu olduğunu anında görün.

> 🚧 **Durum:** Faz 0 (altyapı) tamamlandı, sırada Faz 1 – Kimlik doğrulama var. Ayrıntılı tasarım: [PROJE_PLANI.md](PROJE_PLANI.md)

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

## 🧱 Teknoloji Yığını

| Katman | Teknolojiler |
|---|---|
| Backend | Java 21, Spring Boot 4, Spring Security (JWT), Spring Data JPA, Flyway |
| Mikroservis | Spring Cloud Gateway, Eureka, OpenFeign, Resilience4j |
| Veri | MySQL 8, Redis |
| Mesajlaşma | RabbitMQ |
| Frontend | Angular 22, Bootstrap 5, SCSS, ApexCharts |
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

API dokümanları (Swagger): **http://localhost/api/docs** — sağ üstteki listeden servis seçilir; korumalı uçlar için
`/api/auth/login` yanıtındaki `accessToken` değerini "Authorize" penceresine yapıştırın.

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
├── docker-compose.yml
└── PROJE_PLANI.md             # Detaylı tasarım dokümanı
```

## 🗺️ Yol Haritası

Alt görevler ve her fazın “bitti” kriterleri: [GOREVLER.md](GOREVLER.md)

- [x] Proje planlaması ve mimari tasarım
- [x] Faz 0 – Altyapı (gateway, discovery, common-lib, docker-compose)
- [ ] Faz 1 – Kimlik doğrulama
- [ ] Faz 2 – Gelir/gider ve kategoriler
- [ ] Faz 3 – Abonelik, fatura, bütçe ve job'lar
- [ ] Faz 4 – Dashboard ve grafikler
- [ ] Faz 5 – Grup ve ortak harcamalar
- [ ] Faz 6 – RabbitMQ olayları ve bildirimler
- [ ] Faz 7 – Admin paneli
- [ ] Faz 8 – Testler ve son kontroller

---

## 📄 Daha Fazlası

API uç noktaları, veritabanı tabloları, servisler arası iletişim, job'lar ve ekran tasarımları [PROJE_PLANI.md](PROJE_PLANI.md) dosyasında yer alır.

Kafein staj projesi olarak geliştirilmektedir.
