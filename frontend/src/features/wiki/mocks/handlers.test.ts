/**
 * Mock-internal: these cases call the wiki MSW handlers directly, for the guard and validation branches that no
 * screen sends (a screen validates first or never offers the action). Kept for coverage of mocks/handlers.ts;
 * the criteria they name are asserted on the screens in components/ and pages/.
 */
import { http } from '@/shared/api/http';
import {
  createWikiFolder,
  deleteWikiDocumentPermanently,
  deleteWikiFolder,
  extractWikiUploads,
  getWikiDocument,
  getWikiSpaceSettings,
  grantWikiPermissions,
  listWikiDocuments,
  listWikiFolders,
  listWikiPermissionCandidates,
  listWikiSpaces,
  listWikiTrash,
  restoreWikiDocument,
  revokeWikiPermission,
  searchWikiDocuments,
  trashWikiDocument,
  updateWikiFolder,
} from '@/shared/api';
import { setDevUser, type DevUserId } from '@/shared/auth';

const IT = '00000000-0000-4000-8000-0000000000a1';
const HR = '00000000-0000-4000-8000-0000000000a2';
const UNKNOWN = '00000000-0000-4000-8000-0000000000ee';
const GUIDES = '00000000-0000-4000-8000-0000000000f1';
const NETWORK = '00000000-0000-4000-8000-0000000000f2';
const VPN = '00000000-0000-4000-8000-0000000000f3';
const VPN_GUIDE = '00000000-0000-4000-8000-000000009001';
const HANDBOOK = '00000000-0000-4000-8000-000000009002';
const SUPPORT = '00000000-0000-4000-8000-000000009003';
const IT_DEPARTMENT = '00000000-0000-4000-8000-0000000000d1';
const HR_DEPARTMENT = '00000000-0000-4000-8000-0000000000d2';
const LAN = '00000000-0000-4000-8000-000000000002';
const IT_USER_PERMISSION = '00000000-0000-4000-8000-000000000503';

const as = (user: DevUserId | null) => setDevUser(user);
const pdf = (name = 'a.pdf') => new File(['%PDF-1.7 text'], name, { type: 'application/pdf' });
const docx = (name = 'a.docx') => new File(['PK\u0003\u0004 text'], name);

type Call = () => Promise<unknown>;
/** Every call answers the given status and MSG code. */
async function expectDenied(status: number, code: string, ...calls: Call[]) {
  for (const call of calls) await expect(call()).rejects.toMatchObject({ status, code });
}

const sendJson = (method: string, path: string, data: unknown) =>
  http<unknown>(`/api/v1/wiki${path}`, {
    method,
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(data),
  });
const sendForm = (path: string, form: FormData) =>
  http<unknown>(`/api/v1/wiki${path}`, { method: 'POST', body: form });

function uploadForm(files: (File | string)[], metadata?: string | File) {
  const form = new FormData();
  for (const file of files) form.append('files', file);
  if (metadata !== undefined) form.append('metadata', metadata);
  return form;
}
const publishRaw = (files: (File | string)[], metadata?: string | File, space = IT) =>
  sendForm(`/spaces/${space}/documents`, uploadForm(files, metadata));
const row = (title: string, extra: Record<string, unknown> = {}) => ({
  title,
  visibility: 'DEPARTMENT',
  documentType: 'GUIDE',
  ...extra,
});
const metadata = (documents: unknown[], extra: Record<string, unknown> = {}) =>
  JSON.stringify({ documents, ...extra });

describe('wiki mock handlers', () => {
  it('AC-006.14 AC-003.14 AC-003.15 AC-003.16 answers MSG07 without a user and MSG08 / MSG04 to non-managers and unknown targets, validates folder names, parents and levels, moves a sub-tree and keeps a non-empty folder', async () => {
    as(null);
    await expectDenied(401, 'MSG07', () => listWikiSpaces());
    as('km');
    await expectDenied(404, 'MSG04', () => listWikiFolders(UNKNOWN));
    await expectDenied(
      404,
      'MSG04',
      () => listWikiDocuments(IT, { folderId: UNKNOWN }),
      () => updateWikiFolder(UNKNOWN, { name: 'x', parentId: null }),
      () => deleteWikiFolder(UNKNOWN),
      () => revokeWikiPermission(UNKNOWN),
    );
    as('employee');
    await expectDenied(
      403,
      'MSG08',
      () => listWikiFolders(IT),
      () => listWikiDocuments(IT),
      () => createWikiFolder(IT, { name: 'x' }),
      () => updateWikiFolder(GUIDES, { name: 'x', parentId: null }),
      () => deleteWikiFolder(GUIDES),
      () => getWikiSpaceSettings(IT),
      () => listWikiPermissionCandidates(IT),
      () => grantWikiPermissions(IT, { departmentIds: [HR_DEPARTMENT], userIds: [] }),
      () => extractWikiUploads(IT, { files: [pdf()] }),
      () => publishRaw([pdf()], metadata([row('x')])),
      () => listWikiTrash(IT),
      () => revokeWikiPermission(IT_USER_PERMISSION),
    );
    // A viewer of the Space (its Department) is not its manager.
    as('tr');
    await expectDenied(
      403,
      'MSG08',
      () => getWikiSpaceSettings(IT),
      () => createWikiFolder(IT, { name: 'x' }),
    );
    as('pm-km');
    await expectDenied(403, 'MSG08', () => revokeWikiPermission(IT_USER_PERMISSION));
    // Folder names, parents and levels are validated, a sub-tree moves, and a non-empty folder stays.
    as('km');
    const send = (data: unknown) => sendJson('POST', `/spaces/${IT}/folders`, data);
    await expectDenied(
      400,
      'MSG01',
      () => createWikiFolder(IT, { name: '   ' }),
      () => send({ name: 5 }),
    );
    await expectDenied(400, 'MSG02', () => createWikiFolder(IT, { name: 'x'.repeat(101) }));
    await expectDenied(404, 'MSG04', () => createWikiFolder(IT, { name: 'x', parentId: UNKNOWN }));
    await expectDenied(409, 'MSG85', () => createWikiFolder(IT, { name: 'guides' }));
    // Level 4 is refused; a folder cannot move below itself or push its sub-tree past level 3.
    await expectDenied(400, 'MSG86', () => createWikiFolder(IT, { name: 'Deep', parentId: VPN }));
    await expectDenied(400, 'MSG86', () =>
      updateWikiFolder(GUIDES, { name: 'Guides', parentId: NETWORK }),
    );
    const procedures = await createWikiFolder(IT, { name: 'Procedures' });
    await expectDenied(400, 'MSG86', () =>
      updateWikiFolder(GUIDES, { name: 'Guides', parentId: procedures.folderId }),
    );
    await updateWikiFolder(NETWORK, { name: 'Network', parentId: null });
    const folders = await listWikiFolders(IT);
    expect(folders.find((folder) => folder.folderId === NETWORK)).toMatchObject({
      parentId: null,
      level: 1,
    });
    expect(folders.find((folder) => folder.folderId === VPN)).toMatchObject({ level: 2 });
    expect(folders.find((folder) => folder.folderId === GUIDES)).toMatchObject({ level: 1 });
    // MSG87 counts the folders and documents inside.
    await expectDenied(
      409,
      'MSG87',
      () => deleteWikiFolder(NETWORK),
      () => deleteWikiFolder(VPN),
    );
    await deleteWikiFolder(GUIDES);
    expect((await listWikiFolders(IT)).some((folder) => folder.folderId === GUIDES)).toBe(false);
  });

  it('AC-004.19 AC-004.20 AC-004.21 AC-004.22 validates the extracted files and the publish metadata and titles, then publishes with and without a folder', async () => {
    as('km');
    const extract = (files: (File | string)[]) =>
      sendForm(`/spaces/${IT}/uploads/extract`, uploadForm(files));
    await expectDenied(400, 'MSG01', () => extractWikiUploads(IT, { files: [] }));
    await expectDenied(400, 'MSG88', () =>
      extractWikiUploads(IT, { files: Array.from({ length: 11 }, () => pdf()) }),
    );
    await expectDenied(
      400,
      'MSG89',
      () => extract(['not a file']),
      () => extractWikiUploads(IT, { files: [new File(['%PDF-1.7'], 'a.txt')] }),
    );
    await expectDenied(413, 'MSG28', () =>
      extractWikiUploads(IT, {
        files: [new File(['%PDF-', new Uint8Array(10 * 1024 * 1024)], 'big.pdf')],
      }),
    );
    expect(
      await extractWikiUploads(IT, { files: [docx('Guide.docx'), pdf('scanned.pdf')] }),
    ).toMatchObject([
      { fileName: 'Guide.docx', title: 'Guide', result: 'READY', documentType: 'GUIDE' },
      { fileName: 'scanned.pdf', title: 'scanned', result: 'UNREADABLE', wordCount: 0 },
    ]);
    // Publishing validates the same files, then the metadata and titles.
    const malformed = [
      undefined,
      'not json',
      '5',
      'null',
      '{}',
      '{"documents":5}',
      metadata([5]),
      metadata([{ visibility: 'DEPARTMENT' }]),
      metadata([row('x', { title: 7 })]),
      metadata([{ title: 'x' }]),
      metadata([row('x', { visibility: 'PUBLIC' })]),
      metadata([row('x')], { folderId: 5 }),
      metadata([row('x'), row('y')]),
    ];
    for (const value of malformed)
      await expectDenied(400, 'MSG01', () => publishRaw([pdf()], value));
    await expectDenied(400, 'MSG01', () => publishRaw([], metadata([])));
    await expectDenied(400, 'MSG88', () =>
      publishRaw(
        Array.from({ length: 11 }, () => pdf()),
        metadata([]),
      ),
    );
    for (const [documentType, code] of [
      [undefined, 'MSG01'],
      [null, 'MSG01'],
      ['  ', 'MSG01'],
      ['MEMO', 'MSG06'],
      [7, 'MSG06'],
    ] as const) {
      await expect(
        publishRaw([pdf()], metadata([row('x', { documentType })])),
      ).rejects.toMatchObject({
        status: 400,
        code,
        fieldErrors: [{ field: 'documents[0].documentType', code }],
      });
    }
    await expectDenied(404, 'MSG04', () =>
      publishRaw([pdf()], metadata([row('x')], { folderId: UNKNOWN })),
    );
    await expectDenied(400, 'MSG01', () => publishRaw([pdf()], metadata([row('  ')])));
    await expectDenied(400, 'MSG02', () => publishRaw([pdf()], metadata([row('x'.repeat(201))])));
    await expectDenied(
      409,
      'MSG84',
      () => publishRaw([pdf()], metadata([row('vpn CONNECTION guide')], { folderId: VPN })),
      () => publishRaw([pdf('a.pdf'), pdf('b.pdf')], metadata([row('Same'), row('same')])),
    );
    await expectDenied(400, 'MSG90', () =>
      publishRaw([pdf('encrypted.pdf')], metadata([row('Locked')])),
    );
    // Without a folderId the document goes to the Space root; metadata may arrive as a file part.
    await publishRaw([docx()], new File([metadata([row('Root guide')])], 'metadata.json'));
    await publishRaw([pdf()], metadata([row('Nested guide')], { folderId: GUIDES }));
    expect((await listWikiDocuments(IT)).map((item) => item.title)).toContain('Root guide');
    expect(
      (await listWikiDocuments(IT, { folderId: GUIDES })).map((item) => item.folderName),
    ).toEqual(['Guides']);
  });

  it('AC-002.18 AC-002.25 AC-005.13 AC-005.14 AC-005.15 AC-005.16 AC-006.11 AC-006.12 AC-006.13 searches within viewable documents, guards trash actions by role, renames a restored title again until it is free, and validates grants and revokes', async () => {
    as('employee');
    await expectDenied(
      400,
      'MSG01',
      () => searchWikiDocuments({ q: '  ' }),
      () => http('/api/v1/wiki/documents/search'),
    );
    await expectDenied(400, 'MSG02', () => searchWikiDocuments({ q: 'x'.repeat(201) }));
    expect((await searchWikiDocuments({ q: 'VPN' })).map((item) => item.documentId)).toEqual([
      VPN_GUIDE,
    ]);
    await expectDenied(
      404,
      'MSG110',
      () => getWikiDocument(UNKNOWN),
      () => getWikiDocument(SUPPORT),
    );
    as('km');
    expect((await searchWikiDocuments({ q: 'vpn' })).map((item) => item.documentId)).toEqual([
      VPN_GUIDE,
      SUPPORT,
    ]);
    expect(await listWikiSpaces()).toMatchObject([
      { spaceId: IT, accessLevel: 'KNOWLEDGE_MANAGER' },
    ]);
    // Trash actions are guarded by role, and a restored title is renamed again until it is free.
    as('employee');
    await expectDenied(
      403,
      'MSG08',
      () => trashWikiDocument(VPN_GUIDE),
      () => trashWikiDocument(HANDBOOK),
    );
    await expectDenied(
      404,
      'MSG110',
      () => trashWikiDocument(SUPPORT),
      () => trashWikiDocument(UNKNOWN),
    );
    as('tr');
    await expectDenied(403, 'MSG08', () => trashWikiDocument(SUPPORT));
    as('km');
    await expectDenied(
      404,
      'MSG110',
      () => restoreWikiDocument(VPN_GUIDE),
      () => deleteWikiDocumentPermanently(SUPPORT),
      () => deleteWikiDocumentPermanently(UNKNOWN),
    );
    await trashWikiDocument(VPN_GUIDE);
    await trashWikiDocument(SUPPORT);
    expect((await listWikiTrash(IT)).map((item) => item.documentId).sort()).toEqual([
      VPN_GUIDE,
      SUPPORT,
    ]);
    await expectDenied(404, 'MSG110', () => trashWikiDocument(VPN_GUIDE));
    as('employee');
    await expectDenied(
      404,
      'MSG110',
      () => restoreWikiDocument(VPN_GUIDE),
      () => deleteWikiDocumentPermanently(VPN_GUIDE),
    );
    as('km');
    // The title is taken twice over while the original sits in the trash.
    await publishRaw(
      [pdf('a.pdf'), pdf('b.pdf')],
      metadata([row('VPN connection guide'), row('VPN connection guide (restored)')], {
        folderId: VPN,
      }),
    );
    expect(await restoreWikiDocument(VPN_GUIDE)).toEqual({
      title: 'VPN connection guide (restored 2)',
      renamed: true,
    });
    expect(await listWikiTrash(IT)).toMatchObject([{ documentId: SUPPORT }]);
    await deleteWikiDocumentPermanently(SUPPORT);
    await expectDenied(404, 'MSG110', () => getWikiDocument(SUPPORT));
    // Grants are validated and not repeated, and permissions are revoked in a Space without stored ones.
    as('km');
    await expectDenied(400, 'MSG01', () =>
      grantWikiPermissions(IT, { departmentIds: [], userIds: [] }),
    );
    await expectDenied(
      404,
      'MSG04',
      () => grantWikiPermissions(IT, { departmentIds: [UNKNOWN], userIds: [] }),
      () => grantWikiPermissions(IT, { departmentIds: [IT_DEPARTMENT], userIds: [] }),
      () => grantWikiPermissions(IT, { departmentIds: [], userIds: [UNKNOWN] }),
    );
    await grantWikiPermissions(IT, { departmentIds: [], userIds: [LAN] });
    await grantWikiPermissions(IT, { departmentIds: [HR_DEPARTMENT], userIds: [LAN] });
    await grantWikiPermissions(IT, { departmentIds: [HR_DEPARTMENT], userIds: [LAN] });
    const granted = await getWikiSpaceSettings(IT);
    expect(granted.departments.map((item) => item.name)).toEqual(['HR']);
    expect(granted.users.map((item) => item.fullName)).toEqual(['Nguyễn Văn Bình', 'Trần Thị Lan']);
    expect(await listWikiPermissionCandidates(IT)).toEqual({ departments: [], users: [] });
    // HR has no stored permissions yet.
    as('pm-km');
    const empty = await getWikiSpaceSettings(HR);
    expect(empty).toMatchObject({ departments: [], users: [], ownDepartment: { name: 'HR' } });
    expect((await listWikiPermissionCandidates(HR)).departments).toEqual([
      { departmentId: IT_DEPARTMENT, name: 'IT' },
    ]);
    await grantWikiPermissions(HR, { departmentIds: [IT_DEPARTMENT], userIds: [LAN] });
    const stored = await getWikiSpaceSettings(HR);
    const permissionIds = [...stored.departments, ...stored.users].map((item) => item.permissionId);
    expect(permissionIds).toHaveLength(2);
    for (const permissionId of permissionIds) await revokeWikiPermission(permissionId);
    expect(await getWikiSpaceSettings(HR)).toMatchObject({ departments: [], users: [] });
  });
});
