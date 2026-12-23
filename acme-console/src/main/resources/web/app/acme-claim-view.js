import { LitElement, html, css } from 'lit';
import { pillButton } from './styles.js';
import { isFinal } from './acme-claim-timeline.js';
import './acme-claim-timeline.js';
import './acme-proposal-cards.js';
import './acme-iban-form.js';

const DECIDED = ['APPROVED', 'REJECTED', 'PAID', 'PAYMENT_REJECTED'];
const DEFAULT_INTERVAL_MS = 2000;
const DEFAULT_ADJUSTER_INTERVAL_MS = 10000;
const MAX_DELAY_MS = 30000;
const MAX_CONSECUTIVE_FAILURES = 4;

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

  #timer;
  #interval = DEFAULT_INTERVAL_MS;
  #adjusterInterval = DEFAULT_ADJUSTER_INTERVAL_MS;
  #failures = 0;

  connectedCallback() {
    super.connectedCallback();
    this.#start();
  }

  disconnectedCallback() {
    super.disconnectedCallback();
    clearTimeout(this.#timer);
  }

  updated(changed) {
    if (changed.has('claimId') && changed.get('claimId') !== undefined) {
      this.#start();
    }
  }

  async #start() {
    const claimId = this.claimId;
    clearTimeout(this.#timer);
    this.claim = undefined;
    this.notFound = false;
    this.error = undefined;
    this.rejection = undefined;
    this.processing = false;
    this.#failures = 0;
    try {
      const config = await (await fetch('/page-config')).json();
      this.#interval = config.pollIntervalMs;
      this.#adjusterInterval = config.adjusterPollIntervalMs ?? this.#adjusterInterval;
    } catch {
      // keep the default interval
    }
    if (this.claimId !== claimId) {
      return;
    }
    await this.#load(claimId);
  }

  async #load(claimId) {
    try {
      const response = await fetch(`/api/claims/claims/${encodeURIComponent(claimId)}`);
      if (this.claimId !== claimId) {
        return;
      }
      if (response.status === 404) {
        this.notFound = true;
        return;
      }
      if (!response.ok) {
        throw new Error(`Claims answered ${response.status}`);
      }
      const claim = await response.json();
      if (this.claimId !== claimId) {
        return;
      }
      this.claim = claim;
      this.error = undefined;
      this.#failures = 0;
      if (claim.status === 'PAYMENT_REJECTED') {
        await this.#loadRejection(claimId);
      } else {
        this.rejection = undefined;
      }
      this.processing = false;
      if (!isFinal(claim.status)) {
        const delay = claim.status === 'AWAITING_ADJUSTER' ? this.#adjusterInterval : this.#interval;
        this.#timer = setTimeout(() => this.#load(claimId), delay);
      }
    } catch (e) {
      if (this.claimId !== claimId) {
        return;
      }
      this.error = e.message;
      this.#failures += 1;
      if (this.#failures > MAX_CONSECUTIVE_FAILURES) {
        return;
      }
      const delay = Math.min(this.#interval * 2 ** this.#failures, MAX_DELAY_MS);
      this.#timer = setTimeout(() => this.#load(claimId), delay);
    }
  }

  async #loadRejection(claimId) {
    try {
      const response = await fetch(`/api/claims/claims/${encodeURIComponent(claimId)}/payments`);
      if (response.ok && this.claimId === claimId) {
        const payments = await response.json();
        const rejected = payments.filter((payment) => payment.status === 'REJECTED').pop();
        this.rejection = rejected?.rejectionReason ?? 'unknown reason';
      }
    } catch {
      this.rejection = 'unknown reason';
    }
  }

  #corrected(event) {
    const { claim } = event.detail;
    if (claim && claim.status !== 'PAYMENT_REJECTED') {
      this.claim = claim;
    }
    this.rejection = undefined;
    this.processing = this.claim?.status === 'PAYMENT_REJECTED';
    clearTimeout(this.#timer);
    this.#timer = setTimeout(() => this.#load(this.claimId), this.#interval);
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
    if (status === 'AWAITING_ADJUSTER') {
      return html`<p><a class="pill-button" href="#/adjuster/${id}">Decide this claim</a></p>`;
    }
    return DECIDED.includes(status) ? html`<p><a class="pill-button" href="#/claim/${id}/ripple">See the ripple</a></p>` : '';
  }
}

customElements.define('acme-claim-view', AcmeClaimView);
