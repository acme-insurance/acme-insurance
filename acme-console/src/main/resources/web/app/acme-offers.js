import { LitElement, html, css } from 'lit';
import { repeat } from 'lit/directives/repeat.js';
import { panel, pillButton, sectionLabel } from './styles.js';

/**
 * Screen 06: the hail offers that wait for a sales rep. Each offer shows its text, the rationale of the agent and a
 * link to its claim. The sales rep approves or rejects it with a name and a reason, both required. A decided offer
 * leaves the list. When CRM answers 409, someone else decided the offer: the list is loaded again.
 */
export class AcmeOffers extends LitElement {
  static properties = {
    _offers: { state: true },
    _error: { state: true },
    _problems: { state: true },
    _notice: { state: true },
    _sending: { state: true },
  };

  static styles = [
    panel,
    pillButton,
    sectionLabel,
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
      ul.offers {
        list-style: none;
        margin: 0;
        padding: 0;
        display: grid;
        gap: 1rem;
      }
      form {
        display: grid;
        gap: 1rem;
        max-width: 36rem;
      }
      label {
        display: grid;
        gap: .3rem;
        color: var(--ink-faint);
      }
      input,
      textarea {
        padding: .5rem .75rem;
        border: 1px solid var(--hairline-strong);
        border-radius: 8px;
        background: var(--bg-raise);
        color: var(--ink);
        font-family: var(--font-body);
      }
      .actions {
        display: flex;
        gap: 1rem;
      }
      .rationale,
      .notice,
      .empty,
      .error,
      .problems {
        color: var(--ink-faint);
      }
      .problems {
        margin: 0;
        padding-left: 1.2rem;
      }
      a {
        color: var(--ink);
      }
    `,
  ];

  connectedCallback() {
    super.connectedCallback();
    this._problems = {};
    this._sending = false;
    this._load();
  }

  async _load() {
    try {
      const response = await fetch('/api/crm/offers?status=PROPOSED');
      if (!response.ok) {
        throw new Error(`CRM answered ${response.status}`);
      }
      this._offers = await response.json();
      this._error = undefined;
    } catch (error) {
      this._error = 'The offers could not be loaded';
    }
  }

  _setProblems(id, messages) {
    this._problems = { ...this._problems, [id]: messages };
  }

  async _decide(event, offer, outcome) {
    const form = event.target.closest('form');
    const salesRep = form.querySelector('[name=salesRep]').value.trim();
    const reason = form.querySelector('[name=reason]').value.trim();
    const problems = [];
    if (!salesRep) {
      problems.push('Enter your name');
    }
    if (!reason) {
      problems.push('Enter the reason of the decision');
    }
    this._setProblems(offer.id, problems);
    if (problems.length) {
      return;
    }
    this._sending = true;
    this._notice = undefined;
    try {
      const response = await fetch(`/api/crm/offers/${encodeURIComponent(offer.id)}/decision`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ outcome, salesRep, reason }),
      });
      if (response.status === 409) {
        await this._load();
        this._notice = 'Someone else already decided this offer. The list is up to date.';
      } else if (!response.ok) {
        this._setProblems(offer.id, [`CRM refused the decision (${response.status})`]);
      } else {
        this._offers = this._offers.filter((other) => other.id !== offer.id);
      }
    } catch (error) {
      this._setProblems(offer.id, ['CRM did not answer']);
    } finally {
      this._sending = false;
    }
  }

  _renderOffer(offer) {
    const problems = this._problems[offer.id] ?? [];
    return html`
      <li class="panel">
        <p>${offer.text}</p>
        <p class="rationale">${offer.rationale}</p>
        <p><a href="#/claim/${encodeURIComponent(offer.claimId)}">Open the claim</a></p>
        <form novalidate @submit=${(event) => event.preventDefault()}>
          <label>Sales rep <input name="salesRep" maxlength="200" /></label>
          <label>Reason <textarea name="reason" rows="3" maxlength="2000"></textarea></label>
          ${problems.length
            ? html`<ul class="problems">${problems.map((problem) => html`<li>${problem}</li>`)}</ul>`
            : ''}
          <div class="actions">
            <button class="pill-button" type="button" ?disabled=${this._sending}
              @click=${(event) => this._decide(event, offer, 'APPROVED')}>Approve</button>
            <button class="pill-button" type="button" ?disabled=${this._sending}
              @click=${(event) => this._decide(event, offer, 'REJECTED')}>Reject</button>
          </div>
        </form>
      </li>
    `;
  }

  _renderList() {
    if (this._error) {
      return html`<p class="error">${this._error}</p>`;
    }
    if (!this._offers) {
      return html`<p class="empty">Loading</p>`;
    }
    if (!this._offers.length) {
      return html`<p class="empty">No offer waits for a sales rep</p>`;
    }
    return html`<ul class="offers">${repeat(this._offers, (offer) => offer.id, (offer) => this._renderOffer(offer))}</ul>`;
  }

  render() {
    return html`
      <div class="section-label"><span class="number">06</span><span>Offers</span></div>
      <h2>Hail offers waiting for a sales rep</h2>
      ${this._notice ? html`<p class="notice" role="status">${this._notice}</p>` : ''}
      ${this._renderList()}
    `;
  }
}

customElements.define('acme-offers', AcmeOffers);
