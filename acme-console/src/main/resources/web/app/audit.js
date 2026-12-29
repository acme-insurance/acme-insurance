/**
 * Pure helpers of the audit note.
 */

/**
 * The warning text of an audit entry that no longer matches its hash, or an empty text for an unchanged entry.
 */
export function changedWarning(entry) {
  return entry?.changed === true ? 'Warning: this entry changed after it was recorded.' : '';
}
