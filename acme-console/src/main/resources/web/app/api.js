/**
 * The text to show when an application answers 403: the role of the signed-in user does not allow the call.
 */
export const FORBIDDEN_MESSAGE = 'Your role does not allow this';

/**
 * Whether the answer is a refusal because of the role of the user.
 */
export function isForbidden(response) {
  return response.status === 403;
}
