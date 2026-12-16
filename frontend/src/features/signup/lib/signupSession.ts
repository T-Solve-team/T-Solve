/**
 * What the sign-up keeps in this browser tab between its steps (design: the verification token is kept in
 * `sessionStorage`, never a cookie). Nothing here leaves the browser except as the API asks for it.
 */
const KEYS = { email: 'signup.email', attempt: 'signup.attempt', token: 'signup.token' } as const;

export type SignupAttempt = { attemptId: string; maskedEmail: string };

function read(key: string): string | null {
  return sessionStorage.getItem(key);
}

export const signupSession = {
  email: () => read(KEYS.email) ?? '',
  setEmail: (email: string) => sessionStorage.setItem(KEYS.email, email),
  attempt: (): SignupAttempt | null => {
    const value = read(KEYS.attempt);
    return value ? (JSON.parse(value) as SignupAttempt) : null;
  },
  setAttempt: (attempt: SignupAttempt) =>
    sessionStorage.setItem(KEYS.attempt, JSON.stringify(attempt)),
  token: () => read(KEYS.token),
  setToken: (token: string) => sessionStorage.setItem(KEYS.token, token),
  /** The token is spent by a submit or refused as expired (AC-002.9). */
  clearToken: () => sessionStorage.removeItem(KEYS.token),
};

/** The header that carries the verification token (design). */
export function tokenHeaders(token: string) {
  return { headers: { 'X-Signup-Token': token } };
}
