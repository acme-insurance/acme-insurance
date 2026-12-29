import { LitElement, html, css } from 'lit';
import { pillButton } from './styles.js';
import { isFinal } from './acme-claim-timeline.js';
import { decideHref } from './adjuster.js';
import { ClaimPoller } from './claim-poller.js';
import './acme-claim-timeline.js';
import './acme-proposal-cards.js';
import './acme-iban-form.js';

const DECIDED = ['APPROVED', 'REJECTED', 'PAID', 'PAYMENT_REJECTED'];

/**
 * Screen 02: follows one claim. It polls the claim until it is paid, rejected or failed, more slowly while it waits for an adjuster.
 * The claim id is the {@code claimId} property.
 */
export class AcmeClaimView extends LitElement {
  static properties = {
    claimId: { type: String },
    claim: { state: true },
    notFound: { state: true },
    error: { state: true },
    rejection: { state: true },
    processing: { state: true },
  };

  static styles = [pillButton, css`
    .message {
      color: var(--ink-dim);
    }
  `];

  #poller = new ClaimPoller(this, {
    fetch: (url) => fetch(url),
    setTimeout: (fn, delay) => setTimeout(fn, delay),
    clearTimeout: (timer) => clearTimeout(timer),
    isFinal,
  });

  connectedCallback() {
    super.connectedCallback();
    this.#poller.start(this.claimId);
  }

  disconnectedCallback() {
    super.disconnectedCallback();
    this.#poller.stop();
  }

  updated(changed) {
    if (changed.has('claimId') && changed.get('claimId') !== undefined) {
      this.#poller.start(this.claimId);
    }
  }

  #corrected(event) {
    const { claim } = event.detail;
    if (claim && claim.status !== 'PAYMENT_REJECTED') {
      this.claim = claim;
    }
    this.rejection = undefined;
    this.processing = this.claim?.status === 'PAYMENT_REJECTED';
    this.#poller.reload();
  }

  render() {
    if (this.notFound) {
      return html`<p class="message">Claim not found</p>`;
    }
    if (!this.claim) {
      return html`<p class="message">${this.error ?? 'Loading the claim...'}</p>`;
    }
    const { status, proposal, failure } = this.claim;
    return html`
      ${this.error ? html`<p class="message">${this.error}</p>` : ''}
      <acme-claim-timeline .status=${status} .reviewed=${this.claim.decision != null}></acme-claim-timeline>
      ${this.#next(status)}
      ${this.processing ? html`<p class="message">Payment in progress</p>` : ''}
      ${status === 'PAYMENT_REJECTED' && this.rejection
        ? html`<acme-iban-form claim-id=${this.claimId} .reason=${this.rejection}
            @iban-corrected=${(event) => this.#corrected(event)}></acme-iban-form>`
        : ''}
      ${failure
        ? html`<p class="message">Assessment failed at step ${failure.step}: ${failure.reason}</p>`
        : proposal
          ? html`<acme-proposal-cards .proposal=${proposal}></acme-proposal-cards>`
          : html`<p class="message">The agents are working on this claim.</p>`}
    `;
  }

  #next(status) {
    const id = encodeURIComponent(this.claimId);
    const decide = decideHref(status, this.claimId);
    if (decide) {
      return html`<p><a class="pill-button" href=${decide}>Decide this claim</a></p>`;
    }
    return DECIDED.includes(status) ? html`<p><a class="pill-button" href="#/claim/${id}/ripple">See the ripple</a></p>` : '';
  }
}

customElements.define('acme-claim-view', AcmeClaimView);
