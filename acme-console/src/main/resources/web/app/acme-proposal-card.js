import { LitElement, html, css } from 'lit';
import { panel, sectionLabel } from './styles.js';

/**
 * One step of the proposal: a title, the key facts as label and value pairs, and the rationale.
 * Properties: {@code heading}, {@code facts} (array of [label, value]) and {@code rationale}.
 */
export class AcmeProposalCard extends LitElement {
  static properties = {
    heading: { type: String },
    facts: { type: Array },
    rationale: { type: String },
  };

  static styles = [
    panel,
    sectionLabel,
    css`
      dl {
        display: grid;
        grid-template-columns: max-content minmax(0, 1fr);
        gap: .25rem 1rem;
        margin: 1rem 0;
      }
      dt {
        color: var(--ink-faint);
      }
      dd {
        margin: 0;
        color: var(--ink);
        overflow-wrap: anywhere;
      }
      p {
        margin: 0;
        color: var(--ink-body);
      }
    `,
  ];

  render() {
    return html`
      <section class="panel">
        <div class="section-label">${this.heading}</div>
        <dl>
          ${(this.facts ?? []).map(([label, value]) => html`<dt>${label}</dt><dd>${value}</dd>`)}
        </dl>
        <p>${this.rationale}</p>
      </section>
    `;
  }
}

customElements.define('acme-proposal-card', AcmeProposalCard);
