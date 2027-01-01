import { LitElement, html, css } from 'lit';
import { panel, pillButton, sectionLabel, tag } from './styles.js';
import marie from './presets/marie.json';
import { FORBIDDEN_MESSAGE, isForbidden } from './api.js';

const INCIDENT_TYPES = ['HAIL'];
const MAX_POLICY_NUMBER = 50;
const MAX_DESCRIPTION = 2000;
const MAX_DOCUMENTS = 10;

function today() {
  // en-CA formats as yyyy-MM-dd in the browser's local time zone, not UTC.
  return new Date().toLocaleDateString('en-CA');
}

/**
 * Screen 01: Marie's claim, filed the way she would. The fields start from the Marie preset, with the incident date
 * set to today. The claim is posted to Claims through the console and the screen then opens the claim.
 */
export class AcmeClaimForm extends LitElement {
  static properties = {
    _policyNumber: { state: true },
    _incidentDate: { state: true },
    _incidentType: { state: true },
    _description: { state: true },
    _documentIds: { state: true },
    _error: { state: true },
    _sending: { state: true },
  };

  static styles = [
    panel,
    pillButton,
    sectionLabel,
    tag,
    css`
      :host {
        display: block;
      }
      h1 {
        margin: .5rem 0 1.5rem;
        font-family: var(--font-display);
        font-weight: 400;
        color: var(--ink);
      }
      h1 em {
        color: var(--accent);
      }
      form {
        display: grid;
        gap: 1rem;
        max-width: 640px;
      }
      label {
        display: grid;
        gap: .35rem;
        color: var(--ink-faint);
        font-family: var(--font-mono);
        font-size: .75rem;
        text-transform: uppercase;
      }
      input,
      select,
      textarea {
        padding: .55rem .75rem;
        border: 1px solid var(--hairline-strong);
        border-radius: 8px;
        background: var(--bg-raise);
        color: var(--ink);
        font-family: var(--font-body);
        font-size: 1rem;
      }
      .documents {
        display: flex;
        flex-wrap: wrap;
        gap: .5rem;
      }
      .tag button {
        margin-left: .4rem;
        border: 0;
        background: transparent;
        color: var(--ink-faint);
        cursor: pointer;
      }
      .error {
        color: var(--accent);
      }
    `,
  ];

  constructor() {
    super();
    this._policyNumber = marie.policyNumber;
    this._incidentDate = today();
    this._incidentType = marie.incidentType;
    this._description = marie.description;
    this._documentIds = [...marie.documentIds];
    this._error = '';
    this._sending = false;
  }

  /** The limits of the Claims API, checked before anything is sent. */
  _problem() {
    if (this._policyNumber.trim().length < 1 || this._policyNumber.length > MAX_POLICY_NUMBER) {
      return `The policy number takes 1 to ${MAX_POLICY_NUMBER} characters.`;
    }
    if (this._description.trim().length < 1 || this._description.length > MAX_DESCRIPTION) {
      return `The description takes 1 to ${MAX_DESCRIPTION} characters.`;
    }
    if (this._documentIds.length < 1 || this._documentIds.length > MAX_DOCUMENTS) {
      return `A claim takes 1 to ${MAX_DOCUMENTS} documents.`;
    }
    return '';
  }

  async _submit(event) {
    event.preventDefault();
    this._error = this._problem();
    if (this._error) {
      return;
    }
    this._sending = true;
    try {
      const response = await fetch('/api/claims/claims', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          policyNumber: this._policyNumber,
          incidentDate: this._incidentDate,
          incidentType: this._incidentType,
          description: this._description,
          documentIds: this._documentIds,
        }),
      });
      if (isForbidden(response)) {
        this._error = FORBIDDEN_MESSAGE;
        return;
      }
      if (!response.ok) {
        this._error = await this._message(response);
        return;
      }
      const claim = await response.json();
      window.location.hash = `#/claim/${claim.id}`;
    } catch (error) {
      this._error = 'The console could not reach Claims.';
    } finally {
      this._sending = false;
    }
  }

  async _message(response) {
    try {
      const body = await response.json();
      return body.message || body.title || `Claims answered ${response.status}.`;
    } catch (error) {
      return `Claims answered ${response.status}.`;
    }
  }

  _removeDocument(id) {
    this._documentIds = this._documentIds.filter((documentId) => documentId !== id);
  }

  render() {
    return html`
      <div class="section-label"><span class="number">01</span><span>File a claim</span></div>
      <h1>Marie's claim. <em>Filed in a minute.</em></h1>
      <form class="panel" @submit=${this._submit}>
        <label>
          Policy
          <input .value=${this._policyNumber} @input=${(e) => (this._policyNumber = e.target.value)} required />
        </label>
        <label>
          Incident date
          <input
            type="date"
            .value=${this._incidentDate}
            max=${today()}
            @input=${(e) => (this._incidentDate = e.target.value)}
            required
          />
        </label>
        <label>
          Incident type
          <select .value=${this._incidentType} @change=${(e) => (this._incidentType = e.target.value)}>
            ${INCIDENT_TYPES.map(
              (type) => html`<option value=${type} ?selected=${type === this._incidentType}>${type}</option>`,
            )}
          </select>
        </label>
        <label>
          What happened
          <textarea rows="4" .value=${this._description} @input=${(e) => (this._description = e.target.value)}></textarea>
        </label>
        <div>
          <div class="section-label"><span>Documents</span></div>
          <div class="documents">
            ${this._documentIds.map(
              (id) => html`
                <span class="tag">${id}<button type="button" aria-label="Remove ${id}" @click=${() => this._removeDocument(id)}>×</button></span>
              `,
            )}
          </div>
        </div>
        ${this._error ? html`<p class="error" role="alert">${this._error}</p>` : ''}
        <div>
          <button class="pill-button" type="submit" ?disabled=${this._sending}>File the claim →</button>
        </div>
      </form>
    `;
  }
}

customElements.define('acme-claim-form', AcmeClaimForm);
