-- Demo verisini (seed.mjs'in eklediği her şeyi) tüm veritabanlarından siler: @demo.local kullanıcıları,
-- onların kişisel verisi, sahibi oldukları gruplar ve bildirimleri. Diğer kullanıcılara dokunmaz.
-- Çalıştırma (sonra seed'i yeniden çalıştırın):
--   docker exec -i cuzdan-mysql sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD"' < infra/demo/reset.sql
--   docker compose --profile dev up demo-seed

USE auth_db;  -- geçici tablolar için varsayılan şema

CREATE TEMPORARY TABLE demo_users (id BIGINT PRIMARY KEY)
    SELECT id FROM auth_db.users WHERE email LIKE '%@demo.local';
CREATE TEMPORARY TABLE demo_groups (id BIGINT PRIMARY KEY)
    SELECT id FROM group_db.expense_groups WHERE owner_id IN (SELECT id FROM demo_users);

-- group_db: önce çocuk tablolar (FK sırası)
DELETE FROM group_db.expense_shares
    WHERE group_expense_id IN (SELECT id FROM group_db.group_expenses WHERE group_id IN (SELECT id FROM demo_groups));
DELETE FROM group_db.group_expenses    WHERE group_id IN (SELECT id FROM demo_groups);
DELETE FROM group_db.settlements       WHERE group_id IN (SELECT id FROM demo_groups);
DELETE FROM group_db.group_invitations WHERE group_id IN (SELECT id FROM demo_groups);
DELETE FROM group_db.group_members     WHERE group_id IN (SELECT id FROM demo_groups)
                                          OR user_id IN (SELECT id FROM demo_users);
DELETE FROM group_db.expense_groups    WHERE id IN (SELECT id FROM demo_groups);

-- budget_db: fatura işleme bağlı, bütçe/abonelik/fatura kategoriye bağlı
DELETE FROM budget_db.bills         WHERE user_id IN (SELECT id FROM demo_users);
DELETE FROM budget_db.subscriptions WHERE user_id IN (SELECT id FROM demo_users);
DELETE FROM budget_db.budgets       WHERE user_id IN (SELECT id FROM demo_users);
DELETE FROM budget_db.transactions  WHERE user_id IN (SELECT id FROM demo_users);
DELETE FROM budget_db.categories    WHERE user_id IN (SELECT id FROM demo_users);

DELETE FROM notification_db.notifications            WHERE user_id IN (SELECT id FROM demo_users);
DELETE FROM notification_db.notification_preferences WHERE user_id IN (SELECT id FROM demo_users);

DELETE FROM auth_db.users WHERE id IN (SELECT id FROM demo_users);

DROP TEMPORARY TABLE demo_users, demo_groups;
