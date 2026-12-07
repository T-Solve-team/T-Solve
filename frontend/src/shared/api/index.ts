// The public face of the data layer (guideline 06 §1). Pages and features import from '@/shared/api' only.
export * from './generated'; // request functions, use… hooks and get…QueryKey functions (orval)
export * from './generated/model'; // API types and enum constants (orval)
export { ApiError, isApiError, isUnauthorizedError, type ApiFieldError } from './errors';
export { createQueryClient, reportApiError, type GlobalErrorHandlers } from './query-client';
export { readEventStream, type EventStreamOptions, type StreamEvent } from './event-stream';
export { markBackground } from './background';
export { getSiteStatus, resetSiteState, useSiteStatus, type SiteStatus } from './site-state';
