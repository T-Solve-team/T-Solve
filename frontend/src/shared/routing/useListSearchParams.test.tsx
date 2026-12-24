import { act, renderHook } from '@testing-library/react';
import type { ReactNode } from 'react';
import { MemoryRouter } from 'react-router';
import { parseSort, sortToParam } from '@/shared/lib';
import { useListSearchParams } from './useListSearchParams';

describe('useListSearchParams and paging helpers', () => {
  it('normalises page and sort from URL params, updates and clears them, and resets page on filter or sort changes', () => {
    expect(parseSort(null)).toBeNull();
    expect(parseSort('')).toBeNull();
    expect(parseSort(',asc')).toBeNull();
    expect(parseSort('name,up')).toBeNull();
    expect(parseSort('name,asc')).toEqual({ field: 'name', order: 'asc' });
    expect(parseSort('name,desc')).toEqual({ field: 'name', order: 'desc' });
    expect(sortToParam({ field: 'name', order: 'asc' })).toBe('name,asc');

    const wrapper = ({ children }: { children: ReactNode }) => (
      <MemoryRouter initialEntries={['/list?page=abc&sort=,asc']}>{children}</MemoryRouter>
    );
    const { result } = renderHook(
      () => useListSearchParams({ field: 'createdAt', order: 'desc' }),
      { wrapper },
    );

    expect(result.current.page).toBe(1);
    expect(result.current.sort).toEqual({ field: 'createdAt', order: 'desc' });
    expect(result.current.apiPaging).toEqual({ page: 0, size: 20, sort: ['createdAt,desc'] });

    act(() => result.current.setPage(2));
    expect(result.current.page).toBe(2);
    expect(result.current.apiPaging.page).toBe(1);

    act(() => result.current.setSort({ field: 'title', order: 'asc' }));
    expect(result.current.page).toBe(1);
    expect(result.current.sort).toEqual({ field: 'title', order: 'asc' });

    act(() => result.current.setSort(null));
    expect(result.current.sort).toEqual({ field: 'createdAt', order: 'desc' });

    act(() => result.current.setPage(3));
    act(() => result.current.setFilter('q', 'vpn'));
    expect(result.current.page).toBe(1);
    expect(result.current.getFilter('q')).toBe('vpn');

    act(() => result.current.setFilter('q', ''));
    expect(result.current.getFilter('q')).toBeNull();

    act(() => result.current.setFilter('q', 'x'));
    act(() => result.current.setFilter('q', null));
    expect(result.current.getFilter('q')).toBeNull();

    act(() => result.current.setPage(2));
    act(() => result.current.setPage(1));
    expect(result.current.page).toBe(1);
  });
});
