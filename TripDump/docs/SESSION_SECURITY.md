# TripDump session authentication: implementation and security notes

TripDump is a same-origin, browser-based application. Its final authentication design uses a server-managed `HttpSession` rather than the JWT described in the original proposal. This is a documented architectural deviation, not a claim that sessions are stateless or interchangeable with JWT.

## Current controls

- Passwords are hashed with BCrypt. Session IDs rotate on password and email-code login; logout invalidates the session.
- The `JSESSIONID` cookie is `HttpOnly` and `SameSite=Lax`. It uses `Secure` only when `COOKIE_SECURE=true`; local HTTP development requires `false`. **For HTTPS deployment, set `COOKIE_SECURE=true` and ensure HTTPS end to end.**
- Every state-changing `/api/**` request requires an unpredictable session-bound synchronizer CSRF token sent in `X-CSRF-Token`. The browser obtains it using `GET /api/auth/csrf` and receives a rotated token following a successful login. This includes file uploads, login, registration, and password reset requests. CSRF tokens are never placed in URLs or cookies.
- The existing origin check rejects mismatched browser origins. The CSRF interceptor additionally rejects `Sec-Fetch-Site: cross-site` and `same-site` mutations. No general credentialed CORS permission is configured.
- Password resets and authenticated password changes increment a per-user session version; protected API requests check the session version and reject previously issued sessions. This revokes earlier sessions on their next request. A re-login is required after a password reset.
- Failed password logins are limited per email and client IP. Password-reset and email sign-in have their own existing rate limits. These counters are in memory and suitable for TripDump's single-server configuration; a multi-instance production system would need shared storage.

## Browser verification

1. Use email-code sign-in and password sign-in; both should work. Log out, and verify the session cannot be reused.
2. In browser DevTools, verify that `GET /api/auth/csrf` returns a token and normal `POST`/`PUT`/`DELETE` requests include `X-CSRF-Token`. Ensure upload requests include it as well.
3. Use a same-origin API request without `X-CSRF-Token` (for example through DevTools `fetch`) and confirm `403`. A valid token should allow the request to reach its usual business/authorisation validation.
4. Change or reset an account password in another browser session, then verify the older session receives `401` on its next protected request.
5. Verify unregistered users and VIEWER members cannot perform owner/editor operations even when providing a valid CSRF token.
6. Test against HTTPS with `COOKIE_SECURE=true` before claiming secure deployment. Do not enable `COOKIE_SECURE=true` for the HTTP localhost test.

## Remaining NFR validation

This patch does not constitute a full security audit. Review uploaded-file access controls (`/uploads/**`), safe HTML rendering, dependency vulnerabilities, authentication reliability under concurrent clients, mobile usability, and performance targets. Do not claim JWT or Spring Security's filter-chain authentication is implemented.
