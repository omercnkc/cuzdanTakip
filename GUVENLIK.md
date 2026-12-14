# Güvenlik gözden geçirmesi (Faz 8.6)

Tarih: 14 Aralık 2026. Kod taraması + çalışan Docker sisteminde deneme. Her madde için ne kontrol edildiği,
nasıl doğrulandığı ve sonuç.

## Özet

| Alan | Sonuç |
|---|---|
| Sahiplik (IDOR) | ✅ Tüm `{id}` uçları kullanıcıya veya gruba göre aranıyor; açık bulunmadı |
| `/internal/**` | ✅ Üç katman kapalı (nginx, gateway, servis anahtarı); gateway katmanı 8.5'te sertleştirildi |
| Gizli bilgiler | ✅ Kodda/git geçmişinde sır yok; ⚠️ örnek sırla açılışta artık uyarı veriliyor |
| CORS | ✅ Tek açık köken, yabancı köken 403 |
| Loglar | ✅ Token/şifre loglanmıyor; 🔧 tekil anahtar ihlalinde değer maskelendi |
| Ek bulgu | 🔧 72 byte'ı aşan Türkçe şifre kayıtta 500 veriyordu → 400 |

✅ sorun yok · 🔧 bu adımda düzeltildi · ⚠️ bilinçli olarak kabul edilen risk

## 1. Sahiplik kontrolü

~115 uç noktanın envanteri çıkarıldı; yol parametresi alan her uç için servis katmanındaki sorgu incelendi.

- **budget-service:** işlem, fatura, bütçe, abonelik `findByIdAndUserId`; kategori `findVisibleById(id, userId)`
  (başkasının özel kategorisi kendi kaydında da kullanılamaz). Testi: `OwnershipIntegrationTest`.
- **group-service:** her işlem `GroupAccessService` üzerinden (`requireMember`, `requireActiveGroupMember`,
  `requireOwner`, `requireExpenseEditor`). Harcama ve ödeme `findByIdAndGroupId` ile aranır: üyesi olunan grubun
  yolundan başka grubun kaydı okunamaz. Davet yalnızca alıcısına açık (değilse 404); ödemeyi yalnızca alacaklı
  onaylar/reddeder. Testi: `GroupAccessIntegrationTest`.
- **notification-service:** `findByIdAndUserId`.
- **auth-service:** kullanıcı uçları yalnızca `/me`; başka kullanıcıya erişim `/api/admin/**` (ADMIN rolü).

⚠️ Kabul edilen: grup id'si için üye olmayana 403 (grup var), olmayan gruba 404 döner; grup varlığı sızar.
id'ler ardışık olduğu için ek bilgi vermez, "üye değilsin" mesajı kullanıcıya daha anlaşılırdır.

## 2. `/internal/**`

| Katman | Davranış | Doğrulama |
|---|---|---|
| nginx | Yalnızca `/api/` gateway'e gider; `..` çözülür | `/api/auth/../../internal/users/1` → SPA sayfası (200 HTML) |
| Gateway | `InternalPathBlockingWebFilter`: çözülmüş, küçük harfe çevrilmiş, nokta segmentleri atılmış yolda `/internal` → 404 | Docker ağından doğrudan: `..` ve `%2e%2e` → 404 ROUTE_NOT_FOUND |
| Servis | `/internal/**` → `ROLE_INTERNAL`, yalnızca `X-Internal-Api-Key` ile (sabit süreli karşılaştırma) | `InternalApiKeyFilterTest`; anahtarsız veya kullanıcı token'ıyla → 401 |

8.5 öncesi gateway `..` içeren yolu servise iletiyordu; servisteki Spring Security `StrictHttpFirewall` isteği
400 ile reddettiği için istismar edilemedi (eski imajla denendi). Gateway katmanı yine de düzeltildi.

Gateway'in `/actuator/gateway` uç noktası yapılandırmada açılacaklar listesindeydi. Bu sürümde kayıtlı olmadığı
için erişilemiyordu (denendi: 404), ama açılırsa kimlik doğrulamasız rota eklemeye izin verir (JWT kontrolü
GlobalFilter'dır, actuator'ı korumaz). Listeden çıkarıldı ve `access: none` ile kapatıldı.

## 3. Gizli bilgiler

- Servis yml'lerinde varsayılan değerli sır yok; compose eksik sırda `:?` ile açılmayı reddeder.
- `.env` `.gitignore`'da; git geçmişinde hiç yer almamış (`git log --all -- .env` boş).
- JWT sırrı en az 32 byte olmazsa servis açılmaz.
- ⚠️ `.env.example`'daki örnek değerler (`change_me…`) yeterince uzun olduğundan servisler bunlarla açılabiliyordu.
  Örnek `JWT_SECRET` ile herkes ADMIN token'ı imzalayabilir. Yerel geliştirmeyi bozmamak için açılış
  engellenmiyor; `JWT_SECRET` veya `INTERNAL_API_KEY` örnek değerdeyse her serviste açılışta
  `GÜVENLİK: … hâlâ .env.example'daki örnek değerde` uyarısı loglanır (değerin kendisi loglanmaz).
  **Sunucuya kurmadan önce** tüm `change_me` değerleri `openssl rand -base64 48` ile değiştirilmelidir.

## 4. CORS

Yalnızca gateway'de, tek açık köken (`FRONTEND_ORIGIN`), `allow-credentials: true`, `*` yok. Servislerde kapalı.
Denendi: `Origin: https://kotu-site.example` ile ön kontrol (OPTIONS) ve gerçek POST → 403.

## 5. Loglar

- Kod taraması: log satırlarında token, şifre, cookie, API anahtarı yok; e-posta bilerek loglanmıyor
  (yalnızca ilk admin oluşturma mesajı yöneticinin kendi adresini yazar).
- Şifre içeren istek nesneleri `toString()`'i ezerek şifreyi gizler; doğrulama hatası yanıtı reddedilen değeri
  içermez (yalnızca alan adı ve mesaj).
- 5xx yanıtlar iç ayrıntı içermez (`GatewayErrorHandlerTest`, frontend `describeHttpError`).
- 🔧 Tekil anahtar ihlalinde MySQL mesajı çakışan değeri içeriyordu
  (`Duplicate entry 'ayse@…' for key …`). Değer artık `***` ile maskeleniyor, kısıt adı kalıyor.
- Çalışan sistemde tüm servis logları tarandı: JWT sırrı, servis anahtarı, admin/demo şifresi, Bearer token → 0.

## 6. Ek bulgu: BCrypt 72 byte sınırı

Şifre kuralı 72 **karakter** idi; BCrypt 72 **byte** işler ve Spring Security 7 fazlasında hata fırlatır.
Türkçe harfler UTF-8'de 2 byte olduğu için 41 karakterlik `şşş…1` (81 byte) doğrulamadan geçip kayıtta 500
veriyordu. `@MaxUtf8Bytes(72)` eklendi (kayıt ve şifre değiştirme); frontend aynı kuralı uygular.
Girişte sorun yok: `matches()` uzun şifrede hata değil `false` döner.

## Kapsam dışı / sonraki adımlar

- HTTPS: sertifika ve `Strict-Transport-Security` kurulum ortamına bağlı (nginx önünde TLS sonlandırma).
- Content-Security-Policy başlığı yok; Angular derlemesi satır içi stil kullandığı için ayrı çalışma gerektirir.
- Kayıt ucu e-postanın kayıtlı olduğunu söyler (409). Hesap varlığı bu yolla öğrenilebilir; giriş/kayıt
  IP başına dakikada 10 istekle sınırlı olduğu için toplu tarama yavaştır.
- Bağımlılık açıkları: frontend `npm audit --omit=dev` → 0 açık. Backend için OWASP Dependency-Check
  çalıştırılmadı (NVD veritabanı indirmesi gerektirir).
