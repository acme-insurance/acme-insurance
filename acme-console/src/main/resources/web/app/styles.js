import { css } from 'lit';

/**
 * Shared style fragments. They read the custom properties of hadronic.css and hold no colour or font name.
 */
export const pillButton = css`
  .pill-button {
    display: inline-flex;
    align-items: center;
    gap: .5rem;
    padding: .55rem 1.2rem;
    border: 1px solid var(--accent-dim);
    border-radius: 999px;
    background: transparent;
    color: var(--accent);
    font-family: var(--font-body);
    font-size: .95rem;
    text-decoration: none;
    cursor: pointer;
  }
  .pill-button:hover {
    background: var(--accent-glow);
    border-color: var(--accent);
  }
`;

export const statusPill = css`
  .status-pill {
    display: inline-block;
    padding: .15rem .7rem;
    border: 1px solid var(--hairline-strong);
    border-radius: 999px;
    color: var(--ink-dim);
    font-family: var(--font-mono);
    font-size: .75rem;
    text-transform: uppercase;
  }
`;

export const tag = css`
  .tag {
    display: inline-block;
    padding: .1rem .5rem;
    border: 1px solid var(--hairline);
    border-radius: 4px;
    color: var(--ink-dim);
    font-family: var(--font-mono);
    font-size: .75rem;
  }
`;

export const sectionLabel = css`
  .section-label {
    display: flex;
    gap: .75rem;
    font-family: var(--font-mono);
    font-size: .75rem;
    letter-spacing: .08em;
    text-transform: uppercase;
    color: var(--ink-faint);
  }
  .section-label .number {
    color: var(--accent);
  }
`;

export const panel = css`
  .panel {
    padding: 1.5rem;
    border: 1px solid var(--hairline);
    border-radius: 12px;
    background: var(--bg-panel);
  }
`;
