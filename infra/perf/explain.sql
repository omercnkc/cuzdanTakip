-- Ana sorguların planı ve gerçek süresi (EXPLAIN ANALYZE). Sorgular Hibernate'in ürettiği SQL'in sadeleştirilmiş
-- karşılığıdır (soft delete koşulu dahil). seed.sql'den sonra çalıştırılır.
-- Çalıştırma: docker exec -i cuzdan-mysql sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" budget_db' < infra/perf/explain.sql
SET @u := 990001;
SET @ms := DATE_FORMAT(CURDATE(), '%Y-%m-01');
SET @me := LAST_DAY(CURDATE());

SELECT '1 İşlem listesi: bu ay, tarihe göre, ilk sayfa' AS sorgu;
EXPLAIN ANALYZE SELECT * FROM transactions t WHERE t.deleted_at IS NULL AND t.user_id = @u
  AND t.transaction_date BETWEEN @ms AND @me ORDER BY t.transaction_date DESC, t.id DESC LIMIT 20;

SELECT '2 İşlem listesi: filtresiz, ilk sayfa (en sık açılan)' AS sorgu;
EXPLAIN ANALYZE SELECT * FROM transactions t WHERE t.deleted_at IS NULL AND t.user_id = @u
  ORDER BY t.transaction_date DESC, t.id DESC LIMIT 20;

SELECT '3 İşlem listesi toplamları (filtresiz)' AS sorgu;
EXPLAIN ANALYZE SELECT SUM(CASE WHEN type='INCOME' THEN amount ELSE 0 END), SUM(CASE WHEN type='EXPENSE' THEN amount ELSE 0 END), COUNT(*)
  FROM transactions t WHERE t.deleted_at IS NULL AND t.user_id = @u;

SELECT '4 Bütçe durumu / eşik: ayın kategori giderleri' AS sorgu;
EXPLAIN ANALYZE SELECT category_id, SUM(amount) FROM transactions t WHERE t.deleted_at IS NULL AND t.user_id = @u
  AND t.type = 'EXPENSE' AND t.transaction_date BETWEEN @ms AND @me GROUP BY category_id;

SELECT '5 Rapor: 12 aylık trend' AS sorgu;
EXPLAIN ANALYZE SELECT YEAR(transaction_date), MONTH(transaction_date), type, SUM(amount) FROM transactions t
  WHERE t.deleted_at IS NULL AND t.user_id = @u AND t.transaction_date BETWEEN @ms - INTERVAL 11 MONTH AND @me
  GROUP BY YEAR(transaction_date), MONTH(transaction_date), type;

SELECT '6 Rapor: kategori dağılımı (2 yıl, en geniş aralık)' AS sorgu;
EXPLAIN ANALYZE SELECT c.id, c.name, c.color, SUM(t.amount) s FROM transactions t JOIN categories c ON c.id = t.category_id
  WHERE t.deleted_at IS NULL AND t.user_id = @u AND t.type = 'EXPENSE'
  AND t.transaction_date BETWEEN CURDATE() - INTERVAL 2 YEAR AND CURDATE() GROUP BY c.id, c.name, c.color ORDER BY s DESC, c.name;

SELECT '7 Rapor: günlük harcama (bu ay)' AS sorgu;
EXPLAIN ANALYZE SELECT transaction_date, SUM(amount) FROM transactions t WHERE t.deleted_at IS NULL AND t.user_id = @u
  AND t.type = 'EXPENSE' AND t.transaction_date BETWEEN @ms AND @me GROUP BY transaction_date;

SELECT '8 Dashboard: son 5 işlem' AS sorgu;
EXPLAIN ANALYZE SELECT * FROM transactions t WHERE t.deleted_at IS NULL AND t.user_id = @u
  ORDER BY t.transaction_date DESC, t.created_at DESC, t.id DESC LIMIT 5;

SELECT '9 Dashboard: ödenmemiş faturalar (7 gün)' AS sorgu;
EXPLAIN ANALYZE SELECT * FROM bills b WHERE b.user_id = @u AND b.status <> 'PAID' AND b.due_date <= CURDATE() + INTERVAL 7 DAY
  ORDER BY b.due_date, b.id;

SELECT '10 Dashboard: yaklaşan abonelikler' AS sorgu;
EXPLAIN ANALYZE SELECT * FROM subscriptions s WHERE s.user_id = @u AND s.status = 'ACTIVE'
  AND s.next_billing_date <= CURDATE() + INTERVAL 7 DAY AND (s.end_date IS NULL OR s.next_billing_date <= s.end_date)
  ORDER BY s.next_billing_date, s.id;

SELECT '11 Aylık özet job: tüm kullanıcıların geçen ay toplamları' AS sorgu;
EXPLAIN ANALYZE SELECT user_id, type, SUM(amount), COUNT(*) FROM transactions t WHERE t.deleted_at IS NULL
  AND t.transaction_date BETWEEN @ms - INTERVAL 1 MONTH AND @ms - INTERVAL 1 DAY GROUP BY user_id, type;
