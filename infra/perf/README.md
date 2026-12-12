# Performans testi (Faz 4.5)

Gerçekçi hacimde (tek kullanıcıda 10.000 işlem, tabloda toplam 50.000) ana sorguların planını ve
uçların gerçek yanıt süresini ölçmek için betikler. Hepsi `budget_db` üzerinde çalışır ve yalnızca
**990001–990050** kullanıcılarına dokunur; gerçek veriye karışmaz.

| Dosya | Ne yapar |
|---|---|
| `seed.sql` | Önceki perf verisini silip yeniden üretir: 990001'e son 730 güne yayılmış 10.000 işlem (%1'i soft-delete, her 10. işlem gelir), 990002–990050'ye toplam 40.000 işlem; 990001'e bu ayın 6 bütçesi, 12 abonelik, 72 fatura. Sonunda `ANALYZE TABLE` çalıştırır. ~2 sn. |
| `explain.sql` | 11 ana sorgunun `EXPLAIN ANALYZE` çıktısı (Hibernate SQL'inin sadeleştirilmiş hali, soft-delete koşulu dahil). |
| `cleanup.sql` | Perf verisini tamamen siler. |

## Çalıştırma

```bash
# MySQL konteyneri ayakta, budget-service en az bir kez açılmış (Flyway V5 uygulanmış) olmalı
docker exec -i cuzdan-mysql sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" budget_db' < infra/perf/seed.sql
docker exec -i cuzdan-mysql sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" budget_db' < infra/perf/explain.sql
# ... uçları 990001 kullanıcısının JWT'siyle çağır ...
docker exec -i cuzdan-mysql sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" budget_db' < infra/perf/cleanup.sql
```

## EXPLAIN ANALYZE sonuçları (50.000 satır, 990001 = 10.000 işlem)

| # | Sorgu | Kullanılan index | Önce | Sonra |
|---|---|---|---|---|
| 1 | İşlem listesi, bu ay filtreli | `idx_transactions_user_date` (range, ters) | 0,5 ms | — |
| 2 | İşlem listesi, filtresiz ilk sayfa | `idx_transactions_user_date` (ters, LIMIT erken biter) | 0,7 ms | — |
| 3 | Liste toplamları, filtresiz | `idx_transactions_user_date` (10k satır okunur) | 25,7 ms | — |
| 4 | Bu ayın kategori harcaması (bütçe) | `idx_transactions_user_date` | 1,5 ms | — |
| 5 | 12 aylık trend | `idx_transactions_user_type_category` | 32 ms | — |
| 6 | Kategori dağılımı, 2 yıl | `idx_transactions_user_date` | 40,8 ms | — |
| 7 | Günlük harcama, bu ay | `idx_transactions_user_date` | 0,7 ms | — |
| 8 | Dashboard son 5 işlem | önce: 10k satır okuyup **filesort**; sonra: `user_date` ters, 5 satırda durur | **38,7 ms** | **0,4 ms** |
| 9 | Yaklaşan faturalar | bills index'i | 0,06 ms | — |
| 10 | Yaklaşan abonelikler | subscriptions index'i | 0,03 ms | — |
| 11 | Aylık özet job'u (tüm kullanıcılar, geçen ay) | önce: tüm tabloyu index taraması (50k); sonra: `idx_transactions_date` range | **117 ms** | **8,4 ms** |

3, 5 ve 6 tek kullanıcının tüm aralığını topladığı için satır sayısıyla doğrusal; 10k işlemde 25–40 ms
kabul edilebilir ve sonuçları 4.3'teki Redis önbelleğinde tutuluyor.

### Yapılan iki düzeltme

1. **Son 5 işlem sıralaması** — `ORDER BY transaction_date DESC, created_at DESC, id DESC` index'te
   olmayan `created_at` yüzünden tüm satırları okuyup sıralıyordu. `created_at` çıkarıldı:
   `ORDER BY transaction_date DESC, id DESC` (`id` otomatik artan olduğu için aynı gün içinde ekleme
   sırasıyla aynı; gerçek veride farklı sıralanan satır sayısı 0). InnoDB ikincil index'i birincil
   anahtarı içerdiğinden `(user_id, transaction_date)` index'i bu sıralamayı doğrudan verir.
2. **`V5__transactions_date_index.sql`** — aylık özet job'u `user_id` koşulu olmadan tarih aralığına
   bakıyor; `user_id` ile başlayan index'ler işe yaramıyordu. `transaction_date` tek başına index'lendi.

## Canlı uç süreleri (990001, 10.000 işlem)

Sunucu ısındıktan sonra; *soğuk* = her çağrıda farklı parametre (önbellekte yok, 12 çağrı),
*sıcak* = aynı istek 20 kez (Redis'ten).

| Uç | Soğuk medyan | Soğuk en kötü | Sıcak medyan |
|---|---|---|---|
| `GET /api/dashboard/summary` | 42 ms | 113 ms | 13 ms |
| `GET /api/reports/monthly-trend` | 63 ms | 107 ms | 8,5 ms |
| `GET /api/reports/category-distribution` (2 yıl) | 55 ms | 135 ms | 5,7 ms |
| `GET /api/reports/daily-spending` | 14 ms | 38 ms | 8,4 ms |
| `GET /api/reports/payment-methods` (2 yıl) | 50 ms | 107 ms | 4,5 ms |
| `GET /api/reports/budget-vs-actual` | 22 ms | 84 ms | 7,1 ms |
| `GET /api/transactions` (sayfa + toplamlar, önbelleksiz) | 70 ms | 99 ms | — |

Hedef "10.000 işlemde dashboard 500 ms altında": en kötü soğuk çağrı bile 113 ms.
