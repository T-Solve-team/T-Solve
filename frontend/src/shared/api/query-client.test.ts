import { QueryClient } from '@tanstack/react-query';
import { ApiError } from './errors';
import { createQueryClient, reportApiError } from './query-client';

describe('createQueryClient and reportApiError', () => {
  it('retries 5xx and unexpected errors once, never retries 4xx, wraps non-ApiError as MSG06 and tolerates missing handlers', async () => {
    const onQueryError = vi.fn<(error: ApiError, client: QueryClient) => void>();
    const onMutationError = vi.fn<(error: ApiError, client: QueryClient) => void>();
    const client = createQueryClient({ onQueryError, onMutationError });
    client.setDefaultOptions({
      queries: { ...client.getDefaultOptions().queries, retryDelay: 0 },
    });

    const badRequest = new ApiError({ status: 404, code: 'MSG04' });
    const query4xx = vi.fn(() => Promise.reject(badRequest));
    await expect(client.fetchQuery({ queryKey: ['4xx'], queryFn: query4xx })).rejects.toBe(
      badRequest,
    );
    expect(query4xx).toHaveBeenCalledTimes(1);
    expect(onQueryError).toHaveBeenCalledWith(badRequest, client);

    const serverError = new ApiError({ status: 500, code: 'MSG06' });
    const query5xx = vi.fn(() => Promise.reject(serverError));
    await expect(client.fetchQuery({ queryKey: ['5xx'], queryFn: query5xx })).rejects.toBe(
      serverError,
    );
    expect(query5xx).toHaveBeenCalledTimes(2);
    expect(onQueryError).toHaveBeenCalledWith(serverError, client);

    const unexpected = new Error('boom');
    const queryBug = vi.fn(() => Promise.reject(unexpected));
    await expect(client.fetchQuery({ queryKey: ['bug'], queryFn: queryBug })).rejects.toBe(
      unexpected,
    );
    expect(queryBug).toHaveBeenCalledTimes(2);
    const wrappedError = onQueryError.mock.calls[2]?.[0];
    expect(wrappedError).toBeInstanceOf(ApiError);
    expect(wrappedError).toMatchObject({ status: 0, code: 'MSG06' });

    const forbidden = new ApiError({ status: 403, code: 'MSG08' });
    await client
      .getMutationCache()
      .build(client, { mutationFn: () => Promise.reject(forbidden) })
      .execute(undefined)
      .catch(() => undefined);
    expect(onMutationError).toHaveBeenCalledTimes(1);
    expect(onMutationError).toHaveBeenCalledWith(forbidden, client);

    await client
      .getMutationCache()
      .build(client, {
        mutationFn: () => Promise.reject(forbidden),
        meta: { handlesOwnErrors: true },
      })
      .execute(undefined)
      .catch(() => undefined);
    expect(onMutationError).toHaveBeenCalledTimes(1);

    const bare = createQueryClient();
    await bare
      .fetchQuery({ queryKey: ['bare'], queryFn: () => Promise.reject(badRequest) })
      .catch(() => undefined);
    await bare
      .getMutationCache()
      .build(bare, { mutationFn: () => Promise.reject(forbidden) })
      .execute(undefined)
      .catch(() => undefined);
  });

  it('routes the original 401 (BUG-787), MSG119, MSG120 and other errors through reportApiError and ignores unregistered clients', () => {
    const onUnauthorized = vi.fn<(error: ApiError, client: QueryClient) => void>();
    const onSiteUnavailable = vi.fn<(client: QueryClient) => void>();
    const onQueryError = vi.fn<(error: ApiError, client: QueryClient) => void>();
    const client = createQueryClient({ onUnauthorized, onSiteUnavailable, onQueryError });

    const deactivated = new ApiError({ status: 401, code: 'MSG10' });
    reportApiError(client, deactivated);
    expect(onUnauthorized).toHaveBeenCalledTimes(1);
    expect(onUnauthorized).toHaveBeenCalledWith(deactivated, client);

    reportApiError(client, new ApiError({ status: 404, code: 'MSG119' }));
    reportApiError(client, new ApiError({ status: 403, code: 'MSG120' }));
    expect(onSiteUnavailable).toHaveBeenCalledTimes(2);
    expect(onSiteUnavailable).toHaveBeenNthCalledWith(1, client);
    expect(onSiteUnavailable).toHaveBeenNthCalledWith(2, client);

    const generic = new ApiError({ status: 500, code: 'MSG06' });
    reportApiError(client, generic);
    expect(onQueryError).toHaveBeenCalledTimes(1);
    expect(onQueryError).toHaveBeenCalledWith(generic, client);

    expect(() => reportApiError(new QueryClient(), generic)).not.toThrow();
  });
});
