import { screen, waitFor, within } from '@testing-library/react';
import userEvent, { type UserEvent } from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import type { WikiConfluencePages, WikiSpaceSettings } from '@/shared/api';
import {
  getGetWikiSpaceSettingsMockHandler,
  getListWikiDocumentsMockHandler,
  getListWikiFoldersMockHandler,
  getListWikiTrashMockHandler,
} from '@/shared/api/generated/wiki/wiki.msw';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { paths } from '@/shared/routing';
import { renderApp } from '@/test/render';

const SPACE = '00000000-0000-4000-8000-0000000000a1';
const NOT_CHOSEN = 'No page is synchronised until you choose pages.';
const items: WikiConfluencePages['items'] = [
  { contentId: '1', parentId: null, type: 'page', title: 'Handbook' },
  { contentId: '2', parentId: '1', type: 'page', title: 'VPN guide' },
  { contentId: '3', parentId: '1', type: 'page', title: 'Onboarding' },
  { contentId: '4', parentId: null, type: 'page', title: 'Archive' },
];

function settings(pagesChosen: boolean): WikiSpaceSettings {
  return {
    spaceId: SPACE,
    name: 'IT Space',
    departmentName: 'IT',
    knowledgeManagers: ['Lê Thu Hương'],
    ownDepartment: {
      departmentId: '00000000-0000-4000-8000-0000000000d1',
      name: 'IT',
      locked: true,
    },
    departments: [],
    users: [],
    confluence: {
      spaceKey: 'SUP',
      email: 'bot@company.example',
      linkedAt: '2026-12-17T01:00:00Z',
      linkedBy: 'Lê Thu Hương',
      pagesChosen,
      lastSyncAt: null,
      lastSyncResult: null,
      lastSyncErrorCode: null,
    },
  };
}

/** Opens "Choose pages" on a linked Space and collects what is saved. */
async function open(pagesChosen: boolean, selection: Omit<WikiConfluencePages, 'items'>) {
  const saved = vi.fn();
  server.use(
    getGetWikiSpaceSettingsMockHandler(settings(pagesChosen)),
    http.get('*/api/v1/wiki/spaces/:spaceId/confluence-pages', () =>
      HttpResponse.json({ ...selection, items }),
    ),
    http.put('*/api/v1/wiki/spaces/:spaceId/confluence-pages', async ({ request }) => {
      saved(await request.json());
      return new HttpResponse(null, { status: 204 });
    }),
  );
  const user = userEvent.setup();
  renderApp(`${paths.spaceSettings(SPACE)}?tab=confluence`, { role: 'KNOWLEDGE_MANAGER' });
  await user.click(await screen.findByRole('button', { name: 'Choose pages' }, { timeout: 5000 }));
  await screen.findByRole('checkbox', { name: 'All pages' });
  return { user, saved };
}

const box = (title: string) => screen.getByRole('checkbox', { name: new RegExp(title) });
const save = (user: UserEvent) => user.click(screen.getByRole('button', { name: 'Save' }));

describe('ConfluencePagesModal', () => {
  it('AC-009.30 ticks everything below an item and saves only the marks that differ from the parent', async () => {
    const { user, saved } = await open(false, { defaultSelected: true, marks: [] });
    expect(box('All pages')).toBeChecked();
    expect(box('Archive')).toBeChecked();

    await user.click(box('All pages'));
    expect(box('Handbook')).not.toBeChecked();
    expect(screen.getByRole('button', { name: 'Save' })).toBeDisabled();

    await user.click(box('Handbook'));
    expect(box('VPN guide')).toBeChecked();
    expect(box('Onboarding')).toBeChecked();
    await user.click(box('VPN guide'));
    expect(box('Handbook')).toBeChecked();
    expect(box('Onboarding')).toBeChecked();
    expect(box('Archive')).not.toBeChecked();

    await save(user);
    // A new link has nothing stored, so nothing is asked.
    await waitFor(() =>
      expect(saved).toHaveBeenCalledExactlyOnceWith({
        defaultSelected: false,
        marks: [
          { contentId: '1', selected: true },
          { contentId: '2', selected: false },
        ],
      }),
    );
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
  });

  it('AC-009.30 shows the saved selection and asks before a save that removes pages', async () => {
    const { user, saved } = await open(true, {
      defaultSelected: false,
      marks: [
        { contentId: '1', selected: true },
        { contentId: '2', selected: false },
      ],
    });
    expect(box('Handbook')).toBeChecked();
    expect(box('VPN guide')).not.toBeChecked();
    expect(box('Onboarding')).toBeChecked();
    expect(box('Archive')).not.toBeChecked();

    await user.click(box('Onboarding'));
    await save(user);
    const question = await screen.findByText(msg('MSG_NEW_WIKI_2'));
    expect(saved).not.toHaveBeenCalled();
    const confirm = screen.getAllByRole('dialog').find((dialog) => dialog.contains(question));
    await user.click(within(confirm ?? question).getByRole('button', { name: 'Save' }));
    await waitFor(() =>
      expect(saved).toHaveBeenCalledExactlyOnceWith({
        defaultSelected: false,
        marks: [
          { contentId: '1', selected: true },
          { contentId: '2', selected: false },
          { contentId: '3', selected: false },
        ],
      }),
    );
  });

  it('AC-009.30 saves without a question when pages are only added', async () => {
    const { user, saved } = await open(true, {
      defaultSelected: false,
      marks: [{ contentId: '4', selected: true }],
    });
    await user.click(box('Handbook'));
    await save(user);
    await waitFor(() => expect(saved).toHaveBeenCalledOnce());
    expect(screen.queryByText(msg('MSG_NEW_WIKI_2'))).not.toBeInTheDocument();
  });

  it('AC-009.20 shows MSG50 with a retry when Confluence cannot be read', async () => {
    let calls = 0;
    server.use(
      getGetWikiSpaceSettingsMockHandler(settings(true)),
      http.get('*/api/v1/wiki/spaces/:spaceId/confluence-pages', () => {
        calls += 1;
        return calls === 1
          ? problem(502, 'MSG50', { params: { error_message: 'UNAUTHORIZED' } })
          : HttpResponse.json({ defaultSelected: true, marks: [], items });
      }),
    );
    const user = userEvent.setup();
    renderApp(`${paths.spaceSettings(SPACE)}?tab=confluence`, { role: 'KNOWLEDGE_MANAGER' });
    await user.click(
      await screen.findByRole('button', { name: 'Choose pages' }, { timeout: 5000 }),
    );
    expect(
      await screen.findByText(
        msg('MSG50', { tracker_name: 'Confluence', error_message: 'UNAUTHORIZED' }),
      ),
    ).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByRole('checkbox', { name: 'All pages' })).toBeChecked();
  });

  it('AC-009.30 opens after linking and says that nothing is synchronised when closed unsaved', async () => {
    server.use(
      getListWikiFoldersMockHandler([]),
      getListWikiDocumentsMockHandler([]),
      getListWikiTrashMockHandler([]),
    );
    let isLinked = false;
    server.use(
      http.get('*/api/v1/wiki/spaces/:spaceId/settings', () =>
        HttpResponse.json(isLinked ? settings(false) : { ...settings(false), confluence: null }),
      ),
      http.put('*/api/v1/wiki/spaces/:spaceId/confluence-link', () => {
        isLinked = true;
        return HttpResponse.json(settings(false).confluence);
      }),
      http.get('*/api/v1/wiki/spaces/:spaceId/confluence-pages', () =>
        HttpResponse.json({ defaultSelected: true, marks: [], items }),
      ),
    );
    const user = userEvent.setup();
    renderApp(`${paths.spaceSettings(SPACE)}?tab=confluence`, { role: 'KNOWLEDGE_MANAGER' });
    const form = await screen.findByRole('form', { name: 'Link to Confluence' }, { timeout: 5000 });
    await user.type(within(form).getByLabelText('Space key'), 'SUP');
    await user.type(within(form).getByLabelText('Email'), 'bot@company.example');
    await user.type(within(form).getByLabelText('API token'), 'secret-token');
    await user.click(within(form).getByRole('button', { name: 'Link to Confluence' }));

    const dialog = await screen.findByRole('dialog', { name: 'Choose pages' });
    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(screen.getByText(NOT_CHOSEN)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Sync now' })).toBeDisabled();
  });
});
