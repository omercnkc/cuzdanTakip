import { effect, EffectRef, Signal, untracked } from '@angular/core';

/**
 * source her değiştiğinde fn'i çağırır; ilk değeri (oluşturulduğu andaki durum) atlar. Sayaç tarzı tetikleyiciler
 * (ör. GroupDetailStore.version) için: "yeni bir tur oldu → kaynaklarını reload() et".
 *
 * Neden effect + reload(), tetikleyiciyi rxResource params'ına koymak değil: params değişince resource değerini
 * sıfırlar (hasValue() false olur), ekran iskelete döner ve her tazelemede yanıp söner. reload() ise eski değeri
 * yeni yanıt gelene kadar gösterir ('reloading'), hata durumundaki kaynağı da yeniden dener; zaten yüklenmekte
 * olan kaynakta hiçbir şey yapmaz (aynı veri iki kez istenmez).
 *
 * Injection context içinde (alan başlatıcı ya da constructor) çağrılmalı; sahibi yok olunca effect de durur.
 */
export function onChange<T>(source: Signal<T>, fn: (value: T) => void): EffectRef {
  let first = true;
  let previous: T;
  return effect(() => {
    const value = source();
    if (first) {
      first = false;
      previous = value;
      return;
    }
    if (Object.is(value, previous)) {
      return;
    }
    previous = value;
    // fn içinde okunan signal'ler bu effect'e bağımlılık olarak eklenmesin
    untracked(() => fn(value));
  });
}
