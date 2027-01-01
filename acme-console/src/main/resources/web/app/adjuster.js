const euro = new Intl.NumberFormat('en-IE', { style: 'currency', currency: 'EUR' });

/**
 * Pure helpers of the adjuster screens.
 */

/**
 * The payable amount of a queued claim in euros, or a note when there is none (the assessment failed).
 */
export function payableLabel(payableAmount) {
  return payableAmount === null || payableAmount === undefined ? 'No amount' : euro.format(payableAmount);
}

/**
 * Whether an adjuster can decide a claim in this status.
 */
export function waitsForAdjuster(status) {
  return status === 'AWAITING_ADJUSTER' || status === 'ASSESSMENT_FAILED';
}

/**
 * The amount the decision form starts with: the payable amount of the proposal, empty when there is no proposal.
 */
export function suggestedAmount(claim) {
  return claim?.proposal?.coverage?.payableAmount?.toFixed(2) ?? '';
}

/**
 * The route of the decision form for a claim, or null when an adjuster cannot decide the claim in this status.
 */
export function decideHref(status, claimId) {
  return waitsForAdjuster(status) ? `#/adjuster/${encodeURIComponent(claimId)}` : null;
}

/**
 * The adjuster field of the decision form: the signed-in name and read-only, or empty and editable without one.
 */
export function adjusterField(me) {
  return me?.name ? { value: me.name, readOnly: true } : { value: '', readOnly: false };
}
