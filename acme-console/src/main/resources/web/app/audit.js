/**
 * Pure helpers of the audit note.
 */

/**
 * The warning text of an audit entry that no longer matches its hash, or an empty text for an unchanged entry.
 */
export function changedWarning(entry) {
  return entry?.changed === true ? 'Warning: this entry changed after it was recorded.' : '';
}

/**
 * The link to the trace of an agent-call entry, or an empty text.
 */
export function traceLink(entry, traceUrl) {
  if (!traceUrl || entry?.action !== 'agent-call') {
    return '';
  }
  try {
    const traceId = JSON.parse(entry.details)?.traceId;
    return typeof traceId === 'string' && traceId ? traceUrl.replace('{traceId}', encodeURIComponent(traceId)) : '';
  } catch {
    return '';
  }
}

/**
 * Who an agent call or a decision was done for and by, as "for marie, by acme-claims". Other entries give an empty text.
 */
export function delegation(entry) {
  if (!entry?.workload || (entry.action !== 'agent-call' && entry.action !== 'decision')) {
    return '';
  }
  return entry.onBehalfOf ? `for ${entry.onBehalfOf}, by ${entry.workload}` : `by ${entry.workload}`;
}
