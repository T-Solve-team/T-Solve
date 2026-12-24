import { isMsgCode, type MsgCode, type MsgParams } from '@/shared/messages';

/** One server-side field error, already mapped to an SRS message code (guideline 09). */
export type ApiFieldError = { field: string; code: MsgCode; params: MsgParams };

/**
 * Every failed API call rejects with an ApiError (guideline 06 §6). `code` is always a known MSG code:
 * the backend's code when it sends one we know, otherwise MSG07 (401), MSG08 (403) or MSG06.
 * `status` is 0 when the request never reached the server (network error).
 */
export class ApiError extends Error {
  readonly status: number;
  readonly code: MsgCode;
  readonly params: MsgParams;
  readonly fieldErrors: ApiFieldError[];

  constructor(init: {
    status: number;
    code: MsgCode;
    params?: MsgParams;
    fieldErrors?: ApiFieldError[];
    detail?: string;
  }) {
    super(init.detail ?? `API error ${init.status} (${init.code})`);
    this.name = 'ApiError';
    this.status = init.status;
    this.code = init.code;
    this.params = init.params ?? {};
    this.fieldErrors = init.fieldErrors ?? [];
  }
}

export function isApiError(error: unknown): error is ApiError {
  return error instanceof ApiError;
}

/** Unauthorized errors belong to the global session handler, never a feature toast. */
export function isUnauthorizedError(error: unknown): boolean {
  return isApiError(error) && error.status === 401;
}

function fallbackCode(status: number): MsgCode {
  if (status === 401) return 'MSG07';
  if (status === 403) return 'MSG08';
  return 'MSG06';
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

function toParams(value: unknown): MsgParams {
  if (!isRecord(value)) return {};
  const params: MsgParams = {};
  for (const [key, item] of Object.entries(value)) {
    if (typeof item === 'string' || typeof item === 'number') params[key] = item;
  }
  return params;
}

function toFieldErrors(value: unknown): ApiFieldError[] {
  if (!Array.isArray(value)) return [];
  return value.flatMap((item): ApiFieldError[] => {
    if (!isRecord(item) || typeof item.field !== 'string') return [];
    const code = typeof item.code === 'string' && isMsgCode(item.code) ? item.code : 'MSG06';
    return [{ field: item.field, code, params: toParams(item.params) }];
  });
}

/**
 * The backend names a Suspended and an unknown Workspace with its own codes (platform AC-002.4 to AC-002.7); the web
 * app shows them with the SRS texts of the site page (AC-011.3, AC-011.4).
 */
const SITE_CODES: Record<string, MsgCode> = { MSG150: 'MSG120', MSG151: 'MSG119' };

/** The codes only the backend sends, for the mocks that answer like it. */
export type ServerSiteCode = 'MSG150' | 'MSG151';

/** Builds an ApiError from a non-2xx status and its (possibly missing or non-JSON) body. */
export function apiErrorFromResponse(status: number, body: unknown): ApiError {
  const problem = isRecord(body) ? body : {};
  const sent = typeof problem.code === 'string' ? (SITE_CODES[problem.code] ?? problem.code) : '';
  const code = isMsgCode(sent) ? sent : fallbackCode(status);
  return new ApiError({
    status,
    code,
    params: toParams(problem.params),
    fieldErrors: toFieldErrors(problem.fieldErrors),
    detail: typeof problem.detail === 'string' ? problem.detail : undefined,
  });
}
