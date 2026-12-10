import { computed, inject, Signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { HttpParams } from '@angular/common/http';
import { ActivatedRoute, ParamMap, Params, Router } from '@angular/router';

/**
 * Sayfalı liste ekranlarının durumu (filtreler + sayfa + sıralama) URL query param'larında tutulur
 * (plan §15): sayfa yenilenince ya da link paylaşılınca aynı liste açılır. Tek doğru kaynak URL'dir;
 * {@link ListQuery.state} ondan türetilir, değişiklikler router.navigate ile URL'ye yazılır.
 *
 * Kurallar (plan §15 "Frontend kuralları"):
 * - filtre değişince sayfa 0'a dönülür
 * - varsayılan değerler URL'ye yazılmaz (adres sade kalır)
 * - URL'deki bozuk değerler (page=abc, type=XYZ) sessizce yok sayılır; elle değiştirilmiş link 400'e yol açmaz
 *
 * Kullanım (bileşen içinde, injection context'te):
 *   readonly query = createListQuery({
 *     fields: { type: enumField(['INCOME', 'EXPENSE']), categoryIds: numberListField(), q: stringField() },
 *     sortable: ['transactionDate', 'amount'],
 *     defaultSort: { field: 'transactionDate', direction: 'desc' },
 *   });
 */

export type SortDirection = 'asc' | 'desc';

export interface Sort {
  field: string;
  direction: SortDirection;
}

/** Bir filtre alanının URL'deki metin ile değeri arasındaki dönüşümü. Geçersiz metin → null. */
export interface FieldCodec<T> {
  parse(raw: string): T | null;
  format(value: T): string;
}

export type FieldCodecs = Record<string, FieldCodec<unknown>>;

/** Alanların değer tipleri: hepsi isteğe bağlı, boş = null. */
export type FilterValues<C extends FieldCodecs> = {
  [K in keyof C]: C[K] extends FieldCodec<infer T> ? T | null : never;
};

export interface ListState<F> {
  filters: F;
  page: number;
  size: number;
  sort: Sort;
}

export interface ListQueryOptions<C extends FieldCodecs> {
  fields: C;
  /** Backend'in beyaz listesiyle aynı olmalı; dışındaki sort param'ı yok sayılır. */
  sortable: readonly string[];
  defaultSort: Sort;
  defaultSize?: number;
  /** Sayfa boyutu seçenekleri; URL'de bunların dışındaki size yok sayılır. */
  sizeOptions?: readonly number[];
}

export const DEFAULT_PAGE_SIZE = 20;
export const PAGE_SIZE_OPTIONS = [10, 20, 50, 100] as const;

// ---------- alan tipleri ----------

export function stringField(maxLength = 100): FieldCodec<string> {
  return {
    parse: (raw) => (raw.trim() ? raw.slice(0, maxLength) : null),
    format: (value) => value,
  };
}

export function numberField(options: { min?: number } = {}): FieldCodec<number> {
  return {
    parse: (raw) => {
      const value = Number(raw);
      if (raw.trim() === '' || !Number.isFinite(value) || (options.min !== undefined && value < options.min)) {
        return null;
      }
      return value;
    },
    format: (value) => String(value),
  };
}

const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;

/** yyyy-MM-dd; takvimde olmayan günler (2026-02-30) reddedilir. */
export function dateField(): FieldCodec<string> {
  return {
    parse: (raw) => (isValidIsoDate(raw) ? raw : null),
    format: (value) => value,
  };
}

export function enumField<T extends string>(values: readonly T[]): FieldCodec<T> {
  return {
    parse: (raw) => (values.includes(raw as T) ? (raw as T) : null),
    format: (value) => value,
  };
}

/** categoryIds=4,5 → [4, 5]. Pozitif tam sayı olmayanlar atılır, tekrarlar birleştirilir. */
export function numberListField(maxItems = 50): FieldCodec<number[]> {
  return {
    parse: (raw) => {
      const ids = [...new Set(raw.split(',').map((part) => Number(part.trim())))]
        .filter((id) => Number.isInteger(id) && id > 0)
        .slice(0, maxItems);
      return ids.length ? ids : null;
    },
    format: (value) => value.join(','),
  };
}

export function isValidIsoDate(raw: string): boolean {
  if (!ISO_DATE.test(raw)) {
    return false;
  }
  const date = new Date(`${raw}T00:00:00Z`);
  return !Number.isNaN(date.getTime()) && date.toISOString().startsWith(raw);
}

function isEmpty(value: unknown): boolean {
  return value === null || value === undefined || value === '' || (Array.isArray(value) && value.length === 0);
}

// ---------- ListQuery ----------

export class ListQuery<C extends FieldCodecs> {
  private readonly params: Signal<ParamMap>;
  private readonly sizeOptions: readonly number[];
  private readonly defaultSize: number;

  /** URL'den türetilen güncel durum. */
  readonly state: Signal<ListState<FilterValues<C>>>;

  /** Varsayılandan farklı (dolu) filtre sayısı: filtre panelindeki rozet. Sayfa ve sıralama sayılmaz. */
  readonly activeFilterCount = computed(
    () => Object.values(this.state().filters).filter((value) => !isEmpty(value)).length,
  );

  constructor(
    private readonly options: ListQueryOptions<C>,
    private readonly router: Router,
    private readonly route: ActivatedRoute,
  ) {
    this.params = toSignal(route.queryParamMap, { initialValue: route.snapshot.queryParamMap });
    this.sizeOptions = options.sizeOptions ?? PAGE_SIZE_OPTIONS;
    this.defaultSize = options.defaultSize ?? DEFAULT_PAGE_SIZE;
    this.state = computed(() => this.decode(this.params()));
  }

  /** Filtreleri değiştirir; verilmeyenler korunur, null/boş olanlar kaldırılır. Sayfa 0'a döner. */
  patch(changes: Partial<FilterValues<C>>): void {
    this.navigate({ ...this.encodeFilters(changes), page: null });
  }

  /** Tüm filtreleri temizler; sayfa boyutu ve sıralama korunur. */
  clear(): void {
    const cleared = Object.fromEntries(Object.keys(this.options.fields).map((key) => [key, null]));
    this.navigate({ ...cleared, page: null });
  }

  setPage(page: number): void {
    this.navigate({ page: page > 0 ? page : null });
  }

  /** Sayfa boyutu değişince sayfa 0'a döner: eski sayfa numarası yeni boyutta anlamsız olabilir. */
  setSize(size: number): void {
    this.navigate({ size: size === this.defaultSize ? null : size, page: null });
  }

  /** Aynı alana tekrar tıklanırsa yön değişir; yeni alanda önce azalan (tarih/tutar için doğal olan). */
  toggleSort(field: string): void {
    if (!this.options.sortable.includes(field)) {
      return;
    }
    const current = this.state().sort;
    const direction: SortDirection = current.field === field && current.direction === 'desc' ? 'asc' : 'desc';
    const isDefault = field === this.options.defaultSort.field && direction === this.options.defaultSort.direction;
    this.navigate({ sort: isDefault ? null : `${field},${direction}`, page: null });
  }

  /** Backend isteğinin parametreleri: page, size, sort ve dolu filtreler (categoryIds=4,5 biçiminde). */
  toHttpParams(state: ListState<FilterValues<C>> = this.state()): HttpParams {
    let params = new HttpParams()
      .set('page', state.page)
      .set('size', state.size)
      .set('sort', `${state.sort.field},${state.sort.direction}`);
    for (const [key, value] of Object.entries(this.encodeFilters(state.filters))) {
      if (value !== null) {
        params = params.set(key, value);
      }
    }
    return params;
  }

  private decode(map: ParamMap): ListState<FilterValues<C>> {
    const filters = {} as Record<string, unknown>;
    for (const [key, codec] of Object.entries(this.options.fields)) {
      const raw = map.get(key);
      filters[key] = raw === null ? null : codec.parse(raw);
    }
    return {
      filters: filters as FilterValues<C>,
      page: this.decodePage(map.get('page')),
      size: this.decodeSize(map.get('size')),
      sort: this.decodeSort(map.get('sort')),
    };
  }

  private decodePage(raw: string | null): number {
    const page = Number(raw);
    return raw !== null && Number.isInteger(page) && page > 0 ? page : 0;
  }

  private decodeSize(raw: string | null): number {
    const size = Number(raw);
    return raw !== null && this.sizeOptions.includes(size) ? size : this.defaultSize;
  }

  private decodeSort(raw: string | null): Sort {
    const [field, direction] = (raw ?? '').split(',');
    if (this.options.sortable.includes(field) && (direction === 'asc' || direction === 'desc')) {
      return { field, direction };
    }
    return this.options.defaultSort;
  }

  private encodeFilters(values: Partial<Record<string, unknown>>): Record<string, string | null> {
    const encoded: Record<string, string | null> = {};
    for (const [key, value] of Object.entries(values)) {
      const codec = this.options.fields[key];
      if (codec) {
        encoded[key] = isEmpty(value) ? null : codec.format(value);
      }
    }
    return encoded;
  }

  private navigate(queryParams: Params): void {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams,
      queryParamsHandling: 'merge',
      // Her filtre değişikliği tarayıcı geçmişine ayrı kayıt olarak eklenmesin: geri tuşu önceki ekrana döner
      replaceUrl: true,
    });
  }
}

/** Bileşenin injection context'inde (alan tanımı ya da constructor) çağrılmalıdır. */
export function createListQuery<C extends FieldCodecs>(options: ListQueryOptions<C>): ListQuery<C> {
  return new ListQuery(options, inject(Router), inject(ActivatedRoute));
}
