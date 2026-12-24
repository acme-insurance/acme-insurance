const DEFAULT_INTERVAL_MS = 2000;
const DEFAULT_ADJUSTER_INTERVAL_MS = 10000;
const MAX_DELAY_MS = 30000;
const MAX_CONSECUTIVE_FAILURES = 4;

/**
 * Polls one claim and writes what it learns on a view object.
 * The view has the properties claim, notFound, error, rejection and processing.
 * Each {@code start} takes a new load token. An answer that belongs to an older token is dropped,
 * so a claim id that comes back to an earlier value never runs two poll chains.
 * The environment gives fetch, setTimeout, clearTimeout and isFinal, so the module needs no browser.
 */
export class ClaimPoller {
  #view;
  #env;
  #token = 0;
  #claimId;
  #timer;
  #interval = DEFAULT_INTERVAL_MS;
  #adjusterInterval = DEFAULT_ADJUSTER_INTERVAL_MS;
  #failures = 0;

  constructor(view, env) {
    this.#view = view;
    this.#env = env;
  }

  async start(claimId) {
    const token = ++this.#token;
    this.#claimId = claimId;
    this.#env.clearTimeout(this.#timer);
    const view = this.#view;
    view.claim = undefined;
    view.notFound = false;
    view.error = undefined;
    view.rejection = undefined;
    view.processing = false;
    this.#failures = 0;
    try {
      const config = await (await this.#env.fetch('/page-config')).json();
      this.#interval = config.pollIntervalMs;
      this.#adjusterInterval = config.adjusterPollIntervalMs ?? this.#adjusterInterval;
    } catch {
      // keep the default interval
    }
    if (token !== this.#token) {
      return;
    }
    await this.#load(token);
  }

  /**
   * Polls the current claim again after one interval, in place of the pending timer.
   */
  reload() {
    this.#env.clearTimeout(this.#timer);
    const token = this.#token;
    this.#timer = this.#env.setTimeout(() => this.#load(token), this.#interval);
  }

  stop() {
    this.#token++;
    this.#env.clearTimeout(this.#timer);
  }

  async #load(token) {
    const view = this.#view;
    const claimId = this.#claimId;
    try {
      const response = await this.#env.fetch(`/api/claims/claims/${encodeURIComponent(claimId)}`);
      if (token !== this.#token) {
        return;
      }
      if (response.status === 404) {
        view.notFound = true;
        return;
      }
      if (!response.ok) {
        throw new Error(`Claims answered ${response.status}`);
      }
      const claim = await response.json();
      if (token !== this.#token) {
        return;
      }
      view.claim = claim;
      view.error = undefined;
      this.#failures = 0;
      if (claim.status === 'PAYMENT_REJECTED') {
        await this.#loadRejection(token, claimId);
        if (token !== this.#token) {
          return;
        }
      } else {
        view.rejection = undefined;
      }
      view.processing = false;
      if (!this.#env.isFinal(claim.status)) {
        const delay = claim.status === 'AWAITING_ADJUSTER' ? this.#adjusterInterval : this.#interval;
        this.#timer = this.#env.setTimeout(() => this.#load(token), delay);
      }
    } catch (e) {
      if (token !== this.#token) {
        return;
      }
      view.error = e.message;
      this.#failures += 1;
      if (this.#failures > MAX_CONSECUTIVE_FAILURES) {
        return;
      }
      const delay = Math.min(this.#interval * 2 ** this.#failures, MAX_DELAY_MS);
      this.#timer = this.#env.setTimeout(() => this.#load(token), delay);
    }
  }

  async #loadRejection(token, claimId) {
    try {
      const response = await this.#env.fetch(`/api/claims/claims/${encodeURIComponent(claimId)}/payments`);
      if (response.ok && token === this.#token) {
        const payments = await response.json();
        if (token !== this.#token) {
          return;
        }
        const rejected = payments.filter((payment) => payment.status === 'REJECTED').pop();
        this.#view.rejection = rejected?.rejectionReason ?? 'unknown reason';
      }
    } catch {
      if (token === this.#token) {
        this.#view.rejection = 'unknown reason';
      }
    }
  }
}
