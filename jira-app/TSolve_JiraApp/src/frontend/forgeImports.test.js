// BUG-623: the other tests replace the Forge packages with stand-ins (test/forge-react.jsx and jest.mock), so a
// component that the installed package does not have still works there, but in Jira it is undefined and React removes
// the whole screen. These tests compare what the screens import, and what the stand-in offers, with the real packages.
const fs = require('fs');
const path = require('path');
const { parseSync } = require('@babel/core');

const APP = path.join(__dirname, '..', '..');
const PACKAGES = ['@forge/react', '@forge/bridge', '@forge/jira-bridge'];

// The full path goes around the stand-in that jest.config.js puts in place of @forge/react.
const loadInstalled = (name) => jest.requireActual(path.join(APP, 'node_modules', name, 'out', 'index.js'));

/** Every source file of the screens, without the tests. */
function sourceFiles() {
  return fs
    .readdirSync(__dirname, { recursive: true })
    .filter((file) => /\.jsx?$/.test(file) && !/\.test\.jsx?$/.test(file))
    .map((file) => path.join(__dirname, file));
}

/** The names `file` imports (or re-exports) from `packageName`; "*" stands for the whole package. */
function importedNames(file, packageName) {
  const { program } = parseSync(fs.readFileSync(file, 'utf8'), {
    filename: file,
    babelrc: false,
    configFile: false,
    parserOpts: { plugins: ['jsx'] },
  });
  return program.body
    .filter((statement) => statement.source?.value === packageName)
    .flatMap((statement) => statement.specifiers ?? [{ type: 'ExportAllDeclaration' }])
    .map((specifier) => {
      if (specifier.type === 'ImportDefaultSpecifier') return 'default';
      if (specifier.type === 'ImportSpecifier') return specifier.imported.name;
      if (specifier.type === 'ExportSpecifier') return specifier.local.name;
      return '*'; // Not a real export, so the test fails: import by name, or this test cannot check it.
    });
}

describe('Forge packages', () => {
  // The packages refuse to load outside Jira, where this bridge is missing. Nothing here calls it.
  beforeAll(() => {
    globalThis.__bridge = { callBridge: jest.fn() };
  });
  afterAll(() => {
    delete globalThis.__bridge;
  });

  it.each(PACKAGES)('BUG-623 the screens import from %s only what the installed package exports', (packageName) => {
    const installed = loadInstalled(packageName);
    const imports = sourceFiles().flatMap((file) =>
      importedNames(file, packageName).map((name) => ({ file: path.relative(APP, file), name })),
    );

    expect(imports).not.toHaveLength(0); // The search itself works.
    expect(imports.filter(({ name }) => installed[name] === undefined)).toEqual([]);
  });

  it('BUG-623 the @forge/react stand-in of the tests offers only what the installed package exports', () => {
    const installed = loadInstalled('@forge/react');
    const standIn = Object.keys(jest.requireActual('../../test/forge-react.jsx'));

    expect(standIn).toContain('Text');
    expect(standIn.filter((name) => installed[name] === undefined)).toEqual([]);
  });
});
