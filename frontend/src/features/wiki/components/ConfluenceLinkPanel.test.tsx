import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import type { WikiConfluenceLink, WikiSpaceSettings } from '@/shared/api';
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
const confluencePath = `${paths.spaceSettings(SPACE)}?tab=confluence`;
const link: WikiConfluenceLink = {
  spaceKey: 'SUP',
  email: 'bot@company.example',
  linkedAt: '2026-12-17T01:00:00Z',
  linkedBy: 'Lê Thu Hương',
  pagesChosen: true,
  lastSyncAt: '2026-12-17T02:00:00Z',
  lastSyncResult: 'FAILED',
  lastSyncErrorCode: 'UNAUTHORIZED',
};
const settings: WikiSpaceSettings = {
  spaceId: SPACE,
  name: 'IT Space',
  departmentName: 'IT',
  knowledgeManagers: ['Lê Thu Hương'],
  ownDepartment: { departmentId: '00000000-0000-4000-8000-0000000000d1', name: 'IT', locked: true },
  departments: [],
  users: [],
  confluence: null,
};

function emptySpace() {
  server.use(
    getListWikiFoldersMockHandler([]),
    getListWikiDocumentsMockHandler([]),
    getListWikiTrashMockHandler([]),
  );
}

describe('ConfluenceLinkPanel', () => {
  it('AC-009.20 offers Link to Confluence on an empty Space with a masked token, the token page and the note', async () => {
    emptySpace();
    let body: unknown;
    server.use(
      http.put('*/api/v1/wiki/spaces/:spaceId/confluence-link', async ({ request }) => {
        body = await request.json();
        return HttpResponse.json(link);
      }),
    );
    const user = userEvent.setup();
    renderApp(confluencePath, { role: 'KNOWLEDGE_MANAGER' });
    const form = await screen.findByRole('form', { name: 'Link to Confluence' }, { timeout: 5000 });
    expect(
      within(form).getByText(
        'Everyone who can view this Space will read the pages that have no restrictions in Confluence.',
      ),
    ).toBeInTheDocument();
    const tokens = within(form).getByRole('link', { name: 'Manage API tokens' });
    expect(tokens).toHaveAttribute('target', '_blank');
    expect(tokens).toHaveAttribute('rel', 'noopener noreferrer');
    const token = within(form).getByLabelText('API token');
    expect(token).toHaveAttribute('type', 'password');

    await user.click(within(form).getByRole('button', { name: 'Link to Confluence' }));
    expect(
      await within(form).findByText(msg('MSG01', { field_name: 'Space key' })),
    ).toBeInTheDocument();
    await user.type(within(form).getByLabelText('Space key'), 'SUP');
    await user.type(within(form).getByLabelText('Email'), 'bot@company.example');
    await user.type(token, 'secret-token');
    await user.click(within(form).getByRole('button', { name: 'Link to Confluence' }));
    await waitFor(() =>
      expect(body).toEqual({
        spaceKey: 'SUP',
        email: 'bot@company.example',
        apiToken: 'secret-token',
      }),
    );
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
  });

  it('AC-009.20 shows MSG50 for Confluence when the link is rejected', async () => {
    emptySpace();
    server.use(
      http.put('*/api/v1/wiki/spaces/:spaceId/confluence-link', () =>
        problem(502, 'MSG50', { params: { error_message: 'UNAUTHORIZED' } }),
      ),
    );
    const user = userEvent.setup();
    renderApp(confluencePath, { role: 'KNOWLEDGE_MANAGER' });
    const form = await screen.findByRole('form', { name: 'Link to Confluence' }, { timeout: 5000 });
    await user.type(within(form).getByLabelText('Space key'), 'SUP');
    await user.type(within(form).getByLabelText('Email'), 'bot@company.example');
    await user.type(within(form).getByLabelText('API token'), 'wrong');
    await user.click(within(form).getByRole('button', { name: 'Link to Confluence' }));
    expect(
      await screen.findByText(
        msg('MSG50', { tracker_name: 'Confluence', error_message: 'UNAUTHORIZED' }),
      ),
    ).toBeInTheDocument();
  });

  it('AC-009.20 does not offer the link on a Space that holds documents', async () => {
    renderApp(confluencePath, { role: 'KNOWLEDGE_MANAGER' });
    expect(await screen.findByText('Not linked.', {}, { timeout: 5000 })).toBeInTheDocument();
    expect(screen.queryByRole('form', { name: 'Link to Confluence' })).not.toBeInTheDocument();
  });

  it('AC-009.20 shows the link with Sync now, Replace API token and Unlink after MSG_NEW_WIKI_1', async () => {
    server.use(getGetWikiSpaceSettingsMockHandler({ ...settings, confluence: link }));
    const sync = vi.fn();
    const unlink = vi.fn();
    server.use(
      http.post('*/api/v1/wiki/spaces/:spaceId/confluence-sync', ({ params }) => {
        sync(params.spaceId);
        return new HttpResponse(null, { status: 202 });
      }),
      http.delete('*/api/v1/wiki/spaces/:spaceId/confluence-link', ({ params }) => {
        unlink(params.spaceId);
        return new HttpResponse(null, { status: 204 });
      }),
    );
    const user = userEvent.setup();
    renderApp(confluencePath, { role: 'KNOWLEDGE_MANAGER' });
    expect(await screen.findByText('SUP', {}, { timeout: 5000 })).toBeInTheDocument();
    expect(screen.getByText('bot@company.example')).toBeInTheDocument();
    expect(screen.getByText(/Failed \(UNAUTHORIZED\)/)).toBeInTheDocument();
    expect(screen.queryByText('secret-token')).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Sync now' }));
    await waitFor(() => expect(sync).toHaveBeenCalledExactlyOnceWith(SPACE));

    await user.click(screen.getByRole('button', { name: 'Replace API token' }));
    const replace = await screen.findByRole('dialog', { name: 'Replace API Token' });
    expect(within(replace).getByLabelText('API token')).toHaveAttribute('type', 'password');
    await user.click(within(replace).getByRole('button', { name: 'Cancel' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());

    await user.click(screen.getByRole('button', { name: 'Unlink' }));
    const confirm = await screen.findByRole('dialog');
    expect(confirm).toHaveTextContent(msg('MSG_NEW_WIKI_1', { space_name: 'IT Space' }));
    await user.click(within(confirm).getByRole('button', { name: 'Cancel' }));
    expect(unlink).not.toHaveBeenCalled();
    await user.click(screen.getByRole('button', { name: 'Unlink' }));
    await user.click(
      within(await screen.findByRole('dialog')).getByRole('button', { name: 'Unlink' }),
    );
    await waitFor(() => expect(unlink).toHaveBeenCalledExactlyOnceWith(SPACE));
  });

  it('AC-009.20 hides the trash actions of a linked Space', async () => {
    server.use(getGetWikiSpaceSettingsMockHandler({ ...settings, confluence: link }));
    renderApp(`${paths.spaceSettings(SPACE)}?tab=trash`, { role: 'KNOWLEDGE_MANAGER' });
    expect(
      await screen.findByRole('tab', { name: 'Trash' }, { timeout: 5000 }),
    ).toBeInTheDocument();
    await waitFor(() =>
      expect(screen.queryByRole('columnheader', { name: 'Title' })).toBeInTheDocument(),
    );
    expect(screen.queryByRole('columnheader', { name: 'Actions' })).not.toBeInTheDocument();
  });
});
