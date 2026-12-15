# OAuth 2.0 & OpenID Connect — Learning Notes

_Compiled from `scratch_3` and `scratch_4` · 14 December 2026_

OAuth 2.0 is how one application gets limited access to something that belongs to a
user, in another application, **without ever seeing the user's password**. OpenID
Connect (OIDC) is the identity layer on top: it adds an ID token that tells the
client _who_ just signed in.

---

## 1. The problem OAuth solves

The old way of integrating two apps was to hand your password to the third-party
app so it could log in as you:

```
You ──password──▶ Third-party app ──password──▶ Google
```

That is bad on every axis: the app can do anything you can do, it must store your
password, and revoking access means changing the password everywhere.

OAuth replaces the password with a **token**:

- **Scoped** — the token says what the app may do (`email`, `profile`, ...).
- **Time-limited** — access tokens expire in minutes or hours.
- **Revocable** — the user or the provider can kill the token without touching the password.
- **Auditable** — the provider can see which client got which grant.

> OAuth is about **authorization** (what may this app access?), not authentication.
> OIDC adds authentication (who is this user?) on top of it.

---

## 2. Cast of characters

| Role | In our example | Job |
| --- | --- | --- |
| **Resource owner** | You | Owns the data and grants permission |
| **Client** | Our web app | Wants access on the user's behalf |
| **Authorization server** | Google (`accounts.google.com`) | Authenticates the user, issues codes and tokens |
| **Resource server** | Google APIs / `openidconnect.googleapis.com` | Accepts the access token and returns data |
| **Authorization code** | Short-lived string | Proves the user consented; exchanged for tokens |
| **Access token** | Bearer token | Sent on API calls |
| **ID token** | JWT | Tells the client who signed in |
| **Refresh token** | Long-lived token | Gets new access tokens without another login |

---

## 3. The authorization code flow (with PKCE)

```
Browser / App ──(1) consent URL: client_id, redirect_uri, scope,
                        state, nonce, code_challenge ─────────────▶ Authorization Server
              ◀─(2) redirect back with ?code=...&state=... ────────
App backend   ──(3) code + code_verifier + client_secret ─────────▶ Token endpoint
              ◀─(4) access_token + id_token (+ refresh_token) ─────
App backend   ──(5) Authorization: Bearer <access_token> ─────────▶ Resource server
```

Why this shape?

1. The **code travels through the browser**, where it can be observed, so it is
   short-lived and **single-use**.
2. The **client secret and tokens never touch the browser**; the exchange happens
   on the backend over a direct TLS connection.
3. **PKCE** binds the code to the client that started the flow, so a stolen code is
   useless without the matching `code_verifier`.

---

## 4. PKCE: verifier and challenge

PKCE (Proof Key for Code Exchange, "pixy") adds two values:

```bash
VERIFIER=$(openssl rand -hex 32)
CHALLENGE=$(printf %s "$VERIFIER" | openssl dgst -sha256 -binary \
  | openssl base64 -A | tr '+/' '-_' | tr -d '=')
```

- `VERIFIER` — 32 random bytes written as 64 hex characters. Keep it on the
  backend; it is never sent in the browser redirect.
- `CHALLENGE` — `BASE64URL(SHA256(ASCII(VERIFIER)))`, with `+` → `-`, `/` → `_`,
  and `=` padding removed.

The challenge goes out with the authorization request. The verifier is sent only
when swapping the code for tokens. The authorization server hashes the verifier and
compares it with the stored challenge.

**Why it matters**

- Public clients (SPAs, mobile apps) cannot keep a client secret. PKCE is their
  protection instead.
- An attacker who intercepts the authorization code still cannot redeem it.
- Combined with single-use codes, a replay of the same code fails even if the
  first exchange had the wrong verifier.

`code_challenge_method` should be **`S256`**; `plain` exists but gives almost no
protection.

---

## 5. `state` and `nonce`

Two different random values, two different jobs:

| Value | Sent where | Checked where | Protects against |
| --- | --- | --- | --- |
| `state` | Authorization request; returned in the redirect | Client, before exchanging the code | CSRF / login-CSRF, mixing up parallel flows |
| `nonce` | Authorization request (OIDC) | Client, inside the ID token claims | Replayed or injected ID tokens |

```bash
STATE=$(openssl rand -hex 8)
NONCE=$(openssl rand -hex 8)
```

Generate fresh values for every login attempt and store them server-side (or in a
secure, per-session cookie). If the `state` coming back does not match, stop.

---

## 6. Endpoints and setup

| Purpose | URL |
| --- | --- |
| Create a Google OAuth client | https://console.cloud.google.com/ |
| Interactive playground | https://developers.google.com/oauthplayground/ |
| Authorization endpoint | `https://accounts.google.com/o/oauth2/v2/auth` |
| Token endpoint | `https://oauth2.googleapis.com/token` |
| UserInfo endpoint | `https://openidconnect.googleapis.com/v1/userinfo` |
| Revocation endpoint | `https://oauth2.googleapis.com/revoke` |
| Decode / inspect a JWT | https://jwt.io |

For this lab the redirect URI is `http://127.0.0.1:8080/callback`. Google only
redirects to URIs that are registered exactly on the client, so add it in the
console before starting.

Scopes:

- `openid` — request an ID token (turns the flow into OIDC).
- `email` — include the email and `email_verified`.
- `profile` — include name and picture.

`access_type=offline` with `prompt=consent` asks for a **refresh token**.

---

## 7. Walkthrough in the terminal

Set the client credentials once (export them in your shell; never commit them):

```bash
export GOOGLE_CLIENT_ID="...apps.googleusercontent.com"
export GOOGLE_CLIENT_SECRET="..."
```

### Step 1 — Build the PKCE material

```bash
VERIFIER=$(openssl rand -hex 32)
CHALLENGE=$(printf %s "$VERIFIER" | openssl dgst -sha256 -binary \
  | openssl base64 -A | tr '+/' '-_' | tr -d '=')
STATE=$(openssl rand -hex 8)
NONCE=$(openssl rand -hex 8)
echo "$STATE $NONCE"
```

### Step 2 — Build the consent URL

```bash
URL="https://accounts.google.com/o/oauth2/v2/auth?client_id=$GOOGLE_CLIENT_ID&redirect_uri=http://127.0.0.1:8080/callback&response_type=code&scope=openid%20email%20profile&state=$STATE&nonce=$NONCE&code_challenge=$CHALLENGE&code_challenge_method=S256&access_type=offline&prompt=consent"
echo "$URL" | tr '&?' '\n\n'
```

Open the URL, sign in, and consent. Google redirects to the callback with a `code`.
That code is single-use and short-lived.

### Step 3 — Swap the code for tokens

```bash
RESPONSE=$(curl -s -X POST https://oauth2.googleapis.com/token \
  -d "client_id=$GOOGLE_CLIENT_ID" \
  -d "client_secret=$GOOGLE_CLIENT_SECRET" \
  -d "code=$CODE" \
  -d "redirect_uri=http://127.0.0.1:8080/callback" \
  -d "grant_type=authorization_code" \
  -d "code_verifier=$VERIFIER")
echo "$RESPONSE" | jq '{expires_in, token_type, scope,
  access_token: .access_token[:12],
  id_token: .id_token[:12],
  refresh_token: .refresh_token[:6]}'
```

A successful response contains `access_token`, `id_token`, and (with offline
access) `refresh_token`.

### Step 4 — Read the ID token claims

The ID token is a JWT: three base64url parts (`header.payload.signature`). Decode
the payload locally to inspect it — but never trust it until the signature and
claims are verified.

```bash
echo "$IDTOKEN" | jq -R 'split(".")[1]
  | gsub("-";"+") | gsub("_";"/")
  | . + ("=" * ((4 - (length % 4)) % 4))
  | @base64d | fromjson
  | {iss, aud, sub, nonce, exp, email_verified}'
```

Check that:

- `iss` is the expected issuer (`https://accounts.google.com` for Google),
- `aud` is **your** client ID,
- `exp` is in the future,
- `nonce` equals the value you generated,
- `email_verified` is what your app requires.

### Step 5 — Use the access token

```bash
curl -s https://openidconnect.googleapis.com/v1/userinfo \
  -H "Authorization: Bearer $ACCESS" | jq '{sub, name, email_verified}'
```

The access token is a **bearer** credential: whoever holds it can use it. Keep it
server-side, send it only over HTTPS, and never log it.

---

## 8. What the tokens actually are

| Token | Format | Audience | Use |
| --- | --- | --- | --- |
| **Access token** | Usually opaque | Resource server | Authorizes API calls |
| **ID token** | JWT (signed) | The client | Tells the client who authenticated |
| **Refresh token** | Opaque | Token endpoint | Obtains new access tokens |

### JWT anatomy

```
header.payload.signature
  │       │        └── signature over "header.payload"
  │       └── JSON claims, base64url-encoded (readable, not encrypted)
  └── {"alg":"RS256","typ":"JWT","kid":"..."}
```

A JWT is **signed, not encrypted**. Anyone can read the payload. Signing proves it
was issued by the holder of the private key; verification uses the provider's
public key (fetched from its JWKS endpoint and cached).

### Sample token (teaching only)

```
eyJhbGciOiJSUzI1NiIsInR5cCI6IkpXVCIsImtpZCI6InNhbXBsZS1rZXktMSJ9.eyJpc3MiOiJodHRwczovL2xvZ2luLmV4YW1wbGUuY29tIiwic3ViIjoiMTEwMTY5NDg0NDc0Mzg2Mjc2MzM0IiwiYXVkIjoic2hvcG5lc3Qtd2ViIiwiaWF0IjoxNzkzMDAwMDAwLCJleHAiOjQxMDI0NDQ4MDAsIm5hbWUiOiJBc2hhIFJhbyIsImVtYWlsIjoiYXNoYUBleGFtcGxlLmNvbSIsImVtYWlsX3ZlcmlmaWVkIjp0cnVlfQ.P-3Fu_FEezLB_CUz-XTUY8ljM4oYspTNAAXgrgdShoWys6TBiya76CWYY4GHqMJlaLtk-H_lxiSw-7U81PGgkgbKziYMwleBAuJfJj-isQdTEvOCUgeJOyAZjbKmoin7GfHYfPGw4OF-tLPYkQL8L-mx2xoge071oXXfXGXftIwOL36lD64ZgBha8dcjhAPulxqdXYzpXDns5NX-fctlJbllDA3g7W4uaYh4EfdqLrDThpCGGxL-6Q2xCPTTW1Pq2q_6yDcjkNDLkr6N1uoYCs2ancvCAuLPsssZ-POWkgK8TZRGTWh8cxYyA9AkP1nFl5jOqZhrx7Is4TL9Ms75wA
```

Decoded header:

```json
{ "alg": "RS256", "typ": "JWT", "kid": "sample-key-1" }
```

Decoded payload:

```json
{
  "iss": "https://login.example.com",
  "sub": "110169484474386276334",
  "aud": "shopnest-web",
  "iat": 1793000000,
  "exp": 4102444800,
  "name": "Asha Rao",
  "email": "asha@example.com",
  "email_verified": true
}
```

### Claim reference

| Claim | Meaning | What the client should do |
| --- | --- | --- |
| `iss` | Issuer | Must match the expected provider |
| `sub` | Stable subject id for the user | Use as the account key; never as an email |
| `aud` | Audience (client ID) | Must equal your client ID |
| `iat` | Issued-at (seconds since epoch) | Sanity-check, not the main freshness check |
| `exp` | Expiry | Must be in the future; allow small clock skew |
| `name` | Display name | Show only; not an identity key |
| `email` | Email address | Use with care; may be absent or change |
| `email_verified` | Provider has verified the email | Gate features that depend on verified email |
| `nonce` | Echo of the request nonce | Must equal the value you sent |

### Sample public key (for jwt.io signature verification)

```
-----BEGIN PUBLIC KEY-----
MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEApEz52lT/z5sLeeY1TjJf
Mbol1j1rvPLDi6v52OvXPku4y6jMwC0ZHhkF7dhgWnMExQAQSogx9Est9YvlbCgc
3mnX6ozd8sdFRb1sV+WxGz9z0f1pjg/8QxtD7FFpRggY8OF+j+l6RlheXCJW4C9U
YR93DdriXoU47ZvAClfDxQl+1B8ZxEelYuWy+L+iB3vJNYLWxj8dBcZl6IzHgeuc
Zstl36+P1j13N+lIzbOtlG+vhFs7Wk16OV2+QgvDxJw/di/QuV62L7ZKtP4KFlhp
0SG9julcv9OhDN3+EjxVeSP7WvEX2CEEe7zhc2N727zyJGucJ8MNAThWWPHzMOs0
zQIDAQAB
-----END PUBLIC KEY-----
```

Paste the token and this key into jwt.io to see the signature turn valid. This key
pair is a sample and must not be used for anything real.

---

## 9. Refresh, revoke, and failure demos

### Refresh an access token

```bash
OLD_ACCESS=$ACCESS
RESPONSE=$(curl -s -X POST https://oauth2.googleapis.com/token \
  -d "client_id=$GOOGLE_CLIENT_ID" \
  -d "client_secret=$GOOGLE_CLIENT_SECRET" \
  -d "grant_type=refresh_token" \
  -d "refresh_token=$REFRESH")
ACCESS=$(echo "$RESPONSE" | jq -r .access_token)
echo "$RESPONSE" | jq -c '{expires_in, token_type,
  new_refresh_token: has("refresh_token"),
  new_id_token: has("id_token")}'

# Old token may still work until it expires; the new one definitely does.
curl -s -o /dev/null -w "%{http_code}\n" \
  https://openidconnect.googleapis.com/v1/userinfo \
  -H "Authorization: Bearer $OLD_ACCESS"
curl -s -o /dev/null -w "%{http_code}\n" \
  https://openidconnect.googleapis.com/v1/userinfo \
  -H "Authorization: Bearer $ACCESS"
```

Refresh tokens are long-lived and powerful. Store them server-side, rotate them
when the provider issues a new one, and treat them as secrets.

### Revoke

```bash
curl -s -o /dev/null -w "%{http_code}\n" -X POST \
  https://oauth2.googleapis.com/revoke -d "token=$REFRESH"

# The refresh grant now fails...
curl -s -X POST https://oauth2.googleapis.com/token \
  -d "client_id=$GOOGLE_CLIENT_ID" \
  -d "client_secret=$GOOGLE_CLIENT_SECRET" \
  -d "grant_type=refresh_token" \
  -d "refresh_token=$REFRESH" | jq -c .

# ...and already-issued access tokens are rejected too.
curl -s -o /dev/null -w "%{http_code}\n" \
  https://openidconnect.googleapis.com/v1/userinfo \
  -H "Authorization: Bearer $ACCESS"
```

### Two helpers to repeat the flow

```bash
exchange() {
  curl -s -o /tmp/answer.json -w "HTTP %{http_code}\n" \
    -X POST https://oauth2.googleapis.com/token \
    -d "client_id=$GOOGLE_CLIENT_ID" \
    -d "client_secret=$GOOGLE_CLIENT_SECRET" \
    -d "code=$1" \
    -d "redirect_uri=http://127.0.0.1:8080/callback" \
    -d "grant_type=authorization_code" \
    -d "code_verifier=$2"
  jq -c '{error, error_description, expires_in, token_type}
    | with_entries(select(.value != null))' /tmp/answer.json
}

newlogin() {
  VERIFIER=$(openssl rand -hex 32)
  CHALLENGE=$(printf %s "$VERIFIER" | openssl dgst -sha256 -binary \
    | openssl base64 -A | tr '+/' '-_' | tr -d '=')
  STATE=$(openssl rand -hex 8)
  NONCE=$(openssl rand -hex 8)
  URL="https://accounts.google.com/o/oauth2/v2/auth?client_id=$GOOGLE_CLIENT_ID&redirect_uri=http://127.0.0.1:8080/callback&response_type=code&scope=openid%20email%20profile&state=$STATE&nonce=$NONCE&code_challenge=$CHALLENGE&code_challenge_method=S256&access_type=offline&prompt=consent"
}
```

### Failure cases worth seeing

```bash
NEWCODE=paste-the-code-here

# Wrong verifier: the exchange fails with invalid_grant.
exchange "$NEWCODE" "this-is-not-the-verifier"

# Right verifier after the failed attempt: the code is already burned,
# so this fails too. Authorization codes are single-use.
exchange "$NEWCODE" "$VERIFIER"
```

Typical error body:

```json
{
  "error": "invalid_grant",
  "error_description": "Bad Request"
}
```

`invalid_grant` is deliberately vague. It covers a wrong verifier, a reused code,
an expired code, a mismatched `redirect_uri`, and a revoked refresh token. Do not
build logic that depends on a more specific message.

---

## 10. Security checklist

- **Always verify `state`** on the callback before exchanging the code.
- **Always verify `nonce`** in the ID token; this is what stops token replay.
- **Use PKCE with `S256`** even for confidential clients.
- **Never ship the client secret** in a browser, mobile app, or public repo.
- **Register exact redirect URIs**; no wildcards, no open redirects.
- **Keep tokens server-side**; access tokens are bearer credentials.
- **Verify JWT signatures** against the provider's JWKS, and validate `iss`,
  `aud`, `exp`, and `nonce`. Decoding is not verification.
- **Treat authorization codes as single-use and short-lived**; never retry a code
  after a failed exchange.
- **Prefer short access-token lifetimes** and rotate refresh tokens.
- **Log events, not secrets** — never print tokens, codes, or verifiers.
- **Support revocation** so users can disconnect the app.

---

## 11. Cheat sheet

| Thing | Value / command |
| --- | --- |
| Verifier | `openssl rand -hex 32` |
| Challenge | `base64url(SHA256(verifier))`, no padding |
| Challenge method | `S256` |
| State / nonce | `openssl rand -hex 8` each |
| Grant type (login) | `authorization_code` |
| Grant type (renew) | `refresh_token` |
| Token auth | `Authorization: Bearer <access_token>` |
| ID token | JWT — signed, readable, verify before trusting |
| Access token | Bearer — opaque, short-lived, don't parse |
| Refresh token | Secret — long-lived, server-side only |
| Reuse a code | `invalid_grant` |
| Revoke | `POST https://oauth2.googleapis.com/revoke` |

The one-sentence summary: **the browser gets a short-lived, single-use code bound
to a PKCE verifier; the backend trades that code plus its secret for tokens; the
access token calls APIs and the signed ID token tells the app who logged in.**
