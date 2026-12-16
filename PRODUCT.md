# Product

<!-- impeccable:product-schema 1 -->

## Platform

web

## Users
Bireysel kullanıcılar: gün içinde birkaç saniyede gelir/gider girer, ay sonunda özete ve bütçelerine bakar; arkadaş/ev arkadaşı gruplarıyla ortak harcama bölüştürür ve borç kapatır. İkincil kitle: staj değerlendirmesi (Kafein) — uygulama `dev` profilindeki demo verisiyle (`ayse@demo.local`) sunulur, bu yüzden gerçek kullanıma uygun olmalı ama demoda da göz doldurmalı.

## Product Purpose
Kişisel bütçe (gelir, gider, fatura, abonelik, bütçe limiti, rapor) ve grup içi ortak harcama takibini tek uygulamada birleştirmek. Başarı: kullanıcı ayın durumunu ve kime ne borcu olduğunu tek bakışta anlar.

## Positioning
Kişisel bütçe ile ortak harcama aynı hesapta birleşir: gruptaki payın kişisel giderlerine otomatik eklenir, dashboard hem aylık net durumu hem grup bakiyesini gösterir.

## Operating Context
Masaüstü ve mobil tarayıcı (390 px dahil). Mikroservis backend, API gateway üzerinden; Angular 22 + Bootstrap 5 frontend, ApexCharts grafikleri, nginx ile servis edilir. Admin paneli ayrı bir mod (turuncu vurgulu) olarak aynı arayüzde.

## Capabilities and Constraints
- Bootstrap 5 kalır; yeni UI kütüphanesi eklenmez. Görünüm SCSS teması ve şablon sınıflarıyla değişir.
- Sayfa düzeni, menü yapısı, sayfa sırası ve işlevler korunur.
- Yalnızca açık tema (koyu tema istenmedi).
- Arayüz dili Türkçe; para birimi TRY, `Intl` biçimlendirme.

## Brand Commitments
- Ad: "Cüzdan Takip"; logo `docs/brand/` ve `frontend/public/icons/` (koyu lacivert zemin üzerinde cüzdan, renkli halka) aynen kalır.
- Gelir yeşil, gider kırmızı (PROJE_PLANI §14.1) sabit anlam renkleri.

## Evidence on Hand
Demo verisi (dev profili) ve `docs/screenshots/` altındaki ekran görüntüleri. Gerçek kullanıcı yorumu, müşteri veya metrik yok; uydurulmaz.

## Product Principles
- Tek bakışta durum: önce ayın neti ve borç/alacak.
- Para hareketinin yönü renkten önce işaret ve metinle de okunur (erişilebilirlik).
- Hızlı giriş: gelir/gider ekleme her zaman bir tık uzakta.
- Ortak harcama kişisel bütçenin parçasıdır, ayrı bir uygulama değil.

## Accessibility & Inclusion
WCAG AA kontrast (Faz 8.7'de koyu yazı tonları bu yüzden eklendi), klavye odağı görünür, modallarda odak tuzağı, `prefers-reduced-motion` desteği.
