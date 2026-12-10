-- Sistem kategorileri (user_id NULL). İkonlar bootstrap-icons sınıf adlarıdır.
-- code: uygulama kodunun ada bağlı kalmadan bulması gereken kategoriler için sabit anahtar.

INSERT INTO categories (user_id, code, name, type, icon, color, active, created_at, updated_at) VALUES
    (NULL, 'SALARY',        'Maaş',           'INCOME',  'bi-cash-stack',      '#16a34a', TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (NULL, 'EXTRA_INCOME',  'Ek Gelir',       'INCOME',  'bi-plus-circle',     '#22c55e', TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (NULL, 'OTHER_INCOME',  'Diğer',          'INCOME',  'bi-three-dots',      '#64748b', TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),

    (NULL, 'GROCERY',       'Market',         'EXPENSE', 'bi-cart',            '#f97316', TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (NULL, 'BILL',          'Fatura',         'EXPENSE', 'bi-receipt',         '#eab308', TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (NULL, 'RENT',          'Kira',           'EXPENSE', 'bi-house',           '#8b5cf6', TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (NULL, 'TRANSPORT',     'Ulaşım',         'EXPENSE', 'bi-bus-front',       '#0ea5e9', TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (NULL, 'ENTERTAINMENT', 'Eğlence',        'EXPENSE', 'bi-controller',      '#ec4899', TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (NULL, 'SUBSCRIPTION',  'Abonelik',       'EXPENSE', 'bi-arrow-repeat',    '#6366f1', TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (NULL, 'HEALTH',        'Sağlık',         'EXPENSE', 'bi-heart-pulse',     '#ef4444', TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (NULL, 'GROUP_EXPENSE', 'Grup Harcaması', 'EXPENSE', 'bi-people',          '#14b8a6', TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (NULL, 'OTHER_EXPENSE', 'Diğer',          'EXPENSE', 'bi-three-dots',      '#64748b', TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6));
