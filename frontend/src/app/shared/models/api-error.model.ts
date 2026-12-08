/** Backend'in tüm hatalarda döndüğü standart gövde (PROJE_PLANI §9.1, common-lib ErrorResponse). */
export interface FieldViolation {
  field: string;
  message: string;
}

export interface ApiError {
  timestamp: string;
  status: number;
  error: string;
  code: string;
  message: string;
  path: string;
  correlationId?: string;
  validationErrors?: FieldViolation[];
}

export function isApiError(value: unknown): value is ApiError {
  return !!value && typeof value === 'object' && 'code' in value && 'message' in value;
}
