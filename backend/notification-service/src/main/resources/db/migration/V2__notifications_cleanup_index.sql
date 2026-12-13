-- NotificationCleanupJob (6.9) her gün "okunmuş ve 90 günden eski" bildirimleri siler. Mevcut index user_id ile
-- başladığı için bu sorguya yaramaz (tablo baştan sona taranırdı); bu index ile yalnızca silinecek satırlar okunur.
CREATE INDEX idx_notifications_read_created ON notifications (is_read, created_at);
