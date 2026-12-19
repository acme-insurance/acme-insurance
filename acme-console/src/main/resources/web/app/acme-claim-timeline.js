import { LitElement, html, css } from 'lit';

const STATUSES = ['REGISTERED', 'ASSESSING', 'AWAITING_ADJUSTER', 'APPROVED', 'REJECTED', 'PAID', 'PAYMENT_REJECTED'];

/**
 * Step bar of the claim statuses. The current status is marked.
 * The status is the {@code status} property.
 */
export class AcmeClaimTimeline extends LitElement {
  static properties = { status: { type: String } };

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
    const failed = this.status === 'ASSESSMENT_FAILED';
    const statuses = failed ? ['REGISTERED', 'ASSESSING', 'ASSESSMENT_FAILED'] : STATUSES;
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
