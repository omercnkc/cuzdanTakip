-- budget_db ilk şema (PROJE_PLANI §7.2): categories, transactions, processed_events
-- Zaman damgaları UTC (DATETIME(6)); enum'lar VARCHAR + CHECK.
-- user_id'ler auth_db'deki kullanıcıyı gösterir; veritabanları ayrı olduğu için FK yoktur.

CREATE TABLE categories (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    -- NULL = sistem kategorisi (admin yönetir), dolu = kullanıcının kendi kategorisi
    user_id    BIGINT      NULL,
    -- Kodun ada bağlı kalmadan bulması gereken sistem kategorileri için sabit anahtar
    -- (örn. GROUP_EXPENSE). Admin adı değiştirse bile kod aynı kalır. Kullanıcı kategorilerinde NULL.
    code       VARCHAR(50) NULL,
    name       VARCHAR(50) NOT NULL,
    type       VARCHAR(10) NOT NULL,
    icon       VARCHAR(50) NOT NULL DEFAULT 'bi-tag',
    color      CHAR(7)     NOT NULL DEFAULT '#6c757d',
    -- Kullanılan kategori silinmek istenirse fiziksel olarak silinmez, pasifleştirilir
    active     BOOLEAN     NOT NULL DEFAULT TRUE,
    -- MySQL unique index'te birden fazla NULL'a izin verir; UK(user_id, name, type) sistem
    -- kategorilerinde (user_id NULL) tekrarı engelleyemezdi. Sistem kategorileri 0 sahibine yazılır.
    owner_id   BIGINT AS (COALESCE(user_id, 0)) STORED,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,

    CONSTRAINT pk_categories PRIMARY KEY (id),
    CONSTRAINT uk_categories_owner_name_type UNIQUE (owner_id, name, type),
    CONSTRAINT uk_categories_code UNIQUE (code),
    CONSTRAINT ck_categories_type CHECK (type IN ('INCOME', 'EXPENSE')),
    CONSTRAINT ck_categories_color CHECK (color REGEXP '^#[0-9A-Fa-f]{6}$'),
    CONSTRAINT ck_categories_code_system CHECK (code IS NULL OR user_id IS NULL),
    -- "Sistem + benim kategorilerim" listesi: user_id IN (NULL, ?) AND type = ?
    INDEX idx_categories_user_type (user_id, type)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_turkish_ci;

CREATE TABLE transactions (
    id               BIGINT        NOT NULL AUTO_INCREMENT,
    user_id          BIGINT        NOT NULL,
    category_id      BIGINT        NOT NULL,
    -- Kategori tipiyle uyumu servis katmanında kontrol edilir (tablolar arası CHECK yazılamaz)
    type             VARCHAR(10)   NOT NULL,
    amount           DECIMAL(15,2) NOT NULL,
    currency         CHAR(3)       NOT NULL DEFAULT 'TRY',
    description      VARCHAR(255)  NULL,
    transaction_date DATE          NOT NULL,
    payment_method   VARCHAR(20)   NULL,
    -- Kaydın nereden geldiği; MANUAL dışındakiler kullanıcı tarafından düzenlenemez
    source           VARCHAR(20)   NOT NULL DEFAULT 'MANUAL',
    -- İlgili abonelik / fatura / grup harcaması id'si (MANUAL'da NULL)
    source_ref_id    BIGINT        NULL,
    -- Soft delete: NULL = aktif kayıt
    deleted_at       DATETIME(6)   NULL,
    created_at       DATETIME(6)   NOT NULL,
    updated_at       DATETIME(6)   NOT NULL,

    CONSTRAINT pk_transactions PRIMARY KEY (id),
    CONSTRAINT fk_transactions_category FOREIGN KEY (category_id) REFERENCES categories (id),
    CONSTRAINT ck_transactions_type CHECK (type IN ('INCOME', 'EXPENSE')),
    CONSTRAINT ck_transactions_amount CHECK (amount > 0),
    CONSTRAINT ck_transactions_payment_method CHECK (payment_method IN ('CASH', 'CARD', 'TRANSFER')),
    CONSTRAINT ck_transactions_source CHECK (source IN ('MANUAL', 'SUBSCRIPTION', 'BILL', 'GROUP')),
    CONSTRAINT ck_transactions_source_ref CHECK (
        (source = 'MANUAL' AND source_ref_id IS NULL) OR (source <> 'MANUAL' AND source_ref_id IS NOT NULL)
    ),
    INDEX idx_transactions_user_date (user_id, transaction_date),
    INDEX idx_transactions_user_type_category (user_id, type, category_id),
    INDEX idx_transactions_source_ref (source, source_ref_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_turkish_ci;

-- RabbitMQ tüketicilerinde idempotency (§11.3): eventId burada varsa mesaj atlanır
CREATE TABLE processed_events (
    event_id     VARCHAR(36) NOT NULL,
    processed_at DATETIME(6) NOT NULL,

    CONSTRAINT pk_processed_events PRIMARY KEY (event_id),
    INDEX idx_processed_events_processed_at (processed_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_turkish_ci;
