-- Aylık özet job'u (4.4) bir aydaki tüm kullanıcıların işlemlerini toplar: kullanıcı koşulu yok, yalnızca tarih.
-- Mevcut indeksler user_id ile başladığı için bu sorgu tüm tabloyu tarıyordu. 4.5 ölçümü (50.000 işlem, ayda
-- ~2.000): tam tarama 117 ms → tarih aralığı taraması 8 ms. Tablo büyüdükçe fark büyür (tarama tüm tabloya,
-- aralık yalnızca o aya orantılı). Yazmaya maliyeti tek bir DATE sütunluk indeks.
CREATE INDEX idx_transactions_date ON transactions (transaction_date);
