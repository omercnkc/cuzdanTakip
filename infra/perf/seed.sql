-- =====================================================================================================
-- Performans test verisi (GOREVLER 4.5). budget_db'ye doğrudan yazar; önce eski perf verisini siler.
--
--   Kullanıcı 990001 ("perf kullanıcısı"): 10.000 işlem (son 24 ay), %1'i silinmiş; bu ayın toplam +
--     5 kategori bütçesi; 12 abonelik; 24 ay × 3 fatura (geçmişler ödenmiş, bu ayınkiler bekliyor/gecikmiş).
--   Kullanıcı 990002–990050: toplam 40.000 işlem. İndeksin "kullanıcıya göre daraltma"sı ancak tabloda başka
--     kullanıcıların verisi de varken anlam taşır; tek kullanıcılı tabloda her sorgu zaten tüm tabloyu okur.
--
-- Çalıştırma (proje kökünden):
--   docker exec -i cuzdan-mysql sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" budget_db' < infra/perf/seed.sql
-- Silme: infra/perf/cleanup.sql
-- =====================================================================================================

SET @perf_user   := 990001;
SET @perf_rows   := 10000;
SET @other_users := 49;
SET @other_rows  := 40000;
SET @today       := CURDATE();
SET @month_start := DATE_FORMAT(@today, '%Y-%m-01');
SET SESSION cte_max_recursion_depth = 100000;

DELETE FROM bills         WHERE user_id BETWEEN 990001 AND 990050;
DELETE FROM subscriptions WHERE user_id BETWEEN 990001 AND 990050;
DELETE FROM budgets       WHERE user_id BETWEEN 990001 AND 990050;
DELETE FROM transactions  WHERE user_id BETWEEN 990001 AND 990050;

-- Sistem kategorileri, sıra numarasıyla (n mod adet ile seçmek için). Geçici değil: MySQL geçici tabloyu
-- aynı sorguda iki kez açamaz.
DROP TABLE IF EXISTS perf_expense_categories, perf_income_categories;
CREATE TABLE perf_expense_categories AS
    SELECT ROW_NUMBER() OVER (ORDER BY id) - 1 AS k, id FROM categories
    WHERE user_id IS NULL AND type = 'EXPENSE' AND active AND code <> 'GROUP_EXPENSE';
CREATE TABLE perf_income_categories AS
    SELECT ROW_NUMBER() OVER (ORDER BY id) - 1 AS k, id FROM categories
    WHERE user_id IS NULL AND type = 'INCOME' AND active;
SET @expense_count := (SELECT COUNT(*) FROM perf_expense_categories);
SET @income_count  := (SELECT COUNT(*) FROM perf_income_categories);

-- İşlemler: her 10 işlemden 1'i gelir. Tarihler son 730 güne yayılır (7919 asal: günler düzgün dağılır).
INSERT INTO transactions (user_id, category_id, type, amount, currency, description, transaction_date,
                          payment_method, source, deleted_at, created_at, updated_at)
WITH RECURSIVE seq (n) AS (
    SELECT 1 UNION ALL SELECT n + 1 FROM seq WHERE n < @perf_rows + @other_rows
)
SELECT IF(n <= @perf_rows, @perf_user, @perf_user + 1 + (n % @other_users)),
       IF(n % 10 = 0, ic.id, ec.id),
       IF(n % 10 = 0, 'INCOME', 'EXPENSE'),
       IF(n % 10 = 0, 5000 + (n * 13) % 20000, 10 + (n * 37) % 2000 + (n % 100) / 100),
       'TRY',
       CONCAT('perf-', n),
       @today - INTERVAL ((n * 7919) % 730) DAY,
       ELT(n % 4 + 1, 'CASH', 'CARD', 'TRANSFER', NULL),
       'MANUAL',
       IF(n % 100 = 7, UTC_TIMESTAMP(6), NULL),
       UTC_TIMESTAMP(6) - INTERVAL ((n * 7919) % 730) DAY,
       UTC_TIMESTAMP(6)
FROM seq
JOIN perf_expense_categories ec ON ec.k = n % @expense_count
JOIN perf_income_categories ic ON ic.k = n % @income_count;

-- Bu ayın bütçeleri: toplam + ilk 5 gider kategorisi
INSERT INTO budgets (user_id, category_id, period, limit_amount, alert_threshold, created_at, updated_at)
VALUES (@perf_user, NULL, @month_start, 150000, 80, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6));
INSERT INTO budgets (user_id, category_id, period, limit_amount, alert_threshold, created_at, updated_at)
SELECT @perf_user, id, @month_start, 10000 + k * 5000, 80, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)
FROM perf_expense_categories WHERE k < 5;

-- 12 aktif abonelik, sıradaki ödemeler önümüzdeki 1–24 gün
INSERT INTO subscriptions (user_id, category_id, name, amount, billing_cycle, start_date, next_billing_date,
                           reminder_days_before, auto_create_expense, status, created_at, updated_at)
WITH RECURSIVE seq (n) AS (SELECT 1 UNION ALL SELECT n + 1 FROM seq WHERE n < 12)
SELECT @perf_user, (SELECT id FROM categories WHERE code = 'SUBSCRIPTION'), CONCAT('Perf abonelik ', n),
       49.90 + n * 10, 'MONTHLY', @today - INTERVAL 1 YEAR, @today + INTERVAL (n * 2) DAY, 3, TRUE, 'ACTIVE',
       UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)
FROM seq;

-- Faturalar: 24 ay × 3. Geçmiş aylar ödenmiş (ödeme işlemi olarak perf kullanıcısının ilk işlemi), bu ayın
-- ilk faturası gecikmiş, diğer ikisi bekliyor.
SET @any_tx := (SELECT MIN(id) FROM transactions WHERE user_id = @perf_user);
INSERT INTO bills (user_id, category_id, name, amount, due_date, due_day, status, recurrence, paid_transaction_id,
                   paid_date, paid_amount, created_at, updated_at)
WITH RECURSIVE months (m) AS (SELECT 0 UNION ALL SELECT m + 1 FROM months WHERE m < 23),
     kinds (b, title, day_of_month) AS (SELECT 1, 'Elektrik', 5 UNION ALL SELECT 2, 'Su', 20 UNION ALL SELECT 3, 'İnternet', 28)
SELECT @perf_user, (SELECT id FROM categories WHERE code = 'BILL'), CONCAT(title, ' (perf)'), 300 + b * 100,
       due, day_of_month,
       CASE WHEN m > 0 THEN 'PAID' WHEN due < @today THEN 'OVERDUE' ELSE 'PENDING' END,
       'MONTHLY',
       IF(m > 0, @any_tx, NULL), IF(m > 0, due, NULL), IF(m > 0, 300 + b * 100, NULL),
       UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)
FROM months
CROSS JOIN kinds
CROSS JOIN LATERAL (SELECT (@month_start - INTERVAL m MONTH) + INTERVAL (day_of_month - 1) DAY AS due) d;

DROP TABLE perf_expense_categories, perf_income_categories;
ANALYZE TABLE transactions, bills, subscriptions, budgets;

SELECT 'perf kullanıcısı işlemleri' AS veri, COUNT(*) AS adet FROM transactions WHERE user_id = @perf_user
UNION ALL SELECT 'tüm perf işlemleri', COUNT(*) FROM transactions WHERE user_id BETWEEN 990001 AND 990050
UNION ALL SELECT 'tablodaki tüm işlemler', COUNT(*) FROM transactions
UNION ALL SELECT 'perf bütçeleri', COUNT(*) FROM budgets WHERE user_id = @perf_user
UNION ALL SELECT 'perf abonelikleri', COUNT(*) FROM subscriptions WHERE user_id = @perf_user
UNION ALL SELECT 'perf faturaları', COUNT(*) FROM bills WHERE user_id = @perf_user;
