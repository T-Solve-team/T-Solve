import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { AppProviders } from '@/app/providers/AppProviders';
import { renderWithProviders } from '@/test/render';
import { FileDropzone } from './FileDropzone';

function fileInput(): HTMLInputElement {
  const input = document.querySelector<HTMLInputElement>('input[type="file"]');
  if (!input) throw new Error('no file input');
  return input;
}

describe('FileDropzone', () => {
  it('hands the whole selection to onAdd once without keeping a list, and accepts nothing while disabled (BUG-276)', async () => {
    const user = userEvent.setup();
    const onAdd = vi.fn<(files: File[]) => void>();
    const { rerender, queryClient } = renderWithProviders(
      <FileDropzone label="Files" accept=".pdf,.docx" hint="PDF or DOCX." onAdd={onAdd} />,
    );
    const files = [new File(['a'], 'a.pdf'), new File(['b'], 'b.docx')];

    await user.upload(fileInput(), files);

    expect(onAdd).toHaveBeenCalledTimes(1);
    expect(onAdd.mock.calls[0]?.[0].map((file) => file.name)).toEqual(['a.pdf', 'b.docx']);
    expect(screen.getByText('PDF or DOCX.')).toBeInTheDocument();
    expect(screen.queryByText('a.pdf')).not.toBeInTheDocument();

    onAdd.mockClear();
    rerender(
      <AppProviders queryClient={queryClient}>
        <FileDropzone label="Files" accept=".pdf" hint="PDF." disabled onAdd={onAdd} />
      </AppProviders>,
    );
    await user.upload(fileInput(), new File(['c'], 'c.pdf'));
    expect(onAdd).not.toHaveBeenCalled();
  });
});
