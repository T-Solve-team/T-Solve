import { App } from 'antd';
import { act, render, screen, waitFor } from '@testing-library/react';
import { dismissAcknowledgement, MessageHost, msg, showAcknowledgement, showMessage } from '.';

function renderHost() {
  return render(
    <App>
      <MessageHost />
    </App>,
  );
}

describe('messages host and display', () => {
  it('warns and skips without throwing when MessageHost is not mounted', async () => {
    const warn = vi.spyOn(console, 'warn').mockImplementation(() => undefined);
    try {
      showMessage('MSG06');
      await expect(showAcknowledgement('MSG07')).resolves.toBeUndefined();
      expect(warn).toHaveBeenCalledTimes(2);
    } finally {
      warn.mockRestore();
    }
  });

  it('dismissAcknowledgement closes only the dialog of that code, resolves its promise and ignores closed codes', async () => {
    renderHost();
    expect(() => dismissAcknowledgement('MSG07')).not.toThrow();

    let closed07 = false;
    let closed08 = false;
    act(() => {
      void showAcknowledgement('MSG07').then(() => (closed07 = true));
      void showAcknowledgement('MSG08').then(() => (closed08 = true));
    });
    await waitFor(() => expect(screen.getAllByRole('dialog')).toHaveLength(2));

    act(() => dismissAcknowledgement('MSG07'));

    await waitFor(() => expect(screen.getAllByRole('dialog')).toHaveLength(1));
    expect(screen.getByRole('dialog')).toHaveTextContent(msg('MSG08'));
    expect(closed07).toBe(true);
    expect(closed08).toBe(false);
  });

  it('AC-011.5 skips only the MSG07 toast while its dialog is open (BUG-201), shows MSG07 without a dialog and never shows MSG119 or MSG120 as toasts', async () => {
    renderHost();

    for (const code of ['MSG119', 'MSG120'] as const) {
      act(() => showMessage(code));
      expect(screen.queryByText(msg(code))).not.toBeInTheDocument();
    }

    act(() => {
      void showAcknowledgement('MSG07');
    });
    expect(await screen.findByRole('dialog')).toHaveTextContent(msg('MSG07'));

    act(() => {
      showMessage('MSG07');
      showMessage('MSG06');
    });
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    expect(
      screen.getAllByText(msg('MSG07')).filter((el) => !el.closest('[role="dialog"]')),
    ).toHaveLength(0);

    act(() => dismissAcknowledgement('MSG07'));
    await waitFor(() => expect(screen.queryByText(msg('MSG07'))).not.toBeInTheDocument());
    act(() => showMessage('MSG07'));
    expect(await screen.findByText(msg('MSG07'))).toBeInTheDocument();
  });
});
