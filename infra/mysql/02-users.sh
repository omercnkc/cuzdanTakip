#!/bin/bash
# Her servis için yalnızca kendi veritabanında yetkili bir kullanıcı oluşturur.
# Şifreler docker-compose üzerinden .env'den gelir (SQL dosyasına gizli bilgi yazılmaz).
set -euo pipefail

mysql -uroot -p"${MYSQL_ROOT_PASSWORD}" <<SQL
CREATE USER IF NOT EXISTS 'auth_user'@'%'         IDENTIFIED BY '${AUTH_DB_PASSWORD}';
CREATE USER IF NOT EXISTS 'budget_user'@'%'       IDENTIFIED BY '${BUDGET_DB_PASSWORD}';
CREATE USER IF NOT EXISTS 'group_user'@'%'        IDENTIFIED BY '${GROUP_DB_PASSWORD}';
CREATE USER IF NOT EXISTS 'notification_user'@'%' IDENTIFIED BY '${NOTIFICATION_DB_PASSWORD}';

GRANT ALL PRIVILEGES ON auth_db.*         TO 'auth_user'@'%';
GRANT ALL PRIVILEGES ON budget_db.*       TO 'budget_user'@'%';
GRANT ALL PRIVILEGES ON group_db.*        TO 'group_user'@'%';
GRANT ALL PRIVILEGES ON notification_db.* TO 'notification_user'@'%';

FLUSH PRIVILEGES;
SQL
