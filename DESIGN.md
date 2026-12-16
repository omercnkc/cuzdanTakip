---
name: Cüzdan Takip
description: Kişisel bütçe ve ortak harcama takibi; lacivert cüzdan kabuğu görsel dünyası
colors:
  primary: "#4f46e5"
  income: "#16a34a"
  income-text: "#15803d"
  expense: "#dc2626"
  warning: "#d97706"
  warning-text: "#b45309"
  ground: "#eef1f7"
  surface: "#ffffff"
  border: "#dfe4ee"
  ink: "#18213a"
  ink-heading: "#111a33"
  ink-muted: "#5b6479"
  shell: "#0c1a2e"
  shell-deep: "#08121f"
  shell-text: "#c3cddc"
  wallet-chip: "#e3c77d"
typography:
  page-title:
    fontFamily: "Geist Variable, system-ui, Segoe UI, sans-serif"
    fontSize: "1.5rem"
    fontWeight: 700
    lineHeight: 1.2
    letterSpacing: "-0.025em"
  panel-title:
    fontFamily: "Geist Variable, system-ui, Segoe UI, sans-serif"
    fontSize: "1rem"
    fontWeight: 650
    lineHeight: 1.2
    letterSpacing: "-0.01em"
  body:
    fontFamily: "Geist Variable, system-ui, Segoe UI, sans-serif"
    fontSize: "1rem"
    fontWeight: 400
    lineHeight: 1.5
  label-caps:
    fontFamily: "Geist Variable, system-ui, Segoe UI, sans-serif"
    fontSize: "0.75rem"
    fontWeight: 600
    letterSpacing: "0.05em"
rounded:
  sm: "8px"
  md: "10px"
  lg: "16px"
  xl: "20px"
  pill: "999px"
spacing:
  xs: "4px"
  sm: "8px"
  md: "16px"
  lg: "24px"
  xl: "28px"
components:
  button-primary:
    backgroundColor: "{colors.primary}"
    textColor: "{colors.surface}"
    rounded: "{rounded.md}"
    padding: "6px 15px"
  button-light:
    backgroundColor: "{colors.surface}"
    textColor: "{colors.ink}"
    rounded: "{rounded.md}"
  panel:
    backgroundColor: "{colors.surface}"
    rounded: "{rounded.lg}"
    padding: "18px 20px"
  nav-item-active:
    backgroundColor: "#f4f6fb"
    textColor: "{colors.ink-heading}"
    rounded: "{rounded.md}"
---

# Design System: Cüzdan Takip

## Overview

**Cüzdan kartları.** Uygulama bir deri cüzdan gibi kurulur: sol kabuk (sidebar) logonun koyu lacivertinde, sağ kenarına yakın ince altın kesik çizgi "dikiş"; içerik alanı saf beyaz değil hafif mavi-gri bir zemin, üzerinde beyaz paneller. Dashboard'daki dört özet kartı (gelir, gider, net, bütçe) beyaz zeminli kalır; her biri kendi anlam renginde hafif bir tint, nokta ızgarası, köşe motifi (yükselen/düşen çubuk, logodaki parçalı halka, gösterge) ve dolu renkli ikon kutusu taşır. 2026-12-16'da dolu renkli "banka kartı" sürümü denendi ve kullanıcı isteğiyle bu sürüme geri dönüldü.

Bu bir çalışma ekranıdır (Operate): düzen, menü ve kontroller Bootstrap'in bilinen kalıplarıdır. Dünya yalnızca dört şey verir: yazı tipi (Geist), renk (lacivert kabuk + tintli zemin + kart renkleri), yoğunluk ve tek imza (cepten çekilmiş kart: aktif menü öğesi). Kart dili aktif menü öğesinde kalır; tablolar, formlar, modallar sade kalır.

Açık tema tek temadır. Gelir yeşil, gider kırmızı sabit anlam renkleridir.

## Colors

### Primary
- **Indigo (`#4f46e5`)**: yalnızca eylem ve seçim: birincil düğme, odak halkası, aktif sekme çizgisi, bağlantı, aktif menü ikonu. Süs olarak kullanılmaz.

### Neutral
- **Tintli zemin (`#eef1f7`)**: sayfa zemini. **Yüzey (`#fff`)**: panel, tablo, form alanı, modal, açılır menü; Bootstrap'te hepsi açıkça beyaza bağlanır (`$card-bg`, `$table-bg`, `$input-bg`...), yoksa zemine karışır.
- **Kenarlık (`#dfe4ee`)**, **yazı (`#18213a`)**, **başlık (`#111a33`)**, **ikincil yazı (`#5b6479`, beyazda ~5.4:1)**.
- **Kabuk (`#0c1a2e` → `#08121f`)**: sidebar ve giriş ekranı zemini; kabuk yazısı `#c3cddc`.

### Çip altını
- `#e3c77d`: aktif menü öğesindeki küçük çip ve dikiş çizgisi. 

### Named Rules
**Yazı tonu kuralı.** `#16a34a` ve `#d97706` dolgu renkleridir (grafik, çubuk, rozet zemini); yazıda koyu tonları `#15803d` ve `#b45309` kullanılır (AA 4.5:1).
**Yön kuralı.** Net tutarda işaret (+/−) her zaman yazılır; renk tek başına anlam taşımaz.

## Typography

Tek aile: **Geist Variable** (`@fontsource-variable/geist`, kendi sunucumuzdan; Türkçe karakterler tam). Rakamlar `tabular-nums` ile hizalanır.

### Hierarchy
- **Sayfa başlığı** (dashboard dönem başlığı, üst çubuk başlığı): 1.25–1.5rem, 650–700, −0.02/−0.025em.
- **Panel başlığı**: 1rem, 650, −0.01em.
- **Gövde**: 1rem, 400, 1.5.
- **Tablo başlığı ve kart etiketi**: 0.75rem, 600, büyük harf, +0.05/+0.08em aralık, ikincil renk.
- **Özet kartı tutarı**: Bootstrap `fs-4` (1.5rem), 600.

## Layout

Sidebar 252px sabit (992px altında kayan çekmece), üst çubuk 64px yapışkan ve yarı saydam. İçerik en fazla 1440px, dolgu 28/24px (telefonda 20/16px). Bootstrap ızgarası `g-3`; bölümler arası 24px (`mb-4`). Özet kartları xl'de dörtlü, sm–lg'de ikili, telefonda tekli.

## Elevation & Depth

Gölgeler her zaman ofsetli ve yumuşak, iki katman (temas + ortam): `sm` panel, `md` hover, `lg` modal/açılır menü/giriş kartı. Özet kartı hover'da 1px yükselir ve kendi renginde yumuşak gölge alır. Aktif menü öğesi 4px sağa kayar ve koyu zemine gölge düşürür.

## Shapes

Köşe yarıçapları: 8px (küçük düğme, açılır menü öğesi), 10px (düğme, alan, menü öğesi), 16px (panel), 20px (modal, giriş kartı), tam yuvarlak (rozet, ilerleme çubuğu, kullanıcı düğmesi, zil).

## Components

### Buttons
Bootstrap düğmeleri, ağırlık 500; birincil düğmede ince gölge + iç parlak kenar; basınca 1px aşağı. `btn-light` beyaz zemin + kenarlık. Hızlı aralık düğmeleri (Bu ay...) beyaz zeminli `btn-outline-secondary`.

### Cards / Containers
Beyaz panel, 16px köşe, ince soğuk kenarlık, `sm` gölge; başlık şeridi renksiz, ince çizgiyle ayrılır. Panel içinde panel yok.

### Inputs / Fields
Beyaz, kenarlık `#d3d9e5`, hover'da koyulaşır; odakta indigo kenar + %20 indigo halka. İmleç ve onay kutuları indigo (`caret-color`, `accent-color`).

### Navigation
Sidebar bölüm başlıkları küçük büyük harf. Aktif öğe "cepten çekilmiş kart": açık zemin, koyu yazı, indigo ikon, sağda küçük altın çip. Yönetim modunda aktif kart açık turuncu. Sekmeler kutusuz: aktif sekmenin altında 2px indigo çizgi.

### Özet kartları (dashboard)
`.card.kpi` + `kpi-income | kpi-expense | kpi-net | kpi-budget`. `kpi-theme($color, $motif)` mixin'i rengi ve köşe motifini verir: sağ üstten renkli radial tint, sağdan sola kaybolan nokta ızgarası (`::before`), maske ile boyanan SVG motif (`::after`), dolu geçişli ikon kutusu. Tutar alanı neredeyse beyaz kalır (AA kontrast).

## Do's and Don'ts

### Do:
- **Do** yeni özet tutarlarını `.kpi` + `kpi-theme` kalıbıyla göster.
- **Do** her yeni yüzeyi (panel, tablo, modal) açıkça beyaza bağla.
- **Do** gelir/gider yönünü renk + işaret + ikonla birlikte ver.

### Don't:
- **Don't** özet kartlarını dolu renkli zemine çevirme (denendi, beğenilmedi).
- **Don't** indigo'yu süs olarak kullanma; yalnızca eylem ve seçim.
- **Don't** saf beyaz sayfa zeminine dönme; zemin tintli, yüzeyler beyaz.
- **Don't** 1px'ten kalın renkli sol/sağ kenarlık, gradyan yazı veya sıfır bulanıklıklı ofset gölge kullanma.
