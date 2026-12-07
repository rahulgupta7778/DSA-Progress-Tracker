import { act } from 'react';
import { createRoot } from 'react-dom/client';
import { MemoryRouter } from 'react-router-dom';
import { describe, expect, it } from 'vitest';
import { AndroidReleaseProvider } from '../context/AndroidReleaseContext';
import { ThemeProvider } from '../context/ThemeContext';
import {
  AUTHENTIC_DIFFICULTY_COUNTS,
  AUTHENTIC_PHASES,
  AUTHENTIC_ROADMAP_TOTAL_PHASES,
  AUTHENTIC_ROADMAP_TOTAL_PROBLEMS,
  AUTHENTIC_ROADMAP_TOTAL_TOPICS,
} from '../domain/roadmapOverviewData';
import { LandingPage } from '../pages/LandingPage';

describe('Web Landing Page & Authentic Curriculum Metadata', () => {
  it('keeps authentic phase and difficulty counts consistent with the 502-problem workbook', () => {
    expect(AUTHENTIC_PHASES.length).toBe(AUTHENTIC_ROADMAP_TOTAL_PHASES);
    expect(AUTHENTIC_PHASES.reduce((sum, p) => sum + p.problemCount, 0)).toBe(
      AUTHENTIC_ROADMAP_TOTAL_PROBLEMS,
    );
    expect(AUTHENTIC_PHASES.reduce((sum, p) => sum + p.topicCount, 0)).toBe(
      AUTHENTIC_ROADMAP_TOTAL_TOPICS,
    );
    expect(AUTHENTIC_DIFFICULTY_COUNTS.reduce((sum, d) => sum + d.count, 0)).toBe(
      AUTHENTIC_ROADMAP_TOTAL_PROBLEMS,
    );
  });

  it('renders hero, authentic curriculum blueprint, 9 phases, CTAs, and developer credit', async () => {
    const container = document.createElement('div');
    document.body.appendChild(container);
    const root = createRoot(container);

    await act(async () => {
      root.render(
        <ThemeProvider>
          <AndroidReleaseProvider>
            <MemoryRouter>
              <LandingPage />
            </MemoryRouter>
          </AndroidReleaseProvider>
        </ThemeProvider>,
      );
    });

    const text = container.textContent ?? '';
    expect(text).toContain('DSA Tracker');
    expect(text).toContain('Master Data Structures & Algorithms');
    expect(text).toContain('502 Problems');
    expect(text).toContain('PHASE 1 : FUNDAMENTALS & LINEAR DATA STRUCTURES');
    expect(text).toContain('PHASE 9 : EXHAUSTIVE SEARCH & OPTIMISATION');
    expect(text).toContain('Sign In');
    expect(text).toContain('Create Account');
    expect(text).toContain('Developed by Rahul Gupta');

    await act(async () => {
      root.unmount();
    });
    container.remove();
  });
});
