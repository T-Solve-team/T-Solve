import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { renderApp } from '@/test/render';
import { LANDING_TEXTS } from '../lib/landingTexts';

const BASE = { host: 'tsolve.io.vn', role: null } as const;

async function open() {
  const user = userEvent.setup();
  const view = renderApp('/', BASE);
  await screen.findByRole('heading', { level: 1 }, { timeout: 5000 });
  return { user, ...view };
}

describe('LandingPage', () => {
  beforeEach(() => sessionStorage.clear());

  it('AC-011.3 AC-012.1 AC-012.4 AC-012.5 AC-012.6 AC-012.7 shows the landing content, chapters, figures, tracker scope and active chapter, and navigates from header CTA', async () => {
    let onIntersect: IntersectionObserverCallback | undefined;
    const observed: Element[] = [];
    const disconnect = vi.fn();
    class MockIntersectionObserver {
      constructor(cb: IntersectionObserverCallback) {
        onIntersect = cb;
      }
      observe(target: Element) {
        observed.push(target);
      }
      disconnect() {
        disconnect();
      }
    }
    vi.stubGlobal('IntersectionObserver', MockIntersectionObserver);
    try {
      const { user, router, container } = await open();
      expect(router.state.location.pathname).toBe('/');
      expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent(LANDING_TEXTS.headline);
      expect(screen.getByText(LANDING_TEXTS.lead)).toBeInTheDocument();
      const hero = screen.getByRole('region', { name: LANDING_TEXTS.headline });
      expect(within(hero).getByRole('textbox', { name: 'Work email' })).toBeInTheDocument();
      expect(
        within(hero).getByRole('button', { name: 'Create your workspace' }),
      ).toBeInTheDocument();

      const chapters = screen
        .getAllByRole('heading', { level: 2 })
        .map((heading) => heading.textContent);
      expect(chapters.slice(0, 4)).toEqual([
        'Written where the ticket closes',
        'Reviewed before anyone reuses it',
        'Find it by search. Ask it in chat.',
        'The answer arrives on the next ticket',
      ]);
      expect(screen.getByText('Rewrite with AI, then Accept or Discard.')).toBeInTheDocument();
      expect(screen.getByText('An unreviewed Solution never appears')).toBeInTheDocument();
      expect(screen.getByText(/A source the asker/)).toBeInTheDocument();
      expect(screen.getAllByText('Solved').length).toBeGreaterThan(0);
      expect(screen.getAllByText('Not solved').length).toBeGreaterThan(0);

      const text = container.textContent ?? '';
      expect(text).toContain('your ticket tracker');
      expect(screen.getByText('Available now')).toBeInTheDocument();
      for (const other of [
        'ServiceNow',
        'Zendesk',
        'Freshdesk',
        'Azure DevOps',
        'GitHub Issues',
        'Linear',
      ]) {
        expect(text).not.toContain(other);
      }
      expect(text).not.toMatch(/\$\d|\d+\s?%|customers|pricing/i);

      const figures = screen.getAllByRole('figure');
      expect(figures).toHaveLength(5);
      for (const figure of figures) {
        expect(within(figure).getByText(/^(Demo data|Illustration)$/)).toBeInTheDocument();
      }

      // The page observes its chapters in an effect, which can run after the first paint (BUG-584).
      await waitFor(() =>
        expect(observed.map((el) => el.id)).toEqual(['top', 'write', 'review', 'find', 'tracker']),
      );
      const header = screen.getByRole('banner');
      const thumbs = screen.getByRole('navigation', { name: 'Chapters' });
      expect(within(header).getByText('Overview')).toBeInTheDocument();
      expect(within(thumbs).getByRole('link', { name: /Overview/ })).toHaveAttribute(
        'aria-current',
        'true',
      );
      const write = document.getElementById('write');
      const review = document.getElementById('review');
      if (!write || !review || !onIntersect) throw new Error('Expected observer and chapters');
      const notify = onIntersect;
      act(() => {
        notify(
          [{ isIntersecting: false, target: write } as unknown as IntersectionObserverEntry],
          {} as IntersectionObserver,
        );
      });
      expect(within(header).getByText('Overview')).toBeInTheDocument();
      expect(within(thumbs).getByRole('link', { name: /Overview/ })).toHaveAttribute(
        'aria-current',
        'true',
      );
      act(() => {
        notify(
          [{ isIntersecting: true, target: review } as unknown as IntersectionObserverEntry],
          {} as IntersectionObserver,
        );
      });
      expect(within(header).getByText('Reviewed before reused')).toBeInTheDocument();
      expect(within(thumbs).getByRole('link', { name: /Review/ })).toHaveAttribute(
        'aria-current',
        'true',
      );
      expect(within(thumbs).getByRole('link', { name: /Overview/ })).not.toHaveAttribute(
        'aria-current',
      );

      expect(within(header).getByRole('link', { name: 'How it works' })).toHaveAttribute(
        'href',
        '#write',
      );
      expect(within(header).getByRole('link', { name: 'In your tracker' })).toHaveAttribute(
        'href',
        '#tracker',
      );
      const closing = screen.getByRole('region', {
        name: 'Your ticket history already knows the answers.',
      });
      expect(
        within(closing).getByRole('button', { name: 'Create your workspace' }),
      ).toBeInTheDocument();
      await user.click(within(header).getByRole('link', { name: 'Create your workspace' }));
      await waitFor(() => expect(router.state.location.pathname).toBe('/signup'));
      await waitFor(() => expect(disconnect).toHaveBeenCalledTimes(1));
    } finally {
      vi.unstubAllGlobals();
    }
  });

  it('AC-012.2 AC-012.3 rejects an empty or malformed address, then opens sign-up with a valid address trimmed and lower case', async () => {
    const { user, router } = await open();
    const hero = screen.getByRole('region', { name: LANDING_TEXTS.headline });
    const email = within(hero).getByRole('textbox', { name: 'Work email' });
    const submit = within(hero).getByRole('button', { name: 'Create your workspace' });

    await user.click(submit);
    expect(within(hero).getByRole('alert')).toHaveTextContent(LANDING_TEXTS.invalidEmail);
    await user.click(email);
    await user.paste('lan@globex');
    expect(within(hero).queryByRole('alert')).not.toBeInTheDocument();
    await user.click(submit);
    expect(within(hero).getByRole('alert')).toHaveTextContent(LANDING_TEXTS.invalidEmail);
    expect(router.state.location.pathname).toBe('/');

    await user.clear(email);
    await user.paste('  Lan@Globex.COM ');
    await user.click(submit);
    await waitFor(() => expect(router.state.location.pathname).toBe('/signup'));
    expect(
      await screen.findByRole('textbox', { name: 'Work email' }, { timeout: 5000 }),
    ).toHaveValue('lan@globex.com');
  });
});
