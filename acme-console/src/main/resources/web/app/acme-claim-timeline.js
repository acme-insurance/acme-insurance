import { LitElement, html, css } from 'lit';

const FINAL = ['PAID', 'REJECTED', 'PAYMENT_REJECTED', 'ASSESSMENT_FAILED'];

/**
 * The statuses to show for a claim: the ones on its own path, plus, until it is final, the next ones of the same stage.
 * A claim passed through {@code AWAITING_ADJUSTER} when it has a decision.
 */
export function pathOf(status, reviewed) {
  const start = ['REGISTERED', 'ASSESSING'];
  const base = reviewed ? [...start, 'AWAITING_ADJUSTER'] : start;
  switch (status) {
    case 'PAID':
      return [...base, 'APPROVED', 'PAID'];
    case 'PAYMENT_REJECTED':
      return [...base, 'APPROVED', 'PAYMENT_REJECTED'];
    case 'REJECTED':
      return [...base, 'REJECTED'];
    case 'ASSESSMENT_FAILED':
      return [...start, 'ASSESSMENT_FAILED'];
    case 'AWAITING_ADJUSTER':
      return [...start, 'AWAITING_ADJUSTER', 'APPROVED', 'REJECTED'];
    case 'APPROVED':
      return [...base, 'APPROVED', 'PAID', 'PAYMENT_REJECTED'];
    default:
      return [...start, 'AWAITING_ADJUSTER', 'ASSESSMENT_FAILED'];
  }
}

export const isFinal = (status) => FINAL.includes(status);

/**
 * Step bar of the claim statuses. The current status is marked.
 * The status is the {@code status} property. {@code reviewed} tells that the claim has a decision.
 */
export class AcmeClaimTimeline extends LitElement {
  static properties = { status: { type: String }, reviewed: { type: Boolean } };

  static styles = css`
    ol {
      display: flex;
      flex-wrap: wrap;
      gap: .5rem;
      margin: 0;
      padding: 0;
      list-style: none;
    }
    li {
      padding: .25rem .75rem;
      border: 1px solid var(--hairline);
      border-radius: 999px;
      color: var(--ink-faint);
      font-family: var(--font-mono);
      font-size: .75rem;
    }
    li[aria-current='step'] {
      border-color: var(--accent);
      background: var(--accent-glow);
      color: var(--accent);
    }
    .dot {
      display: inline-block;
      width: .5rem;
      height: .5rem;
      margin-right: .4rem;
      border-radius: 50%;
      background: var(--accent);
      box-shadow: 0 0 .6rem var(--accent);
    }
    @media (prefers-reduced-motion: no-preference) {
      .dot {
        animation: glow 1.2s ease-in-out infinite alternate;
      }
      @keyframes glow {
        from { opacity: .3; }
        to { opacity: 1; }
      }
    }
  `;

  render() {
    const statuses = pathOf(this.status, this.reviewed);
    return html`
      <ol>
        ${statuses.map(
          (status) => html`
            <li aria-current=${status === this.status ? 'step' : 'false'}>
              ${status === 'ASSESSING' && this.status === 'ASSESSING' ? html`<span class="dot"></span>` : ''}${status}
            </li>
          `,
        )}
      </ol>
    `;
  }
}

customElements.define('acme-claim-timeline', AcmeClaimTimeline);
