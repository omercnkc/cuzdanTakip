-- Performans test verisini siler (seed.sql'in eklediği her şey). Yalnızca 990001–990050 kullanıcıları.
-- Çalıştırma: docker exec -i cuzdan-mysql sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" budget_db' < infra/perf/cleanup.sql
DELETE FROM bills         WHERE user_id BETWEEN 990001 AND 990050;
DELETE FROM subscriptions WHERE user_id BETWEEN 990001 AND 990050;
DELETE FROM budgets       WHERE user_id BETWEEN 990001 AND 990050;
DELETE FROM transactions  WHERE user_id BETWEEN 990001 AND 990050;
DROP TABLE IF EXISTS perf_expense_categories, perf_income_categories;
