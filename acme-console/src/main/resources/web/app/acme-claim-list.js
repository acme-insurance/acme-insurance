import { LitElement, html, css } from 'lit';
import { sectionLabel, statusPill } from './styles.js';
import { FORBIDDEN_MESSAGE, isForbidden } from './api.js';

/**
 * The latest claims, as Claims returns them: the first page only. Each row opens the view of its claim.
 */
export class AcmeClaimList extends LitElement {
  static properties = {
    _claims: { state: true },
    _error: { state: true },
  };

  static styles = [
    sectionLabel,
    statusPill,
    css`
      :host {
        display: block;
        margin-top: 2rem;
      }
      h2 {
        margin: .5rem 0 1rem;
        font-family: var(--font-display);
        font-weight: 400;
        color: var(--ink);
      }
      ul {
        list-style: none;
        margin: 0;
        padding: 0;
        display: grid;
        gap: .75rem;
      }
      a {
        display: grid;
        grid-template-columns: 1fr auto auto;
        gap: 1rem;
        align-items: center;
        padding: .75rem 1.5rem;
        border: 1px solid var(--hairline);
        border-radius: 12px;
        background: var(--bg-panel);
        color: var(--ink);
        text-decoration: none;
      }
      a:hover {
        border-color: var(--accent);
      }
      .mono {
        font-family: var(--font-mono);
      }
      .empty,
      .error {
        color: var(--ink-faint);
      }
    `,
  ];

  async connectedCallback() {
    super.connectedCallback();
    try {
      const response = await fetch('/api/claims/claims?page=0');
      if (isForbidden(response)) {
        this._error = FORBIDDEN_MESSAGE;
        return;
      }
      if (!response.ok) {
        throw new Error(`Claims answered ${response.status}`);
      }
      this._claims = await response.json();
    } catch {
      this._error = 'The claims could not be loaded';
    }
  }

  _renderList() {
    if (this._error) {
      return html`<p class="error">${this._error}</p>`;
    }
    if (!this._claims) {
      return html`<p class="empty">Loading</p>`;
    }
    if (!this._claims.length) {
      return html`<p class="empty">No claim yet</p>`;
    }
    return html`
      <ul>
        ${this._claims.map(
          (claim) => html`
            <li>
              <a href="#/claim/${encodeURIComponent(claim.id)}">
                <span class="mono">${claim.policyNumber}</span>
                <span>${claim.incidentDate ?? ''}</span>
                <span class="status-pill">${claim.status}</span>
              </a>
            </li>
          `,
        )}
      </ul>
    `;
  }

  render() {
    return html`
      <div class="section-label"><span>Latest claims</span></div>
      <h2>Open a claim</h2>
      ${this._renderList()}
    `;
  }
}

customElements.define('acme-claim-list', AcmeClaimList);
