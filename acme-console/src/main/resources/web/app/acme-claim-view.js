import { LitElement, html, css } from 'lit';
import './acme-claim-timeline.js';
import './acme-proposal-card.js';

const POLLED = ['REGISTERED', 'ASSESSING'];
const list = (items) => (items && items.length ? items.join(', ') : 'none');

/**
 * Screen 02: follows one claim. It polls the claim while it is registered or being assessed.
 * The claim id is the {@code claimId} property.
 */
export class AcmeClaimView extends LitElement {
  static properties = {
    claimId: { type: String },
    claim: { state: true },
    notFound: { state: true },
    error: { state: true },
  };

  static styles = css`
    .cards {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(18rem, 1fr));
      gap: 1rem;
      margin-top: 1.5rem;
    }
    .message {
      color: var(--ink-dim);
    }
  `;

  #timer;
  #interval = 2000;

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
    try {
      const config = await (await fetch('/page-config')).json();
      this.#interval = config.pollIntervalMs;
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
      if (POLLED.includes(claim.status)) {
        this.#timer = setTimeout(() => this.#load(claimId), this.#interval);
      }
    } catch (e) {
      if (this.claimId !== claimId) {
        return;
      }
      this.error = e.message;
      this.#timer = setTimeout(() => this.#load(claimId), this.#interval);
    }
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
      <acme-claim-timeline .status=${status}></acme-claim-timeline>
      ${failure
        ? html`<p class="message">Assessment failed at step ${failure.step}: ${failure.reason}</p>`
        : proposal
          ? this.#cards(proposal)
          : html`<p class="message">The agents are working on this claim.</p>`}
    `;
  }

  #cards({ estimate, damage, coverage, fraud, customer }) {
    return html`
      <div class="cards">
        <acme-proposal-card heading="Estimate" .rationale=${estimate.rationale}
          .facts=${[['Total', `${estimate.total} ${estimate.currency}`]]}></acme-proposal-card>
        <acme-proposal-card heading="Damage" .rationale=${damage.rationale}
          .facts=${[['Severity', damage.severity]]}></acme-proposal-card>
        <acme-proposal-card heading="Coverage" .rationale=${coverage.rationale}
          .facts=${[['Payable amount', coverage.payableAmount], ['Deductible', coverage.deductible]]}></acme-proposal-card>
        <acme-proposal-card heading="Fraud" .rationale=${fraud.rationale}
          .facts=${[['Level', fraud.level], ['Signals', list(fraud.signals)]]}></acme-proposal-card>
        <acme-proposal-card heading="Customer" .rationale=${customer.summary}
          .facts=${[['Value tier', customer.valueTier]]}></acme-proposal-card>
      </div>
    `;
  }
}

customElements.define('acme-claim-view', AcmeClaimView);
