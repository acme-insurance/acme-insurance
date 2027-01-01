import { LitElement, html, css } from 'lit';
import { panel, pillButton, sectionLabel } from './styles.js';
import { buildDecisionBody, parseAmount } from './amount.js';
import { adjusterField, suggestedAmount, waitsForAdjuster } from './adjuster.js';
import './acme-proposal-cards.js';
import { FORBIDDEN_MESSAGE, isForbidden } from './api.js';

/**
 * Screen 04: the adjuster approves or rejects one claim. An approval needs an amount in euros, a rejection has none.
 * The adjuster name and the rationale are always required. The form posts nothing until it is valid, and says why.
 * After a successful post it opens the ripple screen of the claim.
 */
export class AcmeDecisionForm extends LitElement {
  static properties = {
    claimId: { attribute: 'claim-id' },
    _claim: { state: true },
    _me: { state: true },
    _loadError: { state: true },
    _outcome: { state: true },
    _problems: { state: true },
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
      fieldset {
        border: 0;
        padding: 0;
        display: flex;
        gap: 1.5rem;
        color: var(--ink);
      }
      .message {
        color: var(--ink-dim);
      }
      .description {
        max-width: 48rem;
        color: var(--ink-body);
      }
      ul {
        margin: 0;
        padding-left: 1.2rem;
        color: var(--ink-dim);
      }
    `,
  ];

  constructor() {
    super();
    this._outcome = 'APPROVED';
    this._problems = [];
    this._sending = false;
  }

  updated(changed) {
    if (changed.has('claimId')) {
      this._load(this.claimId);
    }
  }

  connectedCallback() {
    super.connectedCallback();
    this._loadMe();
  }

  async _loadMe() {
    try {
      const response = await fetch('/me');
      this._me = response.ok ? await response.json() : undefined;
    } catch {
      this._me = undefined;
    }
  }

  async _load(claimId) {
    this._claim = undefined;
    this._loadError = undefined;
    try {
      const response = await fetch(`/api/claims/claims/${encodeURIComponent(claimId)}`);
      if (this.claimId !== claimId) {
        return;
      }
      if (isForbidden(response)) {
        this._loadError = FORBIDDEN_MESSAGE;
        return;
      }
      if (!response.ok) {
        this._loadError = response.status === 404 ? 'Claim not found' : `Claims answered ${response.status}`;
        return;
      }
      this._claim = await response.json();
    } catch {
      if (this.claimId === claimId) {
        this._loadError = 'Claims did not answer';
      }
    }
  }

  _field(name) {
    return this.renderRoot.querySelector(`[name=${name}]`)?.value.trim() ?? '';
  }

  /** Returns the request to post, or the list of reasons it cannot be posted. */
  _validate() {
    const problems = [];
    const adjuster = this._field('adjuster');
    const rationale = this._field('rationale');
    if (!adjuster) {
      problems.push('Enter your name');
    }
    if (!rationale) {
      problems.push('Enter the rationale of the decision');
    }
    const request = { outcome: this._outcome, adjuster, rationale };
    let amount;
    if (this._outcome === 'APPROVED') {
      amount = parseAmount(this._field('amount'));
      if (amount.error) {
        problems.push(amount.error);
      }
    }
    return { problems, request, amountJson: amount?.json };
  }

  async _submit(event) {
    event.preventDefault();
    const { problems, request, amountJson } = this._validate();
    this._problems = problems;
    if (problems.length) {
      return;
    }
    this._sending = true;
    try {
      const response = await fetch(`/api/claims/claims/${encodeURIComponent(this.claimId)}/decision`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: buildDecisionBody(request, amountJson),
      });
      if (isForbidden(response)) {
        this._problems = [FORBIDDEN_MESSAGE];
        return;
      }
      if (!response.ok) {
        this._problems = [`Claims refused the decision (${response.status})`];
        return;
      }
      window.location.hash = `#/claim/${encodeURIComponent(this.claimId)}/ripple`;
    } catch (error) {
      this._problems = ['Claims did not answer'];
    } finally {
      this._sending = false;
    }
  }

  render() {
    return html`
      <div class="section-label"><span class="number">04</span><span>Decision</span></div>
      <h2>Decide the claim</h2>
      ${this._body()}
    `;
  }

  _body() {
    if (this._loadError) {
      return html`<p class="message">${this._loadError}</p>`;
    }
    if (!this._claim) {
      return html`<p class="message">Loading the claim...</p>`;
    }
    const { status, description, proposal } = this._claim;
    return html`
      <p class="description">${description}</p>
      <acme-proposal-cards .proposal=${proposal}></acme-proposal-cards>
      ${waitsForAdjuster(status)
        ? this._form()
        : html`<p class="message">This claim does not wait for an adjuster. Its status is ${status}.</p>`}
    `;
  }

  _form() {
    return html`
      <form class="panel" @submit=${this._submit} novalidate>
        <fieldset>
          <label>
            <input type="radio" name="outcome" value="APPROVED" ?checked=${this._outcome === 'APPROVED'}
              @change=${() => (this._outcome = 'APPROVED')} />
            Approve
          </label>
          <label>
            <input type="radio" name="outcome" value="REJECTED" ?checked=${this._outcome === 'REJECTED'}
              @change=${() => (this._outcome = 'REJECTED')} />
            Reject
          </label>
        </fieldset>
        ${this._outcome === 'APPROVED'
          ? html`<label>Amount in euros
              <input name="amount" inputmode="decimal" .value=${suggestedAmount(this._claim)} />
            </label>`
          : ''}
        <label>Adjuster
          <input name="adjuster" maxlength="200" .value=${adjusterField(this._me).value}
            ?readonly=${adjusterField(this._me).readOnly} />
        </label>
        <label>Rationale <textarea name="rationale" rows="4" maxlength="2000"></textarea></label>
        ${this._problems.length
          ? html`<ul>${this._problems.map((problem) => html`<li>${problem}</li>`)}</ul>`
          : ''}
        <button class="pill-button" type="submit" ?disabled=${this._sending}>Send the decision</button>
      </form>
    `;
  }
}

customElements.define('acme-decision-form', AcmeDecisionForm);
