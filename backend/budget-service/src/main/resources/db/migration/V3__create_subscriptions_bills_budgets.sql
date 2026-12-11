-- Faz 3 tabloları (PROJE_PLANI §7.2): subscriptions, bills, budgets
-- Tutarlar DECIMAL(15,2) > 0, tarihler DATE, enum'lar VARCHAR + CHECK (V1 ile aynı kurallar).

-- Düzenli abonelikler. SubscriptionChargeJob (3.8) status=ACTIVE AND next_billing_date <= bugün olanları işler.
-- Ay sonu kuralı (3.2): sonraki tarih start_date'in gününe göre hesaplanır (31 Ocak → 28 Şubat → 31 Mart);
-- bu yüzden ayrı bir "çapa günü" kolonu yoktur.
CREATE TABLE subscriptions (
    id                   BIGINT        NOT NULL AUTO_INCREMENT,
    user_id              BIGINT        NOT NULL,
    category_id          BIGINT        NOT NULL,
    name                 VARCHAR(100)  NOT NULL,
    amount               DECIMAL(15,2) NOT NULL,
    currency             CHAR(3)       NOT NULL DEFAULT 'TRY',
    billing_cycle        VARCHAR(10)   NOT NULL,
    start_date           DATE          NOT NULL,
    next_billing_date    DATE          NOT NULL,
    -- NULL = süresiz; geçince job aboneliği CANCELLED yapar
    end_date             DATE          NULL,
    reminder_days_before INT           NOT NULL DEFAULT 3,
    -- false: yalnızca hatırlatma yapılır, gider kaydı oluşturulmaz
    auto_create_expense  BOOLEAN       NOT NULL DEFAULT TRUE,
    status               VARCHAR(10)   NOT NULL DEFAULT 'ACTIVE',
    -- İyimser kilit: job ücret keserken kullanıcı aynı anda durdurursa ikinci yazma reddedilir
    version              BIGINT        NOT NULL DEFAULT 0,
    created_at           DATETIME(6)   NOT NULL,
    updated_at           DATETIME(6)   NOT NULL,

    CONSTRAINT pk_subscriptions PRIMARY KEY (id),
    CONSTRAINT fk_subscriptions_category FOREIGN KEY (category_id) REFERENCES categories (id),
    CONSTRAINT ck_subscriptions_amount CHECK (amount > 0),
    CONSTRAINT ck_subscriptions_cycle CHECK (billing_cycle IN ('WEEKLY', 'MONTHLY', 'YEARLY')),
    CONSTRAINT ck_subscriptions_status CHECK (status IN ('ACTIVE', 'PAUSED', 'CANCELLED')),
    CONSTRAINT ck_subscriptions_reminder CHECK (reminder_days_before BETWEEN 0 AND 30),
    CONSTRAINT ck_subscriptions_next_after_start CHECK (next_billing_date >= start_date),
    CONSTRAINT ck_subscriptions_end_after_start CHECK (end_date IS NULL OR end_date >= start_date),
    -- Job sorgusu: tüm kullanıcılarda status = 'ACTIVE' AND next_billing_date <= ?
    INDEX idx_subscriptions_status_next (status, next_billing_date),
    -- Kullanıcının listesi: user_id = ? AND status = ?
    INDEX idx_subscriptions_user_status (user_id, status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_turkish_ci;

-- Vadeli faturalar. Ödenince gider kaydı oluşur (paid_transaction_id), MONTHLY ise sonraki ayın faturası açılır.
CREATE TABLE bills (
    id                  BIGINT        NOT NULL AUTO_INCREMENT,
    user_id             BIGINT        NOT NULL,
    category_id         BIGINT        NOT NULL,
    name                VARCHAR(100)  NOT NULL,
    amount              DECIMAL(15,2) NOT NULL,
    due_date            DATE          NOT NULL,
    status              VARCHAR(10)   NOT NULL DEFAULT 'PENDING',
    recurrence          VARCHAR(10)   NOT NULL DEFAULT 'NONE',
    paid_transaction_id BIGINT        NULL,
    paid_date           DATE          NULL,
    -- İyimser kilit: "Öde"ye iki kez basılırsa fatura iki kez ödenmez
    version             BIGINT        NOT NULL DEFAULT 0,
    created_at          DATETIME(6)   NOT NULL,
    updated_at          DATETIME(6)   NOT NULL,

    CONSTRAINT pk_bills PRIMARY KEY (id),
    CONSTRAINT fk_bills_category FOREIGN KEY (category_id) REFERENCES categories (id),
    CONSTRAINT fk_bills_paid_transaction FOREIGN KEY (paid_transaction_id) REFERENCES transactions (id),
    CONSTRAINT ck_bills_amount CHECK (amount > 0),
    CONSTRAINT ck_bills_status CHECK (status IN ('PENDING', 'PAID', 'OVERDUE')),
    CONSTRAINT ck_bills_recurrence CHECK (recurrence IN ('NONE', 'MONTHLY')),
    -- "Ödendi ama gider kaydı yok" ya da "bekliyor ama ödeme tarihi var" yazılamaz
    CONSTRAINT ck_bills_paid_consistency CHECK (
        (status = 'PAID' AND paid_date IS NOT NULL AND paid_transaction_id IS NOT NULL)
        OR (status <> 'PAID' AND paid_date IS NULL AND paid_transaction_id IS NULL)
    ),
    -- Kullanıcının ekranı: user_id = ? AND status = ? ORDER BY due_date
    INDEX idx_bills_user_status_due (user_id, status, due_date),
    -- BillOverdueJob / BillReminderJob: tüm kullanıcılarda status = 'PENDING' AND due_date ...
    INDEX idx_bills_status_due (status, due_date)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_turkish_ci;

-- Aylık bütçe limitleri. category_id NULL = o ayın toplam bütçesi.
CREATE TABLE budgets (
    id               BIGINT        NOT NULL AUTO_INCREMENT,
    user_id          BIGINT        NOT NULL,
    category_id      BIGINT        NULL,
    -- Ayın 1'i (2026-12-01 = Aralık 2026)
    period           DATE          NOT NULL,
    limit_amount     DECIMAL(15,2) NOT NULL,
    -- Bu yüzdeye ulaşınca uyarı (varsayılan %80); %100 her zaman ayrıca uyarılır
    alert_threshold  INT           NOT NULL DEFAULT 80,
    -- Son gönderilen uyarı yüzdesi (0 = henüz yok): aynı uyarının tekrar gitmesini engeller (3.6)
    last_alert_level INT           NOT NULL DEFAULT 0,
    -- MySQL unique index'te NULL'lar eşit sayılmaz; UK(user_id, category_id, period) aynı aya iki toplam
    -- bütçe eklenmesini engelleyemezdi. Toplam bütçe 0 anahtarına yazılır (categories.owner_id ile aynı yöntem).
    category_key     BIGINT AS (COALESCE(category_id, 0)) STORED,
    created_at       DATETIME(6)   NOT NULL,
    updated_at       DATETIME(6)   NOT NULL,

    CONSTRAINT pk_budgets PRIMARY KEY (id),
    CONSTRAINT fk_budgets_category FOREIGN KEY (category_id) REFERENCES categories (id),
    CONSTRAINT uk_budgets_user_category_period UNIQUE (user_id, category_key, period),
    CONSTRAINT ck_budgets_limit CHECK (limit_amount > 0),
    CONSTRAINT ck_budgets_period_first_day CHECK (DAYOFMONTH(period) = 1),
    CONSTRAINT ck_budgets_threshold CHECK (alert_threshold BETWEEN 1 AND 100),
    CONSTRAINT ck_budgets_alert_level CHECK (last_alert_level BETWEEN 0 AND 100),
    -- O ayın bütçeleri: user_id = ? AND period = ?
    INDEX idx_budgets_user_period (user_id, period)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_turkish_ci;

-- Job idempotency: aynı abonelik dönemi / fatura / grup harcaması için bir kullanıcıya ikinci gider yazılamaz.
-- Job kaçırılan dönemleri telafi ederken gideri o dönemin tarihiyle yazar; yarıda kalıp yeniden çalışırsa
-- tekrar eden satır DB'de reddedilir. MANUAL kayıtlarda source_ref_id NULL olduğu için kısıta takılmaz.
ALTER TABLE transactions
    ADD CONSTRAINT uk_transactions_source_ref_date UNIQUE (user_id, source, source_ref_id, transaction_date);
