import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { AppProviders } from '@/app/providers/AppProviders';
import { msg } from '@/shared/messages';
import { renderWithProviders } from '@/test/render';
import { EvidenceUpload, type EvidenceUploadValue } from './EvidenceUpload';

const TEN_MB = 10 * 1024 * 1024;

function file(name: string, size?: number) {
  const value = new File(['contents'], name);
  if (size !== undefined) Object.defineProperty(value, 'size', { value: size });
  return value;
}

function input(): HTMLInputElement {
  const element = document.querySelector<HTMLInputElement>('input[type="file"]');
  if (!element) throw new Error('no Evidence input');
  return element;
}

function ResettableField({ initialValue }: { initialValue: EvidenceUploadValue }) {
  const [value, setValue] = useState(initialValue);
  return (
    <>
      <EvidenceUpload value={value} onChange={setValue} />
      <button
        type="button"
        onClick={() =>
          setValue({ keptFiles: [{ id: 'kept', name: 'saved.pdf', size: 1 }], newFiles: [] })
        }
      >
        Reset
      </button>
    </>
  );
}

describe('EvidenceUpload', () => {
  it('states how many files, what size and which types it takes (BUG-808)', () => {
    renderWithProviders(<EvidenceUpload />);
    expect(
      screen.getByText(
        'At most 5 files, 10 MB each: .png, .jpg, .jpeg, .pdf, .docx, .xlsx, .txt, .log.',
      ),
    ).toBeInTheDocument();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('AC-006.22 AC-006.14 lists, validates, limits, removes and resets Evidence without uploading automatically', async () => {
    const user = userEvent.setup({ applyAccept: false });
    const fetchSpy = vi.spyOn(globalThis, 'fetch');
    const xhrSpy = vi.spyOn(XMLHttpRequest.prototype, 'open');
    renderWithProviders(
      <ResettableField
        initialValue={{ keptFiles: [{ id: 'kept', name: 'saved.pdf', size: 12 }], newFiles: [] }}
      />,
    );

    expect(input()).toHaveAttribute('accept', '.png,.jpg,.jpeg,.pdf,.docx,.xlsx,.txt,.log');
    await user.upload(input(), [file('photo.JPEG', TEN_MB), file('report.log')]);
    expect(await screen.findByText('photo.JPEG')).toBeInTheDocument();
    expect(screen.getByText('report.log')).toBeInTheDocument();
    expect(screen.getByText('saved.pdf')).toBeInTheDocument();
    await waitFor(() => expect(xhrSpy).not.toHaveBeenCalled());
    expect(fetchSpy).not.toHaveBeenCalled();

    for (const [name, size] of [
      ['program.exe', 1],
      ['huge.pdf', TEN_MB + 1],
    ] as const) {
      await user.upload(input(), file(name, size));
      expect(await screen.findByText(msg('MSG34', { file_name: name }))).toBeInTheDocument();
      expect(screen.queryByText(name)).not.toBeInTheDocument();
      expect(screen.getByText('photo.JPEG')).toBeInTheDocument();
    }

    await user.click(screen.getByRole('button', { name: 'Reset' }));
    expect(screen.queryByText(msg('MSG34', { file_name: 'huge.pdf' }))).not.toBeInTheDocument();

    await user.upload(
      input(),
      Array.from({ length: 5 }, (_, index) => file(`file-${index}.txt`)),
    );
    expect(await screen.findByText(msg('MSG72'))).toBeInTheDocument();
    expect(screen.getAllByRole('button', { name: /^Remove / })).toHaveLength(5);
    expect(screen.queryByText('file-4.txt')).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Remove file-0.txt' }));
    expect(screen.queryByText('file-0.txt')).not.toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Remove saved.pdf' }));
    expect(screen.queryByText('saved.pdf')).not.toBeInTheDocument();
    expect(screen.getByText('file-1.txt')).toBeInTheDocument();
  });

  it('AC-006.22 defaults to empty, shows a supplied error and disables adding and removing while disabled', () => {
    const { rerender, queryClient } = renderWithProviders(<EvidenceUpload />);
    expect(screen.getByText('Evidence')).toBeInTheDocument();
    expect(screen.queryAllByRole('button', { name: /^Remove / })).toHaveLength(0);

    rerender(
      <AppProviders queryClient={queryClient}>
        <EvidenceUpload
          value={{ keptFiles: [{ id: 'kept', name: 'saved.txt', size: 1 }], newFiles: [] }}
          disabled
          error={msg('MSG72')}
        />
      </AppProviders>,
    );
    expect(screen.getByText(msg('MSG72'))).toBeInTheDocument();
    expect(input()).toBeDisabled();
    expect(screen.getByRole('button', { name: 'Remove saved.txt' })).toBeDisabled();
  });
});
