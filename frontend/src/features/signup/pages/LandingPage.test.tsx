import { screen, waitFor, within } from '@testing-library/react';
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

  it('AC-011.3 AC-012.1 opens on the landing page with the headline, the line, the email field and the action', async () => {
    const { router } = await open();
    expect(router.state.location.pathname).toBe('/');
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent(LANDING_TEXTS.headline);
    expect(screen.getByText(LANDING_TEXTS.lead)).toBeInTheDocument();
    const hero = screen.getByRole('region', { name: LANDING_TEXTS.headline });
    expect(within(hero).getByRole('textbox', { name: 'Work email' })).toBeInTheDocument();
    expect(within(hero).getByRole('button', { name: 'Create your workspace' })).toBeInTheDocument();
  });

  it('AC-012.2 opens the email step with the address filled in, trimmed and lower case', async () => {
    const { user, router } = await open();
    const hero = screen.getByRole('region', { name: LANDING_TEXTS.headline });
    await user.type(within(hero).getByRole('textbox', { name: 'Work email' }), '  Lan@Globex.COM ');
    await user.click(within(hero).getByRole('button', { name: 'Create your workspace' }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/signup'));
    expect(
      await screen.findByRole('textbox', { name: 'Work email' }, { timeout: 5000 }),
    ).toHaveValue('lan@globex.com');
  });

  it('AC-012.3 stays on the page and says how to fix an empty or malformed address', async () => {
    const { user, router } = await open();
    const hero = screen.getByRole('region', { name: LANDING_TEXTS.headline });
    await user.click(within(hero).getByRole('button', { name: 'Create your workspace' }));
    expect(within(hero).getByRole('alert')).toHaveTextContent(LANDING_TEXTS.invalidEmail);
    await user.type(within(hero).getByRole('textbox', { name: 'Work email' }), 'lan@globex');
    expect(within(hero).queryByRole('alert')).not.toBeInTheDocument();
    await user.click(within(hero).getByRole('button', { name: 'Create your workspace' }));
    expect(within(hero).getByRole('alert')).toHaveTextContent(LANDING_TEXTS.invalidEmail);
    expect(router.state.location.pathname).toBe('/');
  });

  it('AC-012.4 explains the loop in four chapters, in order, with the review rule and the cited answers', async () => {
    await open();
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
  });

  it('AC-012.5 speaks of your ticket tracker, names only Jira Cloud as available now, and shows no claims', async () => {
    const { container } = await open();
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
  });

  it('AC-012.6 labels every figure drawn with sample data', async () => {
    await open();
    const figures = screen.getAllByRole('figure');
    expect(figures).toHaveLength(5);
    for (const figure of figures) {
      expect(within(figure).getByText(/^(Demo data|Illustration)$/)).toBeInTheDocument();
    }
  });

  it('AC-012.7 offers Create your workspace in the header and the closing section, and links the chapters', async () => {
    const { user, router } = await open();
    const header = screen.getByRole('banner');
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
  });
});
