export type Song = {
  id: string;
  file: string;
  cover?: string;
  title: string;
  artist: string;
  liked: boolean;
  starts: number;
  last: number;
  tint: number;
  size: number;
  original: string;
};
export type Mix = { id: string; name: string; ids: string[] };
export type Library = { songs: Song[]; mixes: Mix[]; accent: number; history: boolean };
export const blank: Library = { songs: [], mixes: [], accent: 0, history: true };

export function labels(filename: string) {
  const clean = filename
    .replace(/\.[^.]+$/, '')
    .replace(/_/g, ' ')
    .trim();
  const parts = clean.split(/\s+[-–—]\s+/);
  const artist = parts.length > 1 ? parts.shift()!.trim() : 'On this device';
  return { artist, title: parts.join(' – ').trim() || filename };
}

export function removeSong(library: Library, id: string): Library {
  return {
    ...library,
    songs: library.songs.filter((s) => s.id !== id),
    mixes: library.mixes.map((m) => ({ ...m, ids: m.ids.filter((i) => i !== id) })),
  };
}

export function toggle(ids: string[], id: string) {
  return ids.includes(id) ? ids.filter((i) => i !== id) : [...ids, id];
}

export function time(seconds: number) {
  const n = Number.isFinite(seconds) ? Math.max(0, Math.floor(seconds)) : 0;
  return Math.floor(n / 60) + ':' + String(n % 60).padStart(2, '0');
}

export type Line = { at: number; text: string };
export function parseLyrics(raw: string): Line[] {
  const offset = Number(raw.match(/\[offset:([+-]?\d+)\]/i)?.[1] ?? 0) / 1000;
  const result: Line[] = [];
  for (const line of raw.split(/\r?\n/)) {
    const stamps = /\[(\d{1,3}):([0-5]\d)(?:[.:](\d{1,3}))?\]/g;
    const text = line.replace(stamps, '').trim();
    if (!text) continue;
    for (const [, min, sec, part] of line.matchAll(stamps)) {
      const at = Number(min) * 60 + Number(sec) + Number('0.' + (part || '0')) - offset;
      result.push({ at: Math.max(0, at), text });
    }
  }
  return result.sort((a, b) => a.at - b.at);
}
export function activeLine(lines: Line[], position: number) {
  let lo = 0,
    hi = lines.length;
  while (lo < hi) {
    const mid = (lo + hi) >>> 1;
    if (lines[mid].at <= position) lo = mid + 1;
    else hi = mid;
  }
  return lo - 1;
}

export function shuffled<T>(list: T[], random = Math.random) {
  const out = list.slice();
  for (let i = out.length - 1; i > 0; i--) {
    const j = Math.floor(random() * (i + 1));
    [out[i], out[j]] = [out[j], out[i]];
  }
  return out;
}

export function spotifyRows(data: any): any[] {
  return (data?.tracks?.items ?? data?.items ?? [])
    .map((r: any) => (r?.type ? r : (r?.item ?? r?.track)))
    .filter((r: any) => r?.uri && !r.is_local && ['track', 'playlist', 'album'].includes(r.type));
}
