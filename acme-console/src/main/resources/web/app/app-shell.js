import { LitElement, html, css } from 'lit';
import { sectionLabel, pillButton } from './styles.js';
import './acme-claim-view.js';
import './acme-platform-note.js';

const TOGGLE_KEY = 'acme.showPlatform';

const STEPS = ['File a claim', 'Assessment', 'Adjuster review', 'Payment', 'The ripple'];

/**
 * Empty application shell: a header with the five steps of the story. The screens come later.
 */
export class AcmeAppShell extends LitElement {
  static styles = [
    sectionLabel,
    pillButton,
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
      .toggle {
        margin-left: auto;
      }
      .layout {
        display: grid;
        grid-template-columns: minmax(0, 1fr);
        gap: 1.5rem;
      }
      .layout.with-note {
        grid-template-columns: minmax(0, 2fr) minmax(16rem, 1fr);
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
    _showPlatform: { state: true },
  };

  constructor() {
    super();
    this._hash = window.location.hash;
    this._showPlatform = window.localStorage.getItem(TOGGLE_KEY) === 'true';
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

  _togglePlatform() {
    this._showPlatform = !this._showPlatform;
    window.localStorage.setItem(TOGGLE_KEY, String(this._showPlatform));
  }

  _note() {
    const claim = /^#\/claim\/([^/]+)(?:\/ripple)?$/.exec(this._hash);
    return this._showPlatform && claim
      ? html`<acme-platform-note .claimId=${decodeURIComponent(claim[1])}></acme-platform-note>`
      : '';
  }

  _screen() {
    const ripple = /^#\/claim\/([^/]+)\/ripple$/.exec(this._hash);
    if (this._hash === '#/file') {
      return html`<acme-claim-form></acme-claim-form>`;
    }
    if (ripple) {
      return html`<acme-ripple claim-id=${ripple[1]}></acme-ripple>`;
    }
    const decide = /^#\/adjuster\/([^/]+)$/.exec(this._hash);
    if (decide) {
      return html`<acme-decision-form .claimId=${decodeURIComponent(decide[1])}></acme-decision-form>`;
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
          <button class="pill-button toggle" aria-pressed=${this._showPlatform ? 'true' : 'false'}
            @click=${this._togglePlatform}>Show the platform</button>
        </nav>
      </header>
      <div class="layout ${this._showPlatform ? 'with-note' : ''}">
        <main>${this._screen()}</main>
        ${this._note()}
      </div>
    `;
  }
}

customElements.define('acme-app-shell', AcmeAppShell);
