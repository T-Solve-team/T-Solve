import { isPlatformConsoleHost } from './host';

describe('isPlatformConsoleHost', () => {
  it('AC-013.1 edge 30 treats admin hosts as Platform Console, lower-cased and ignoring one trailing dot', () => {
    for (const host of [
      'admin.tsolve.io.vn',
      'admin.localhost',
      'admin',
      'ADMIN.localhost',
      'Admin.Tsolve.io.vn',
      'admin.localhost.',
      'ADMIN.localhost.',
    ]) {
      expect(isPlatformConsoleHost(host), host).toBe(true);
    }
  });

  it('AC-013.2 edge 30 treats non-admin hosts as Workspace hosts and a trailing dot never adds a label', () => {
    for (const host of [
      'localhost',
      'acme.tsolve.io.vn',
      'acme.localhost',
      'login.tsolve.io.vn',
      'tsolve.io.vn',
      'administrator.localhost',
      'myadmin.localhost',
      'acme.admin.localhost',
      '',
      'acme.localhost.',
    ]) {
      expect(isPlatformConsoleHost(host), host).toBe(false);
    }
  });
});
