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

describe('dismissAcknowledgement', () => {
  it('closes only the dialog of that message code and resolves its promise', async () => {
    renderHost();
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

  it('does nothing when no dialog of that code is open', () => {
    renderHost();
    expect(() => dismissAcknowledgement('MSG07')).not.toThrow();
  });
});

describe('showMessage', () => {
  it('skips only the MSG07 toast while its dialog is open (BUG-201)', async () => {
    renderHost();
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

  it('shows the MSG07 toast when no dialog was opened (BUG-201)', async () => {
    renderHost();
    act(() => showMessage('MSG07'));
    expect(await screen.findByText(msg('MSG07'))).toBeInTheDocument();
  });

  it.each(['MSG119', 'MSG120'] as const)(
    'AC-011.5 never shows %s as a toast (the site page is the only place)',
    (code) => {
      renderHost();
      act(() => showMessage(code));
      expect(screen.queryByText(msg(code))).not.toBeInTheDocument();
    },
  );

  it('shows another code as a toast', async () => {
    renderHost();
    act(() => showMessage('MSG06'));
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
  });
});
