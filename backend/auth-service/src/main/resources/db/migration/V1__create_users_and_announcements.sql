-- auth_db ilk şema (PROJE_PLANI §7.1)
-- Zaman damgaları UTC (DATETIME(6)); enum'lar VARCHAR + CHECK.

CREATE TABLE users (
    id               BIGINT       NOT NULL AUTO_INCREMENT,
    -- Uygulama e-postayı küçük harfe çevirip (Locale.ROOT) saklar. utf8mb4_bin ile tekillik
    -- birebir karşılaştırılır; turkish_ci'deki I/ı eşleşmesi "ILKER" ile "ilker"i ayrı saymasın.
    email            VARCHAR(255) COLLATE utf8mb4_bin NOT NULL,
    password_hash    VARCHAR(100) NOT NULL,
    first_name       VARCHAR(50)  NOT NULL,
    last_name        VARCHAR(50)  NOT NULL,
    role             VARCHAR(20)  NOT NULL DEFAULT 'USER',
    status           VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    default_currency CHAR(3)      NOT NULL DEFAULT 'TRY',
    last_login_at    DATETIME(6)  NULL,
    created_at       DATETIME(6)  NOT NULL,
    updated_at       DATETIME(6)  NOT NULL,

    CONSTRAINT pk_users PRIMARY KEY (id),
    CONSTRAINT uk_users_email UNIQUE (email),
    CONSTRAINT ck_users_role CHECK (role IN ('USER', 'ADMIN')),
    CONSTRAINT ck_users_status CHECK (status IN ('ACTIVE', 'PASSIVE', 'BANNED')),
    INDEX idx_users_status (status),
    INDEX idx_users_created_at (created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_turkish_ci;

CREATE TABLE announcements (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    title      VARCHAR(150) NOT NULL,
    message    TEXT         NOT NULL,
    created_by BIGINT       NOT NULL,
    created_at DATETIME(6)  NOT NULL,
    updated_at DATETIME(6)  NOT NULL,

    CONSTRAINT pk_announcements PRIMARY KEY (id),
    -- Kullanıcılar fiziksel olarak silinmez (PASSIVE olur); duyuru geçmişi korunur
    CONSTRAINT fk_announcements_created_by FOREIGN KEY (created_by) REFERENCES users (id),
    INDEX idx_announcements_created_at (created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_turkish_ci;
