import * as Auth from 'expo-auth-session';
import * as Secure from 'expo-secure-store';

export const redirectUri = 'com.pushpak.mystify.login://callback';
const endpoints = {
  authorizationEndpoint: 'https://accounts.spotify.com/authorize',
  tokenEndpoint: 'https://accounts.spotify.com/api/token',
};
const key = 'mystify.spotify.v1';
type Credentials = { clientId: string; refreshToken: string };
let credentials: Credentials | null = null;
let access = '',
  expires = 0,
  blockedUntil = 0;
let renewing: Promise<void> | null = null;
let epoch = 0;

async function save(clientId: string, token: Auth.TokenResponse, expected: number) {
  if (expected !== epoch) throw Error('Session closed.');
  const refreshToken = token.refreshToken || credentials?.refreshToken;
  if (!refreshToken || !token.accessToken) throw Error('Please sign in again.');
  const next = { clientId, refreshToken };
  await Secure.setItemAsync(key, JSON.stringify(next));
  if (expected !== epoch) {
    await Secure.deleteItemAsync(key);
    throw Error('Session closed.');
  }
  credentials = next;
  access = token.accessToken;
  expires = Date.now() + 1000 * ((token.expiresIn ?? 3600) - 60);
}
export async function restore() {
  const stored = await Secure.getItemAsync(key);
  if (stored) credentials = JSON.parse(stored);
  return !!credentials;
}
export async function signIn(clientId: string) {
  if (!/^[a-zA-Z0-9]{32}$/.test(clientId))
    throw Error('Enter the 32-character Spotify Client ID from your dashboard.');
  const expected = ++epoch;
  const request = new Auth.AuthRequest({
    clientId,
    redirectUri,
    usePKCE: true,
    responseType: Auth.ResponseType.Code,
    scopes: [
      'playlist-read-private',
      'playlist-read-collaborative',
      'user-library-read',
      'user-library-modify',
      'user-read-playback-state',
      'user-modify-playback-state',
    ],
  });
  const result = await request.promptAsync(endpoints);
  if (result.type === 'cancel' || result.type === 'dismiss') return false;
  if (result.type !== 'success' || !result.params.code || !request.codeVerifier)
    throw Error('Spotify could not sign in. Check the client ID and redirect URI.');
  const token = await Auth.exchangeCodeAsync(
    {
      clientId,
      redirectUri,
      code: result.params.code,
      extraParams: { code_verifier: request.codeVerifier },
    },
    endpoints,
  );
  await save(clientId, token, expected);
  return true;
}
export async function logout() {
  epoch++;
  credentials = null;
  access = '';
  expires = 0;
  await Secure.deleteItemAsync(key);
}
async function renew() {
  if (!credentials) throw Error('Please sign in.');
  const expected = epoch;
  const { clientId, refreshToken } = credentials;
  try {
    const token = await Auth.refreshAsync({ clientId, refreshToken }, endpoints);
    await save(clientId, token, expected);
  } catch {
    throw Error('Could not refresh Spotify. Check your connection or disconnect and sign in again.');
  }
}
export async function api(path: string, method = 'GET', body?: object, retry = true): Promise<any> {
  if (Date.now() < blockedUntil)
    throw Error('Spotify is rate limiting this app. Please wait before retrying.');
  if (!access || Date.now() >= expires) {
    renewing ??= renew().finally(() => {
      renewing = null;
    });
    await renewing;
  }
  const expected = epoch;
  const response = await fetch('https://api.spotify.com/v1' + path, {
    method,
    headers: { Authorization: 'Bearer ' + access, 'Content-Type': 'application/json' },
    body: body ? JSON.stringify(body) : undefined,
  });
  if (expected !== epoch) throw Error('Session closed.');
  if (response.status === 401 && retry) {
    expires = 0;
    return api(path, method, body, false);
  }
  if (response.status === 429) {
    const wait = Number(response.headers.get('Retry-After')) || 30;
    blockedUntil = Date.now() + wait * 1000;
    throw Error('Spotify request limit reached. Retry in ' + wait + ' seconds.');
  }
  if (response.status === 403)
    throw Error('Spotify denied access. Check Premium, account access and device restrictions.');
  if (response.status === 404)
    throw Error('Unavailable. For playback, open Spotify and play a track on your device first.');
  if (!response.ok) throw Error('Spotify returned ' + response.status + '. Try again or reconnect.');
  const raw = await response.text();
  return raw ? JSON.parse(raw) : null;
}
