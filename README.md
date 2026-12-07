# 💰 Cüzdan Takip

**Kişisel bütçe ve grup içi ortak harcama takip uygulaması.** Gelirlerinizi, giderlerinizi, faturalarınızı ve aboneliklerinizi tek yerden yönetin. Arkadaşlarınızla yaptığınız ortak harcamaları bölüştürün ve kimin kime ne kadar borcu olduğunu anında görün.

> 🚧 **Durum:** Planlama tamamlandı, geliştirme başlıyor. Ayrıntılı tasarım: [PROJE_PLANI.md](PROJE_PLANI.md)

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
| Backend | Java 21, Spring Boot 3, Spring Security (JWT), Spring Data JPA, Flyway |
| Mikroservis | Spring Cloud Gateway, Eureka, OpenFeign, Resilience4j |
| Veri | MySQL 8, Redis |
| Mesajlaşma | RabbitMQ |
| Frontend | Angular, Bootstrap 5, SCSS, ApexCharts |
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
| **OWNER** | Grup | Grubu düzenler, üye çıkarır, tüm harcamaları düzenler, sahipliği devreder |
| **MEMBER** | Grup | Harcama ekler, kendi harcamalarını düzenler, davet gönderir |

Ayrıntılı yetki tablosu: [PROJE_PLANI.md § 13.3](PROJE_PLANI.md#133-grup-içi-roller-owner-ve-member)

## 🚀 Kurulum

> Kod geliştirildikçe bu bölüm güncellenecek.

**Gereksinimler:** Docker ve Docker Compose. Yerel geliştirme için ayrıca Java 21, Maven ve Node.js LTS.

```bash
git clone https://github.com/omercnkc/cuzdanTakip.git
cd cuzdanTakip
cp .env.example .env          # DB şifresi, JWT secret vb. değerleri doldurun
docker compose up -d --build
```

| Adres | Açıklama |
|---|---|
| http://localhost:4200 | Uygulama |
| http://localhost:8080 | API Gateway |
| http://localhost:8761 | Eureka paneli |
| http://localhost:15672 | RabbitMQ paneli |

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
├── infra/                     # MySQL init betikleri
├── docker-compose.yml
└── PROJE_PLANI.md             # Detaylı tasarım dokümanı
```

## 🗺️ Yol Haritası

- [x] Proje planlaması ve mimari tasarım
- [ ] Faz 0 – Altyapı (gateway, discovery, common-lib, docker-compose)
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
