-- Faz 3.4: faturalarda ay sonu çapası ve ödenen tutar.

-- due_day: kullanıcının seçtiği son ödeme günü (1–31). MONTHLY faturanın sonraki ayı bu güne göre açılır:
-- 31 Oca → 28 Şub → 31 Mar. Yalnızca due_date'ten +1 ay alınsaydı 28 Şub'dan sonra 28 Mar'a kayardı.
-- due_date her zaman min(due_day, ayın gün sayısı) olduğu için DAY(due_date) <= due_day.
ALTER TABLE bills
    ADD COLUMN due_day     INT           NULL AFTER due_date,
    -- Gerçekte ödenen tutar (fatura tutarından farklı olabilir; kısmi indirim, gecikme faizi). Gider kaydı
    -- sonradan düzenlenip silinse de faturanın ödendiği tutar burada kalır.
    ADD COLUMN paid_amount DECIMAL(15,2) NULL AFTER paid_date;

UPDATE bills SET due_day = DAY(due_date);

ALTER TABLE bills
    MODIFY due_day INT NOT NULL,
    ADD CONSTRAINT ck_bills_due_day CHECK (due_day BETWEEN 1 AND 31 AND DAY(due_date) <= due_day),
    ADD CONSTRAINT ck_bills_paid_amount CHECK (paid_amount IS NULL OR paid_amount > 0);

UPDATE bills SET paid_amount = amount WHERE status = 'PAID';

-- Ödendi tutarlılığı artık ödenen tutarı da kapsar
ALTER TABLE bills DROP CHECK ck_bills_paid_consistency;
ALTER TABLE bills ADD CONSTRAINT ck_bills_paid_consistency CHECK (
    (status = 'PAID' AND paid_date IS NOT NULL AND paid_transaction_id IS NOT NULL AND paid_amount IS NOT NULL)
    OR (status <> 'PAID' AND paid_date IS NULL AND paid_transaction_id IS NULL AND paid_amount IS NULL)
);
