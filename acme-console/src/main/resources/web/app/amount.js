const PLAIN_DECIMAL = /^(0|[1-9][0-9]{0,9})(\.[0-9]{1,2})?$/;
const ZERO = /^0(\.0{1,2})?$/;

/**
 * Parses the approved amount typed in the decision form.
 * Returns { error } with a message for the adjuster, or { json } with the text of a JSON number.
 */
export function parseAmount(text) {
  const amount = String(text ?? '').trim();
  if (amount === '' || ZERO.test(amount)) {
    return { error: 'Enter the approved amount in euros, more than 0' };
  }
  if (!PLAIN_DECIMAL.test(amount)) {
    return { error: 'The amount must be a plain decimal with at most 10 integer digits and 2 decimals' };
  }
  return { json: amount };
}
