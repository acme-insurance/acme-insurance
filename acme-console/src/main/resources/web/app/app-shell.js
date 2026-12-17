import { LitElement, html, css } from 'lit';
import { sectionLabel } from './styles.js';
import './acme-claim-view.js';

const STEPS = ['File a claim', 'Assessment', 'Adjuster review', 'Payment', 'The ripple'];

/**
 * Empty application shell: a header with the five steps of the story. The screens come later.
 */
export class AcmeAppShell extends LitElement {
  static styles = [
    sectionLabel,
    css`
      :host {
        display: block;
        min-height: 100vh;
        color: var(--ink-body);
      }
      header {
        border-bottom: 1px solid var(--hairline);
        background: var(--bg-raise);
      }
      nav {
        display: flex;
        flex-wrap: wrap;
        gap: 2rem;
        max-width: var(--w-max);
        margin: 0 auto;
        padding: 1.25rem 1.5rem;
      }
      .brand {
        font-family: var(--font-display);
        font-size: 1.25rem;
        color: var(--ink);
      }
      main {
        max-width: var(--w-max);
        margin: 0 auto;
        padding: 2rem 1.5rem;
      }
    `,
  ];

  static properties = { claimId: { state: true } };

  constructor() {
    super();
    this.#route();
    window.addEventListener('hashchange', () => this.#route());
  }

  #route() {
    const match = /^#\/claim\/([^/]+)$/.exec(window.location.hash);
    this.claimId = match ? decodeURIComponent(match[1]) : undefined;
  }

  render() {
    return html`
      <header>
        <nav>
          <span class="brand">Acme Insurance</span>
          ${STEPS.map(
            (label, index) => html`
              <span class="section-label">
                <span class="number">${String(index + 1).padStart(2, '0')}</span>
                <span>${label}</span>
              </span>
            `,
          )}
        </nav>
      </header>
      <main>
        ${this.claimId ? html`<acme-claim-view .claimId=${this.claimId}></acme-claim-view>` : html`<slot></slot>`}
      </main>
    `;
  }
}

customElements.define('acme-app-shell', AcmeAppShell);
