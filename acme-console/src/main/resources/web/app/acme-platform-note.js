import { LitElement, html, css } from 'lit';
import { sectionLabel } from './styles.js';
import { changedWarning, delegation, traceLink } from './audit.js';

const FIXED_NOTES = [
  'Outbox: events to other applications are stored in the same transaction as the decision.',
  'Timeouts: every call to the language model has a timeout.',
];

/**
 * Side panel that lists the audit entries of a claim, grouped by actor, oldest first.
 * The claim id is the {@code claimId} property. It fetches the audit trail only while connected, so the
 * shell adds it to the page only when the "Show the platform" toggle is on.
 */
export class AcmePlatformNote extends LitElement {
  static properties = {
    claimId: { type: String, attribute: 'claim-id' },
    _entries: { state: true },
    _error: { state: true },
    _traceUrl: { state: true },
  };

  static styles = [
    sectionLabel,
    css`
      :host {
        display: block;
        padding: 1rem 1.25rem;
        border: 1px solid var(--hairline);
        background: var(--bg-raise);
        color: var(--ink-body);
      }
      h2 {
        margin: 0 0 .75rem;
        font-family: var(--font-display);
        font-size: 1.1rem;
        color: var(--ink);
      }
      h3 {
        margin: 1rem 0 .25rem;
        font-family: var(--font-mono);
        font-size: .8rem;
        color: var(--accent);
      }
      ul {
        margin: 0;
        padding: 0;
        list-style: none;
      }
      li {
        margin-bottom: .5rem;
      }
      time {
        color: var(--ink-faint);
        font-family: var(--font-mono);
        font-size: .75rem;
      }
      pre {
        margin: .15rem 0 0;
        white-space: pre-wrap;
        overflow-wrap: anywhere;
        font-family: var(--font-mono);
        font-size: .75rem;
        color: var(--ink-dim);
      }
      a {
        color: var(--accent);
      }
      .warning {
        margin: .15rem 0 0;
        color: var(--accent);
        font-weight: 600;
      }
      .message {
        color: var(--ink-dim);
      }
    `,
  ];

  connectedCallback() {
    super.connectedCallback();
    this.#load();
  }

  updated(changed) {
    if (changed.has('claimId') && this.isConnected && this.claimId !== this.#loadedFor) {
      this.#load();
    }
  }

  #loadedFor;

  async #load() {
    this.#loadedFor = this.claimId;
    this._entries = undefined;
    this._error = undefined;
    if (!this.claimId) {
      return;
    }
    const claimId = this.claimId;
    try {
      this._traceUrl = await this.#loadTraceUrl();
      const response = await fetch(`/api/claims/claims/${encodeURIComponent(claimId)}/audit`);
      if (!response.ok) {
        throw new Error(`Claims answered ${response.status}`);
      }
      const entries = await response.json();
      if (claimId === this.claimId) {
        this._entries = entries;
      }
    } catch (e) {
      if (claimId === this.claimId) {
        this._error = e.message;
      }
    }
  }

  async #loadTraceUrl() {
    try {
      const response = await fetch('/page-config');
      return response.ok ? (await response.json()).traceUrl : undefined;
    } catch {
      return undefined;
    }
  }

  static groupByActor(entries) {
    const sorted = [...entries].sort((a, b) => Date.parse(a.recordedAt) - Date.parse(b.recordedAt));
    const groups = new Map();
    for (const entry of sorted) {
      if (!groups.has(entry.actor)) {
        groups.set(entry.actor, []);
      }
      groups.get(entry.actor).push(entry);
    }
    return groups;
  }

  static formatDetails(details) {
    if (!details) {
      return '';
    }
    try {
      return JSON.stringify(JSON.parse(details), null, 2);
    } catch {
      return details;
    }
  }

  #trace(entry) {
    const href = traceLink(entry, this._traceUrl);
    return href ? html`<a href=${href} target="_blank" rel="noopener noreferrer">Open the trace</a>` : '';
  }

  #entries() {
    if (this._error) {
      return html`<p class="message">${this._error}</p>`;
    }
    if (!this._entries) {
      return html`<p class="message">Loading the audit trail...</p>`;
    }
    if (this._entries.length === 0) {
      return html`<p class="message">No audit entries yet.</p>`;
    }
    return [...AcmePlatformNote.groupByActor(this._entries)].map(
      ([actor, entries]) => html`
        <h3>${actor}</h3>
        <ul>
          ${entries.map(
            (entry) => html`
              <li>
                <span>${entry.action}</span>
                <time datetime=${entry.recordedAt}>${new Date(entry.recordedAt).toLocaleTimeString()}</time>
                ${delegation(entry) ? html`<span class="delegation">${delegation(entry)}</span>` : ''}
                ${changedWarning(entry) ? html`<p class="warning" role="alert">${changedWarning(entry)}</p>` : ''}
                ${this.#trace(entry)}
                <pre>${AcmePlatformNote.formatDetails(entry.details)}</pre>
              </li>
            `,
          )}
        </ul>
      `,
    );
  }

  render() {
    return html`
      <h2>What the platform did</h2>
      ${this.#entries()}
      <h3>Always on</h3>
      <ul>
        ${FIXED_NOTES.map((note) => html`<li>${note}</li>`)}
      </ul>
    `;
  }
}

customElements.define('acme-platform-note', AcmePlatformNote);
