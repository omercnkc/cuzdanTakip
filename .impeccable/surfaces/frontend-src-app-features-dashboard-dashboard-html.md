---
version: 1
slug: "frontend-src-app-features-dashboard-dashboard-html"
primary_target: "frontend/src/app/features/dashboard/dashboard.html"
related_targets: ["frontend/src/styles.scss"]
---

# Surface brief: Cüzdan Takip uygulama kabuğu + dashboard (tüm app ekranları)

Mode: operate. Audience: bireysel kullanıcı + staj demosu. Constraints: Bootstrap 5 kalır, sayfa düzeni/akış aynı, yalnızca açık tema, logo/isim ve gelir yeşil / gider kırmızı sabit.

## Direction contract

FORM: Cüzdan kartları (seed:ef0d107b23fd6987, assigned).

THESIS: Ayın parası cüzdandaki kartlar gibi elde tutulur: özet tutarlar dolu renkli plastik kartlar olarak okunur. Reddedilen kategori varsayılanı: beyaz zeminde aynı görünen ikon+etiket+sayı kutuları.

OWN-WORLD: Lacivert deri cüzdan kabuğu (sidebar, logo lacivertinden), mavi-gri tintli zemin, beyaz yüzeyler ince soğuk kenarlıkla. Kart renkleri: zümrüt (gelir), mercan-kırmızı (gider), mürekkep lacivert (net), kehribar (bütçe). Rakamlar tabular, kart numarası ritminde. Indigo yalnızca eylem ve seçim için (orienteering mor rotasından ödünç disiplin).

STORY: Kullanıcı ilk bakışta ayın netini, gelir/gideri ve bütçe durumunu kartlardan; ardından grup borç/alacağını görür; her ekle düğmesi bir tık uzakta.

FIRST VIEWPORT: Lacivert rail (aktif öğe cebinden çıkmış açık kart), üst çubuk, ay seçici + Gelir/Gider ekle, dört cüzdan kartı, altında ortak harcama ve grafikler beyaz panellerde.

SIGNATURE: Dashboard özet kartları cüzdan kartı: dolu renk, çip, köşe yönü ikonu, alt satırda kart-numarası düzeninde etiket; hover'da kart cebinden 4px yükselir. Aynı kart dili sidebar aktif öğesinde ve kimlik doğrulama ekranında tekrar eder.

RISK: Oyuncaklaşma. Kart dili yalnızca özet kartlarında, aktif menüde ve giriş ekranında; tablolar, formlar, modallar sade Bootstrap kalır.

Raises: Saville kodlu renk şeridinden "her kategori her ekranda aynı renk" disiplini; j-card'dan sağa hizalı tabular tutar sütunları.
