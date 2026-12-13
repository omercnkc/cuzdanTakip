-- notification_db ilk şema (PROJE_PLANI §7.4): bildirimler, bildirim tercihleri, processed_events.
-- Zaman damgaları UTC (DATETIME(6)); enum'lar VARCHAR + CHECK. Kullanıcı kimlikleri auth_db'deki kullanıcıyı
-- gösterir: veritabanları ayrı, FK yok. Bildirimler RabbitMQ olaylarından üretilir (6.6), API 6.8'de.

CREATE TABLE notifications (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    user_id    BIGINT       NOT NULL,
    -- GROUP_MEMBER plana eklendi: katılma/ayrılma bildirimleri davet (GROUP_INVITE) ya da harcama değil
    type       VARCHAR(20)  NOT NULL,
    title      VARCHAR(150) NOT NULL,
    message    VARCHAR(500) NOT NULL,
    -- Tıklanınca gidilecek kayıt (ör. GROUP / 12): ikisi birlikte dolu ya da birlikte boş
    ref_type   VARCHAR(30)  NULL,
    ref_id     BIGINT       NULL,
    is_read    BOOLEAN      NOT NULL DEFAULT FALSE,
    read_at    DATETIME(6)  NULL,
    created_at DATETIME(6)  NOT NULL,

    CONSTRAINT pk_notifications PRIMARY KEY (id),
    CONSTRAINT ck_notifications_type CHECK (type IN ('BUDGET_ALERT', 'SUBSCRIPTION', 'BILL', 'GROUP_EXPENSE',
        'GROUP_INVITE', 'GROUP_MEMBER', 'SETTLEMENT', 'DEBT_REMINDER', 'MONTHLY_SUMMARY', 'SYSTEM')),
    CONSTRAINT ck_notifications_ref CHECK ((ref_type IS NULL) = (ref_id IS NULL)),
    -- Okunmuş bildirimin okunma zamanı vardır, okunmamışın yoktur
    CONSTRAINT ck_notifications_read CHECK (is_read = (read_at IS NOT NULL)),
    -- Liste (kullanıcının son bildirimleri) ve okunmamış sayısı bu index'le okunur
    INDEX idx_notifications_user_read_created (user_id, is_read, created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_turkish_ci;

-- Satır user.registered ile varsayılanlarla açılır; satırı olmayan kullanıcı (bu servisten önce kayıt olmuş)
-- varsayılan tercihlerle değerlendirilir. deactivated_at: hesap kapatıldı (user.deactivated), bildirim üretilmez.
CREATE TABLE notification_preferences (
    user_id                BIGINT      NOT NULL,
    email_enabled          BOOLEAN     NOT NULL DEFAULT TRUE,
    budget_alerts          BOOLEAN     NOT NULL DEFAULT TRUE,
    subscription_reminders BOOLEAN     NOT NULL DEFAULT TRUE,
    bill_reminders         BOOLEAN     NOT NULL DEFAULT TRUE,
    group_updates          BOOLEAN     NOT NULL DEFAULT TRUE,
    debt_reminders         BOOLEAN     NOT NULL DEFAULT TRUE,
    deactivated_at         DATETIME(6) NULL,
    created_at             DATETIME(6) NOT NULL,
    updated_at             DATETIME(6) NOT NULL,

    CONSTRAINT pk_notification_preferences PRIMARY KEY (user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_turkish_ci;

-- Idempotency (6.1): aynı eventId ikinci kez gelirse iş tekrar yapılmaz
CREATE TABLE processed_events (
    event_id     VARCHAR(36) NOT NULL,
    processed_at DATETIME(6) NOT NULL,

    CONSTRAINT pk_processed_events PRIMARY KEY (event_id),
    INDEX idx_processed_events_processed_at (processed_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_turkish_ci;
