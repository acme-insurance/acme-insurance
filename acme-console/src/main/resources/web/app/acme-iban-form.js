import { LitElement, html, css } from 'lit';
import { panel, pillButton } from './styles.js';

/**
 * Step 10 of a claim: the bank rejected the payment and the garage gives the right IBAN.
 * The claim id is the {@code claim-id} attribute and the rejection reason the {@code reason} property.
 * The IBAN stays in the field: it is not put in the URL, in browser storage or in a log.
 * After a successful post the form fires {@code iban-corrected} with the claim Claims answered.
 */
const REASON_SENTENCES = {
  INVALID_IBAN: 'The IBAN on file was not accepted by the bank.',
};
const GENERIC_REASON_SENTENCE = 'The bank rejected the payment.';

export class AcmeIbanForm extends LitElement {
  static properties = {
    claimId: { attribute: 'claim-id' },
    reason: { type: String },
    _problem: { state: true },
    _sending: { state: true },
  };

  static styles = [
    panel,
    pillButton,
    css`
      :host {
        display: block;
        margin-top: 1.5rem;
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
      input {
        padding: .5rem .75rem;
        border: 1px solid var(--hairline-strong);
        border-radius: 8px;
        background: var(--bg-raise);
        color: var(--ink);
        font-family: var(--font-body);
      }
      p {
        margin: 0;
        color: var(--ink-dim);
      }
    `,
  ];

  constructor() {
    super();
    this._sending = false;
  }

  async _submit(event) {
    event.preventDefault();
    const iban = this.renderRoot.querySelector('[name=iban]').value.trim();
    if (!iban) {
      this._problem = 'Enter the IBAN';
      return;
    }
    this._sending = true;
    this._problem = undefined;
    try {
      const response = await fetch(`/api/claims/claims/${encodeURIComponent(this.claimId)}/payment/iban`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ iban }),
      });
      if (response.status === 400) {
        this._problem = 'This IBAN is not valid. Check it and try again.';
      } else if (response.status === 409) {
        this._problem = 'The payment of this claim is not rejected any more.';
      } else if (!response.ok) {
        this._problem = `Claims refused the IBAN (${response.status})`;
      } else {
        const claim = await response.json().catch(() => undefined);
        this.dispatchEvent(new CustomEvent('iban-corrected', { detail: { claim }, bubbles: true, composed: true }));
      }
    } catch {
      this._problem = 'Claims did not answer';
    } finally {
      this._sending = false;
    }
  }

  _reasonSentence() {
    return Object.hasOwn(REASON_SENTENCES, this.reason) ? REASON_SENTENCES[this.reason] : GENERIC_REASON_SENTENCE;
  }

  render() {
    return html`
      <form class="panel" @submit=${this._submit} novalidate>
        <p>${this._reasonSentence()} Enter the corrected IBAN.</p>
        <label>IBAN <input name="iban" maxlength="64" autocomplete="off" spellcheck="false" /></label>
        ${this._problem ? html`<p role="alert">${this._problem}</p>` : ''}
        <button class="pill-button" type="submit" ?disabled=${this._sending}>Pay with this IBAN</button>
      </form>
    `;
  }
}

customElements.define('acme-iban-form', AcmeIbanForm);
