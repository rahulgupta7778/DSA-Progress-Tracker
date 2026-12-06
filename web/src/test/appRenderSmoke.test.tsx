import { act } from 'react';
import { createRoot } from 'react-dom/client';
import { describe, expect, it } from 'vitest';
import App from '../App';
import { ErrorBoundary } from '../components/ErrorBoundary';

describe('App boot smoke test', () => {
  it('mounts the root App visibly without throwing or showing a blank screen', async () => {
    const container = document.createElement('div');
    document.body.appendChild(container);
    const root = createRoot(container);

    await act(async () => {
      root.render(
        <ErrorBoundary>
          <App />
        </ErrorBoundary>,
      );
    });

    expect(container.textContent).toContain('DSA Tracker');
    expect(container.textContent).toContain('Sign In');

    await act(async () => {
      root.unmount();
    });
    container.remove();
  });
});
