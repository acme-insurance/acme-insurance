import { LitElement, html, css } from 'lit';
import { sectionLabel, pillButton } from './styles.js';
import './acme-claim-view.js';
import './acme-platform-note.js';

const TOGGLE_KEY = 'acme.showPlatform';

const STEPS = [
  { label: 'File a claim', href: () => '#/' },
  { label: 'Assessment', href: (id) => id && `#/claim/${id}` },
  { label: 'Adjuster review', href: (id) => id && `#/adjuster/${id}` },
  { label: 'Payment', href: (id) => id && `#/claim/${id}` },
  { label: 'The ripple', href: (id) => id && `#/claim/${id}/ripple` },
];

/**
 * Application shell: a header whose five steps link to the screens, and the screen of the current address.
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
      a.step {
        text-decoration: none;
      }
      a.step:hover {
        color: var(--accent);
      }
      .step.disabled {
        opacity: .4;
      }
      .toggle {
        margin-left: auto;
      }
      .user {
        align-self: center;
        color: var(--ink);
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
        box-sizing: border-box;
        width: 100%;
        max-width: calc(var(--w-max) + 3rem);
        margin: 0 auto;
        padding: 2rem 1.5rem;
      }
    `,
  ];

  static properties = {
    _hash: { state: true },
    _showPlatform: { state: true },
    _me: { state: true },
  };

  constructor() {
    super();
    this._hash = window.location.hash;
    this._showPlatform = window.localStorage.getItem(TOGGLE_KEY) === 'true';
    this._me = undefined;
    this._onHashChange = () => {
      this._hash = window.location.hash;
    };
  }

  connectedCallback() {
    super.connectedCallback();
    window.addEventListener('hashchange', this._onHashChange);
    this._loadMe();
  }

  async _loadMe() {
    try {
      const response = await fetch('/me');
      const me = response.ok ? await response.json() : undefined;
      this._me = me?.name ? me : undefined;
    } catch {
      this._me = undefined;
    }
  }

  _user() {
    return this._me
      ? html`<span class="user">${this._me.name}${this._me.roles.length ? ` (${this._me.roles.join(', ')})` : ''}</span>`
      : '';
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

  _claimId() {
    const match = /^#\/(?:claim|adjuster)\/([^/]+)/.exec(this._hash);
    return match ? match[1] : undefined;
  }

  _screen() {
    const ripple = /^#\/claim\/([^/]+)\/ripple$/.exec(this._hash);
    if (['', '#', '#/', '#/file'].includes(this._hash)) {
      return html`<acme-claim-form></acme-claim-form><acme-claim-list></acme-claim-list>`;
    }
    if (ripple) {
      return html`<acme-ripple claim-id=${ripple[1]}></acme-ripple>`;
    }
    const decide = /^#\/adjuster\/([^/]+)$/.exec(this._hash);
    if (decide) {
      return html`<acme-decision-form .claimId=${decodeURIComponent(decide[1])}></acme-decision-form>`;
    }
    if (this._hash === '#/offers') {
      return html`<acme-offers></acme-offers>`;
    }
    if (this._hash === '#/adjuster') {
      return html`<acme-adjuster-inbox></acme-adjuster-inbox>`;
    }
    const claim = /^#\/claim\/([^/]+)$/.exec(this._hash);
    return claim
      ? html`<acme-claim-view .claimId=${decodeURIComponent(claim[1])}></acme-claim-view>`
      : html`<slot></slot>`;
  }

  _step({ label, href }, index) {
    const target = href(this._claimId());
    const content = html`
      <span class="number">${String(index + 1).padStart(2, '0')}</span>
      <span>${label}</span>
    `;
    return target
      ? html`<a class="section-label step" href=${target}>${content}</a>`
      : html`<span class="section-label step disabled" aria-disabled="true">${content}</span>`;
  }

  render() {
    return html`
      <header>
        <nav>
          <span class="brand">Acme Insurance</span>
          ${STEPS.map((step, index) => this._step(step, index))}
          <a class="section-label step" href="#/adjuster"><span>Adjuster queue</span></a>
          <a class="section-label step" href="#/offers"><span>Offers</span></a>
          <button class="pill-button toggle" aria-pressed=${this._showPlatform ? 'true' : 'false'}
            @click=${this._togglePlatform}>Show the platform</button>
          ${this._user()}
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
