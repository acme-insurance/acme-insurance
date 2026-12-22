import { LitElement, html, css } from 'lit';
import { panel, pillButton, sectionLabel, statusPill } from './styles.js';
import marie from './presets/marie-ripple.json';

const POLL_MS = 2000;
const POLL_LIMIT_MS = 60000;

async function getJson(url) {
  const response = await fetch(url);
  if (!response.ok) {
    throw new Error(`${url} answered ${response.status}`);
  }
  return response.json();
}

/**
 * Decodes a percent-encoded id once, so an id taken raw from the hash is not encoded twice. An id that is not valid
 * percent-encoding is kept as it is.
 */
function decodeId(id) {
  try {
    return decodeURIComponent(id);
  } catch (error) {
    return id;
  }
}

/**
 * Screen 05: how one decision reaches Payments, Pricing and CRM. Each column polls its application every 2 seconds
 * until it has data, for at most 60 seconds. The region of the Pricing column comes from the Marie preset.
 */
export class AcmeRipple extends LitElement {
  static properties = {
    claimId: { attribute: 'claim-id' },
    _payments: { state: true },
    _pricing: { state: true },
    _crm: { state: true },
    _failed: { state: true },
  };

  static styles = [
    panel,
    pillButton,
    sectionLabel,
    statusPill,
    css`
      :host {
        display: block;
      }
      .columns {
        display: grid;
        grid-template-columns: repeat(auto-fit, minmax(280px, 1fr));
        gap: 1.5rem;
      }
      h2 {
        margin: .5rem 0 1rem;
        font-family: var(--font-display);
        font-weight: 400;
        color: var(--ink);
      }
      dl {
        display: grid;
        grid-template-columns: auto 1fr;
        gap: .4rem 1rem;
        margin: 0 0 1rem;
      }
      dt {
        color: var(--ink-faint);
      }
      dd {
        margin: 0;
        color: var(--ink);
        font-family: var(--font-mono);
      }
      .waiting {
        color: var(--ink-faint);
      }
    `,
  ];

  constructor() {
    super();
    this._timers = [];
    this._failed = {};
  }

  /** The claim id as one path segment: decoded once, then encoded. */
  get _pathId() {
    return encodeURIComponent(decodeId(this.claimId));
  }

  connectedCallback() {
    super.connectedCallback();
    const started = Date.now();
    this._poll(started, () => this._loadPayments(), 'payments');
    this._poll(started, () => this._loadPricing(), 'pricing');
    this._poll(started, () => this._loadCrm(), 'crm');
  }

  disconnectedCallback() {
    super.disconnectedCallback();
    this._timers.forEach(clearTimeout);
    this._timers = [];
  }

  /**
   * Runs the load now, then again every 2 seconds until it returns data or 60 seconds have passed. If the last
   * attempt failed when the time is up, the column shows an error instead of waiting.
   */
  async _poll(started, load, key) {
    let data = null;
    let failed = false;
    try {
      data = await load();
    } catch (error) {
      failed = true;
    }
    if (data) {
      this[`_${key}`] = data;
    } else if (this.isConnected && Date.now() - started < POLL_LIMIT_MS) {
      this._timers.push(setTimeout(() => this._poll(started, load, key), POLL_MS));
    } else if (failed) {
      this._failed = { ...this._failed, [key]: true };
    }
  }

  async _loadPayments() {
    const payments = await getJson(`/api/claims/claims/${this._pathId}/payments`);
    return payments.length ? payments : null;
  }

  async _loadPricing() {
    const losses = await getJson(`/api/pricing/claims/${this._pathId}/losses`);
    if (!losses.length) {
      return null;
    }
    const exposure = await getJson(
      `/api/pricing/exposures/${marie.region}?incidentType=${marie.incidentType}`,
    );
    return { losses, exposure };
  }

  async _loadCrm() {
    const interactions = await getJson(`/api/crm/claims/${this._pathId}/interactions`);
    if (!interactions.length) {
      return null;
    }
    const tasks = await getJson(`/api/crm/retention-tasks?claimId=${this._pathId}`);
    return { interactions, tasks };
  }

  _waiting(key) {
    if (this._failed[key]) {
      return html`<p class="waiting">Could not load this data</p>`;
    }
    return html`<p class="waiting">Waiting for the event</p>`;
  }

  _renderPayments() {
    if (!this._payments) {
      return this._waiting('payments');
    }
    return this._payments.map(
      (payment) => html`
        <dl>
          <dt>Amount</dt>
          <dd>${payment.amount} ${payment.currency}</dd>
          <dt>Status</dt>
          <dd><span class="status-pill">${payment.status}</span></dd>
          ${payment.rejectionReason
            ? html`<dt>Rejection reason</dt><dd>${payment.rejectionReason}</dd>`
            : ''}
        </dl>
      `,
    );
  }

  _renderPricing() {
    if (!this._pricing) {
      return this._waiting('pricing');
    }
    const { losses, exposure } = this._pricing;
    return html`
      ${losses.map(
        (loss) => html`<dl><dt>Loss</dt><dd>${loss.amount} ${loss.currency}</dd></dl>`,
      )}
      <dl>
        <dt>Region</dt>
        <dd>${exposure.region} · ${exposure.incidentType}</dd>
        <dt>Losses</dt>
        <dd>${exposure.losses}</dd>
        <dt>Total</dt>
        <dd>${exposure.total}</dd>
      </dl>
    `;
  }

  _renderCrm() {
    if (!this._crm) {
      return this._waiting('crm');
    }
    const { interactions, tasks } = this._crm;
    return html`
      ${interactions.map(
        (interaction) => html`<dl><dt>Outcome</dt><dd>${interaction.outcome}</dd></dl>`,
      )}
      ${tasks.map(
        (task) => html`<dl><dt>Retention task</dt><dd>${task.reason}</dd></dl>`,
      )}
    `;
  }

  render() {
    return html`
      <div class="columns">
        <section class="panel">
          <div class="section-label"><span class="number">01</span><span>Payments</span></div>
          <h2>Payment</h2>
          ${this._renderPayments()}
        </section>
        <section class="panel">
          <div class="section-label"><span class="number">02</span><span>Pricing</span></div>
          <h2>Loss and exposure</h2>
          ${this._renderPricing()}
        </section>
        <section class="panel">
          <div class="section-label"><span class="number">03</span><span>CRM</span></div>
          <h2>Customer follow-up</h2>
          ${this._renderCrm()}
          <p><a class="pill-button" href="#/offers">Review the offers</a></p>
        </section>
      </div>
    `;
  }
}

customElements.define('acme-ripple', AcmeRipple);
