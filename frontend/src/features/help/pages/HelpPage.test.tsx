import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';
import { guidesFor, guideText } from '../lib/guides';
import { headingId, parseGuide } from '../lib/markdown';
import styles from './HelpPage.module.css';
import css from './HelpPage.module.css?raw';

const slow = { timeout: 5000 };

describe('HelpPage', () => {
  beforeAll(async () => {
    await import('./HelpPage');
  });

  it('sets the guide titles in the heading font (BUG-772)', async () => {
    expect(css).toMatch(/\.heading \{[^}]*font-family: var\(--font-heading\)/);
    renderApp('/help/employee', { role: 'EMPLOYEE' });
    const title = await screen.findByRole('heading', { name: 'Employee guide' }, slow);
    expect(title).toHaveClass(`${styles.heading}`);
  });

  it('AC-014.1 AC-014.2 opens from the user menu on the guide of the strongest role and offers the others', async () => {
    const user = userEvent.setup();
    const { router } = renderApp('/wiki', { user: 'pm-km' });
    await user.click(await screen.findByRole('button', { name: /Võ Thanh Tâm/ }, slow));
    await user.click(await screen.findByText('Help'));
    await waitFor(() => expect(router.state.location.pathname).toBe('/help'));
    expect(await screen.findByRole('heading', { level: 1, name: 'Help' })).toBeInTheDocument();
    expect(
      await screen.findByRole('heading', { level: 2, name: /Project Manager/ }),
    ).toBeInTheDocument();
    expect(screen.getAllByRole('tab').map((tab) => tab.textContent)).toEqual([
      'Project Manager',
      'Knowledge Manager',
      'Employee',
      'Getting started',
    ]);
    await user.click(screen.getByRole('tab', { name: 'Employee' }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/help/employee'));
    expect(screen.getByRole('heading', { level: 2, name: 'Employee guide' })).toBeInTheDocument();
    expect(screen.queryByText(/^Screenshot:/)).not.toBeInTheDocument();
  });

  it('AC-014.3 follows a link to a section of another guide and shows MSG04 for an unknown one', async () => {
    const user = userEvent.setup();
    Element.prototype.scrollIntoView = vi.fn();
    const view = renderApp('/help/employee', { role: 'EMPLOYEE' });
    const guide = within(await screen.findByRole('article', {}, slow));
    await user.click(guide.getByRole('link', { name: 'all roles and their screens' }));
    await waitFor(() => expect(view.router.state.location.pathname).toBe('/help/getting-started'));
    expect(screen.getByRole('heading', { name: 'What each role can open' })).toHaveFocus();
    expect(screen.getByRole('table')).toBeInTheDocument();
    view.unmount();

    renderApp('/help/nothing', { role: 'EMPLOYEE' });
    expect(await screen.findByText(msg('MSG04'), {}, slow)).toBeInTheDocument();
    screen.getByRole('tab', { name: 'Employee' }).focus();
    await user.keyboard('{Enter}');
    expect(await screen.findByRole('heading', { name: 'Employee guide' })).toBeInTheDocument();
  });

  it('AC-014.2 AC-014.3 gives the guide of another role its own tab, and a section link works twice', async () => {
    const user = userEvent.setup();
    const scroll = vi.fn();
    Element.prototype.scrollIntoView = scroll;
    renderApp('/help/resolver', { role: 'EMPLOYEE' });
    const tab = await screen.findByRole('tab', { name: 'Ticket Resolver', selected: true }, slow);
    expect(tab).toHaveAttribute('tabindex', '0');
    const link = within(screen.getByRole('article'))
      .getAllByRole('link')
      .find((item) => item.getAttribute('href')?.startsWith('/help/resolver#'));
    if (!link) throw new Error('the guide has no link to one of its own sections');
    await user.click(link);
    await waitFor(() => expect(scroll).toHaveBeenCalledTimes(1));
    await user.click(link);
    await waitFor(() => expect(scroll).toHaveBeenCalledTimes(2));
  });

  it('AC-014.5 returns to the guide heading after scrolling down (BUG-822)', async () => {
    const user = userEvent.setup();
    renderApp('/help/employee', { role: 'EMPLOYEE' });
    const heading = await screen.findByRole('heading', { name: 'Employee guide' }, slow);
    const button = { name: 'Back to top' };
    expect(screen.queryByRole('button', button)).not.toBeInTheDocument();

    const scrollTo = vi.fn();
    const focus = vi.spyOn(heading, 'focus');
    try {
      vi.stubGlobal('scrollTo', scrollTo);
      vi.stubGlobal('pageYOffset', 600);
      fireEvent.scroll(window);
      const backToTop = await screen.findByRole('button', button);
      // Not toBeVisible: jsdom never ends antd's fade, which starts at opacity 0.
      expect(backToTop).toBeInTheDocument();

      await user.click(backToTop);
      expect(heading).toHaveFocus();
      expect(focus).toHaveBeenCalledWith({ preventScroll: true });
      await waitFor(() => expect(scrollTo).toHaveBeenCalledWith(0, 0));
    } finally {
      focus.mockRestore();
      vi.unstubAllGlobals();
    }
  });
});

describe('the guides', () => {
  const ids = guidesFor([
    'ADMIN',
    'PROJECT_MANAGER',
    'KNOWLEDGE_MANAGER',
    'TICKET_RESOLVER',
    'EMPLOYEE',
  ]).map(({ id }) => id);

  it('AC-014.3 links the Project Manager guide to My Tickets in the Ticket Resolver guide (BUG-731)', () => {
    const text = 'Change an issue status in My Tickets';
    const id = headingId(text);
    const resolver = guideText('resolver') ?? '';
    expect(parseGuide(resolver)).toContainEqual({ kind: 'heading', level: 2, text, id });
    expect(resolver).toContain(`](#${id})`);
    expect(guideText('project-manager')).toContain(`](resolver.md#${id})`);
  });

  it.each(ids)('AC-014.3 %s: every link leads to a section that exists', (id) => {
    const text = guideText(id) ?? '';
    expect(text).not.toBe('');
    for (const [, href = ''] of text.matchAll(/\]\((.+?)\)/g)) {
      const [file = '', anchor] = href.split('#');
      const target = guideText(file.replace(/\.md$/, '') || id);
      expect(target, href).toBeDefined();
      if (!anchor) continue;
      const anchors = parseGuide(target ?? '').flatMap((b) => (b.kind === 'heading' ? [b.id] : []));
      expect(anchors, href).toContain(anchor);
    }
  });

  it('AC-014.4 reads headings, lists with continued lines and tables, and leaves HTML as text', () => {
    expect(headingId('Update a solution (new version)')).toBe('update-a-solution-new-version');
    expect(
      parseGuide(
        '## A\n\n1. One\n   more\n2. Two\n\nText\non.\n\n| a | b |\n|---|---|\n| 1 | <b>2</b> |',
      ),
    ).toEqual([
      { kind: 'heading', level: 2, text: 'A', id: 'a' },
      { kind: 'list', ordered: true, start: 1, items: ['One more', 'Two'] },
      { kind: 'paragraph', text: 'Text on.' },
      { kind: 'table', header: ['a', 'b'], rows: [['1', '<b>2</b>']] },
    ]);
  });
});
