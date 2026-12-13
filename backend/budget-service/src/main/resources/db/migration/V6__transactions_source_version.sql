-- Faz 6.4: grup harcaması yansıtması (source = GROUP). group-service her harcama olayında harcamanın @Version
-- değerini gönderir; budget-service bunu yansıyan satırlarda saklar ve kendisinden eski (ya da aynı) sürümlü bir
-- olayı uygulamaz. Böylece sırası bozulan ya da DLQ'dan geri gönderilen eski bir olay yeni hali ezemez.
-- Harcama silinince satırlara en büyük değer yazılır: silmeden sonra gelen eski bir güncelleme kaydı geri getiremez.
-- Diğer kaynaklarda (MANUAL, BILL, SUBSCRIPTION) NULL.
ALTER TABLE transactions
    ADD COLUMN source_version BIGINT NULL AFTER source_ref_id;
