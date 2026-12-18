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

  static properties = {
    _hash: { state: true },
  };

  constructor() {
    super();
    this._hash = window.location.hash;
    this._onHashChange = () => {
      this._hash = window.location.hash;
    };
  }

  connectedCallback() {
    super.connectedCallback();
    window.addEventListener('hashchange', this._onHashChange);
  }

  disconnectedCallback() {
    super.disconnectedCallback();
    window.removeEventListener('hashchange', this._onHashChange);
  }

  _screen() {
    const ripple = /^#\/claim\/([^/]+)\/ripple$/.exec(this._hash);
    if (ripple) {
      return html`<acme-ripple claim-id=${ripple[1]}></acme-ripple>`;
    }
    const decide = /^#\/adjuster\/([^/]+)$/.exec(this._hash);
    if (decide) {
      return html`<acme-decision-form claim-id=${decide[1]}></acme-decision-form>`;
    }
    if (this._hash === '#/adjuster') {
      return html`<acme-adjuster-inbox></acme-adjuster-inbox>`;
    }
    const claim = /^#\/claim\/([^/]+)$/.exec(this._hash);
    return claim
      ? html`<acme-claim-view .claimId=${decodeURIComponent(claim[1])}></acme-claim-view>`
      : html`<slot></slot>`;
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
      <main>${this._screen()}</main>
    `;
  }
}

customElements.define('acme-app-shell', AcmeAppShell);
