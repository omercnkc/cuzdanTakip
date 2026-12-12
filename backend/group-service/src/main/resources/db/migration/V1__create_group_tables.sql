-- group_db ilk şema (PROJE_PLANI §7.3): gruplar, üyeler, davetler, ortak harcamalar, paylar, borç kapatmalar,
-- processed_events. Zaman damgaları UTC (DATETIME(6)); enum'lar VARCHAR + CHECK; para DECIMAL(15,2).
-- Kullanıcı kimlikleri (owner_id, user_id, ...) auth_db'deki kullanıcıyı gösterir: veritabanları ayrı, FK yok.
-- Grup içi ilişkiler aynı veritabanında olduğu için FK'lidir.
-- Bakiye tabloda saklanmaz: harcama, pay ve onaylı ödemelerden hesaplanır (5.9).

-- MySQL 8'de GROUPS ayrılmış kelime: tablo adı expense_groups
CREATE TABLE expense_groups (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    name        VARCHAR(100) NOT NULL,
    description VARCHAR(255) NULL,
    -- Kolay erişim için kopya; asıl kaynak group_members'taki OWNER satırı (devirde ikisi aynı işlemde değişir)
    owner_id    BIGINT       NOT NULL,
    currency    CHAR(3)      NOT NULL DEFAULT 'TRY',
    -- Kod ile katılma: 8 karakter, karışan harfler yok (0/O, 1/I). Yenilenince eski kod geçersiz olur
    invite_code CHAR(8)      NOT NULL,
    status      VARCHAR(10)  NOT NULL DEFAULT 'ACTIVE',
    -- İyimser kilit: aynı anda arşivleme / sahiplik devri / düzenleme birbirini ezmesin
    version     BIGINT       NOT NULL DEFAULT 0,
    created_at  DATETIME(6)  NOT NULL,
    updated_at  DATETIME(6)  NOT NULL,

    CONSTRAINT pk_expense_groups PRIMARY KEY (id),
    CONSTRAINT uk_expense_groups_invite_code UNIQUE (invite_code),
    CONSTRAINT ck_expense_groups_status CHECK (status IN ('ACTIVE', 'ARCHIVED')),
    -- utf8mb4_turkish_ci büyük/küçük harf duyarsız: REGEXP_LIKE'ta 'c' bayrağı harf duyarlı karşılaştırma yapar
    CONSTRAINT ck_expense_groups_invite_code CHECK (REGEXP_LIKE(invite_code, '^[A-HJ-NP-Z2-9]{8}$', 'c')),
    INDEX idx_expense_groups_owner (owner_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_turkish_ci;

CREATE TABLE group_members (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    group_id     BIGINT       NOT NULL,
    user_id      BIGINT       NOT NULL,
    role         VARCHAR(10)  NOT NULL DEFAULT 'MEMBER',
    -- Ad ve e-posta kopyası: her listede auth-service'e gitmemek için (user.updated olayıyla güncellenir, A2)
    display_name VARCHAR(100) NOT NULL,
    email        VARCHAR(255) NOT NULL,
    -- LEFT: ayrıldı / çıkarıldı (geçmiş harcamalarda adı görünmeye devam eder); USER_PASSIVE: hesap kapatıldı
    status       VARCHAR(15)  NOT NULL DEFAULT 'ACTIVE',
    joined_at    DATETIME(6)  NOT NULL,
    -- Grupta en fazla bir aktif OWNER. MySQL'de koşullu (partial) unique index yok; koşul dışındaki satırlarda
    -- NULL olan bir üretilmiş kolon kullanılır: unique index birden fazla NULL'a izin verir.
    active_owner_group_id BIGINT AS (CASE WHEN role = 'OWNER' AND status = 'ACTIVE' THEN group_id END) STORED,
    created_at   DATETIME(6)  NOT NULL,
    updated_at   DATETIME(6)  NOT NULL,

    CONSTRAINT pk_group_members PRIMARY KEY (id),
    CONSTRAINT fk_group_members_group FOREIGN KEY (group_id) REFERENCES expense_groups (id),
    -- Ayrılıp yeniden katılan aynı satırı yeniden etkinleştirir: geçmiş harcamalar tek kimlikte kalır
    CONSTRAINT uk_group_members_group_user UNIQUE (group_id, user_id),
    CONSTRAINT uk_group_members_active_owner UNIQUE (active_owner_group_id),
    CONSTRAINT ck_group_members_role CHECK (role IN ('OWNER', 'MEMBER')),
    CONSTRAINT ck_group_members_status CHECK (status IN ('ACTIVE', 'LEFT', 'USER_PASSIVE')),
    -- "Gruplarım" ve özet: kullanıcının üyelikleri
    INDEX idx_group_members_user_status (user_id, status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_turkish_ci;

CREATE TABLE group_invitations (
    id              BIGINT       NOT NULL AUTO_INCREMENT,
    group_id        BIGINT       NOT NULL,
    inviter_id      BIGINT       NOT NULL,
    invitee_email   VARCHAR(255) NOT NULL,
    -- Kayıtlı değilse NULL; kullanıcı kayıt olunca e-postadan eşleşir (5.5)
    invitee_user_id BIGINT       NULL,
    -- CANCELLED: OWNER geri çekti (planda DELETE ucu; geçmiş kalsın diye satır silinmez)
    status          VARCHAR(10)  NOT NULL DEFAULT 'PENDING',
    expires_at      DATETIME(6)  NOT NULL,
    -- Kabul / ret / iptal / süre dolma anı
    responded_at    DATETIME(6)  NULL,
    -- Aynı gruba aynı e-postaya en fazla bir bekleyen davet (yanıtlanmış davetler serbest)
    pending_email   VARCHAR(255) AS (CASE WHEN status = 'PENDING' THEN invitee_email END) STORED,
    created_at      DATETIME(6)  NOT NULL,
    updated_at      DATETIME(6)  NOT NULL,

    CONSTRAINT pk_group_invitations PRIMARY KEY (id),
    CONSTRAINT fk_group_invitations_group FOREIGN KEY (group_id) REFERENCES expense_groups (id),
    CONSTRAINT uk_group_invitations_pending UNIQUE (group_id, pending_email),
    CONSTRAINT ck_group_invitations_status CHECK (status IN ('PENDING', 'ACCEPTED', 'REJECTED', 'EXPIRED', 'CANCELLED')),
    CONSTRAINT ck_group_invitations_expiry CHECK (expires_at > created_at),
    -- Bekleyen davette yanıt anı yok, yanıtlanmışta var
    CONSTRAINT ck_group_invitations_responded CHECK ((status = 'PENDING') = (responded_at IS NULL)),
    -- "Davetlerim" (kayıt anında e-postadan eşleştirme dahil)
    INDEX idx_group_invitations_email_status (invitee_email, status),
    INDEX idx_group_invitations_user_status (invitee_user_id, status),
    -- InvitationExpiryJob: süresi dolmuş bekleyenler
    INDEX idx_group_invitations_status_expires (status, expires_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_turkish_ci;

CREATE TABLE group_expenses (
    id              BIGINT        NOT NULL AUTO_INCREMENT,
    group_id        BIGINT        NOT NULL,
    paid_by_user_id BIGINT        NOT NULL,
    amount          DECIMAL(15,2) NOT NULL,
    currency        CHAR(3)       NOT NULL DEFAULT 'TRY',
    description     VARCHAR(255)  NOT NULL,
    category        VARCHAR(10)   NOT NULL DEFAULT 'OTHER',
    expense_date    DATE          NOT NULL,
    split_type      VARCHAR(10)   NOT NULL,
    -- Düzenleme yetkisi: ekleyen ya da OWNER (5.8)
    created_by      BIGINT        NOT NULL,
    -- Soft delete: bakiyeden düşer, kişisel gider kayıtları olayla silinir (group.expense.deleted)
    deleted_at      DATETIME(6)   NULL,
    version         BIGINT        NOT NULL DEFAULT 0,
    created_at      DATETIME(6)   NOT NULL,
    updated_at      DATETIME(6)   NOT NULL,

    CONSTRAINT pk_group_expenses PRIMARY KEY (id),
    CONSTRAINT fk_group_expenses_group FOREIGN KEY (group_id) REFERENCES expense_groups (id),
    CONSTRAINT ck_group_expenses_amount CHECK (amount > 0),
    CONSTRAINT ck_group_expenses_category CHECK (category IN ('FOOD', 'RENT', 'TRAVEL', 'BILLS', 'SHOPPING', 'OTHER')),
    CONSTRAINT ck_group_expenses_split_type CHECK (split_type IN ('EQUAL', 'EXACT', 'PERCENTAGE')),
    -- Liste (tarihe göre) ve bakiye / rapor toplamları
    INDEX idx_group_expenses_group_date (group_id, expense_date),
    INDEX idx_group_expenses_group_payer (group_id, paid_by_user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_turkish_ci;

-- Kişi başı paylar. Payların toplamı = harcama tutarı kuralı servis katmanında (SplitCalculator, 5.7):
-- satırlar arası toplam CHECK ile yazılamaz.
CREATE TABLE expense_shares (
    id               BIGINT        NOT NULL AUTO_INCREMENT,
    group_expense_id BIGINT        NOT NULL,
    user_id          BIGINT        NOT NULL,
    -- 0 olabilir: 0,02 ₺ üç kişiye eşit bölününce 0,01 + 0,01 + 0,00
    share_amount     DECIMAL(15,2) NOT NULL,
    -- Yalnızca PERCENTAGE bölüştürmede dolu (ör. 33,33)
    share_percent    DECIMAL(5,2)  NULL,
    created_at       DATETIME(6)   NOT NULL,
    updated_at       DATETIME(6)   NOT NULL,

    CONSTRAINT pk_expense_shares PRIMARY KEY (id),
    -- Harcama düzenlenince paylar silinip yeniden yazılır; fiziksel silmede paylar da gider
    CONSTRAINT fk_expense_shares_expense FOREIGN KEY (group_expense_id) REFERENCES group_expenses (id) ON DELETE CASCADE,
    CONSTRAINT uk_expense_shares_expense_user UNIQUE (group_expense_id, user_id),
    CONSTRAINT ck_expense_shares_amount CHECK (share_amount >= 0),
    CONSTRAINT ck_expense_shares_percent CHECK (share_percent IS NULL OR share_percent BETWEEN 0 AND 100),
    -- Kullanıcının tüm gruplardaki payları (özet, hesap kapatma kontrolü)
    INDEX idx_expense_shares_user (user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_turkish_ci;

-- Borç kapatma: borçlu "ödedim" der (PENDING), alacaklı onaylar ya da reddeder.
-- Bakiyeye yalnızca CONFIRMED olanlar etki eder.
CREATE TABLE settlements (
    id           BIGINT        NOT NULL AUTO_INCREMENT,
    group_id     BIGINT        NOT NULL,
    from_user_id BIGINT        NOT NULL,
    to_user_id   BIGINT        NOT NULL,
    amount       DECIMAL(15,2) NOT NULL,
    note         VARCHAR(255)  NULL,
    status       VARCHAR(10)   NOT NULL DEFAULT 'PENDING',
    confirmed_at DATETIME(6)   NULL,
    -- Onay ve ret aynı anda gelirse ikincisi çakışma alır
    version      BIGINT        NOT NULL DEFAULT 0,
    created_at   DATETIME(6)   NOT NULL,
    updated_at   DATETIME(6)   NOT NULL,

    CONSTRAINT pk_settlements PRIMARY KEY (id),
    CONSTRAINT fk_settlements_group FOREIGN KEY (group_id) REFERENCES expense_groups (id),
    CONSTRAINT ck_settlements_amount CHECK (amount > 0),
    CONSTRAINT ck_settlements_parties CHECK (from_user_id <> to_user_id),
    CONSTRAINT ck_settlements_status CHECK (status IN ('PENDING', 'CONFIRMED', 'REJECTED')),
    -- Onay anı yalnızca onaylananda
    CONSTRAINT ck_settlements_confirmed_at CHECK ((status = 'CONFIRMED') = (confirmed_at IS NOT NULL)),
    -- Grup ödeme geçmişi (?status=) ve bakiye hesabı (CONFIRMED)
    INDEX idx_settlements_group_status (group_id, status),
    -- Alacaklının onay bekleyenleri
    INDEX idx_settlements_to_status (to_user_id, status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_turkish_ci;

-- RabbitMQ tüketicilerinde idempotency (Faz 6; budget-service ile aynı yapı)
CREATE TABLE processed_events (
    event_id     VARCHAR(36) NOT NULL,
    processed_at DATETIME(6) NOT NULL,

    CONSTRAINT pk_processed_events PRIMARY KEY (event_id),
    INDEX idx_processed_events_processed_at (processed_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_turkish_ci;
