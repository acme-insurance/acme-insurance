import { LitElement, html, css } from 'lit';
import { payableLabel } from './adjuster.js';
import { panel, sectionLabel, statusPill, tag } from './styles.js';
import { FORBIDDEN_MESSAGE, isForbidden } from './api.js';

/**
 * Screen 03: the claims that wait for an adjuster. Each row shows the payable amount in euros, the fraud level, the
 * value tier and the routing reasons as tags. A row opens the decision form of its claim.
 */
export class AcmeAdjusterInbox extends LitElement {
  static properties = {
    _claims: { state: true },
    _error: { state: true },
  };

  static styles = [
    panel,
    sectionLabel,
    statusPill,
    tag,
    css`
      :host {
        display: block;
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
        gap: 1rem;
      }
      a {
        display: grid;
        grid-template-columns: 1fr auto auto auto;
        gap: 1rem;
        align-items: center;
        padding: 1rem 1.5rem;
        border: 1px solid var(--hairline);
        border-radius: 12px;
        background: var(--bg-panel);
        color: var(--ink);
        text-decoration: none;
      }
      a:hover {
        border-color: var(--accent);
      }
      .amount {
        font-family: var(--font-mono);
      }
      .tags {
        display: flex;
        flex-wrap: wrap;
        gap: .4rem;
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
      const response = await fetch('/api/claims/adjuster/claims?page=0');
      if (isForbidden(response)) {
        this._error = FORBIDDEN_MESSAGE;
        return;
      }
      if (!response.ok) {
        throw new Error(`The queue answered ${response.status}`);
      }
      this._claims = await response.json();
    } catch (error) {
      this._error = 'The queue could not be loaded';
    }
  }

  _renderClaim(claim) {
    return html`
      <li>
        <a href="#/adjuster/${claim.id}">
          <span class="amount">${payableLabel(claim.payableAmount)}</span>
          <span class="status-pill">Fraud ${claim.fraudLevel ?? 'n/a'}</span>
          <span class="status-pill">Tier ${claim.valueTier ?? 'n/a'}</span>
          <span class="tags">
            ${claim.routingReasons.map((reason) => html`<span class="tag">${reason}</span>`)}
          </span>
        </a>
      </li>
    `;
  }

  _renderList() {
    if (this._error) {
      return html`<p class="error">${this._error}</p>`;
    }
    if (!this._claims) {
      return html`<p class="empty">Loading</p>`;
    }
    if (!this._claims.length) {
      return html`<p class="empty">No claim waits for an adjuster</p>`;
    }
    return html`<ul>${this._claims.map((claim) => this._renderClaim(claim))}</ul>`;
  }

  render() {
    return html`
      <div class="section-label"><span class="number">03</span><span>Adjuster review</span></div>
      <h2>Claims waiting for an adjuster</h2>
      ${this._renderList()}
    `;
  }
}

customElements.define('acme-adjuster-inbox', AcmeAdjusterInbox);
