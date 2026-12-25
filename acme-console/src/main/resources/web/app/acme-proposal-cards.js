import { LitElement, html, css } from 'lit';
import './acme-proposal-card.js';

const list = (items) => (items && items.length ? items.join(', ') : 'none');

/**
 * The five cards of a proposal: estimate, damage, coverage, fraud and customer.
 * Shared by the claim view and the decision form. The proposal is the {@code proposal} property.
 */
export class AcmeProposalCards extends LitElement {
  static properties = {
    proposal: { type: Object },
  };

  static styles = css`
    :host {
      display: block;
    }
    .cards {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(min(18rem, 100%), 1fr));
      gap: 1rem;
      margin-top: 1.5rem;
    }
  `;

  render() {
    if (!this.proposal) {
      return '';
    }
    const { estimate, damage, coverage, fraud, customer } = this.proposal;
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

customElements.define('acme-proposal-cards', AcmeProposalCards);
