import { Directory, File, FileMode, Paths } from 'expo-file-system';
import * as Picker from 'expo-document-picker';
import { randomUUID } from 'expo-crypto';
import { labels, parseLyrics, type Song } from './model';

import { parseTags, tagLength } from './tags';

async function tags(file: File, id: string) {
  const h = file.open(FileMode.ReadOnly);
  try {
    const header = await h.readBytes(10);
    const length = tagLength(header);
    if (!length || length > file.size - 10) return {};
    const { cover, ...details } = parseTags(header[3], await h.readBytes(length));
    if (!cover) return details;
    const picture = new File(music, id + (cover[0] === 137 ? '.png' : '.jpg'));
    await picture.write(cover.slice());
    return { ...details, cover: picture.uri };
  } finally {
    h.close();
  }
}

const music = new Directory(Paths.document, 'mystify');
export const songFile = (s: Song) => new File(music, s.file);
export const lyricFile = (s: Song) => new File(music, s.id + '.lrc');
export function erase(s: Song) {
  for (const f of [songFile(s), lyricFile(s), ...(s.cover ? [new File(s.cover)] : [])])
    if (f.exists) f.delete();
}

export async function importSongs(existing: Song[]) {
  const selected = await Picker.getDocumentAsync({
    type: 'audio/*',
    multiple: true,
    copyToCacheDirectory: true,
  });
  const added: Song[] = [];
  let skipped = 0,
    failed = 0;
  if (!selected.canceled) {
    music.create({ intermediates: true, idempotent: true });
    const known = new Set(existing.map((s) => s.original + ':' + s.size));
    for (const a of selected.assets) {
      const source = new File(a.uri);
      try {
        const size = a.size ?? source.size;
        const key = a.name + ':' + size;
        if (known.has(key)) {
          skipped++;
          continue;
        }
        const id = randomUUID();
        const file = id + (a.name.match(/\.[a-z0-9]{1,6}$/i)?.[0] ?? '.audio');
        const dest = new File(music, file);
        if (!size || !source.exists) throw Error('Unreadable audio');
        await source.copy(dest);
        if (!dest.exists || dest.size !== size) {
          if (dest.exists) dest.delete();
          throw Error('Incomplete copy');
        }
        const details = await tags(dest, id).catch(() => ({}));
        added.push({
          id,
          file,
          ...labels(a.name),
          ...details,
          liked: false,
          last: 0,
          starts: 0,
          tint: (existing.length + added.length) % 6,
          original: a.name,
          size,
        });
        known.add(key);
      } catch {
        failed++;
      } finally {
        // Only discard picker-created cache copies, never files from the user's library.
        if (source.uri.startsWith(Paths.cache.uri + (Paths.cache.uri.endsWith('/') ? '' : '/'))) {
          try {
            if (source.exists) source.delete();
          } catch {}
        }
      }
    }
  }
  return { added, skipped, failed };
}

export async function attachLyrics(s: Song) {
  const pick = await Picker.getDocumentAsync({ type: '*/*', copyToCacheDirectory: true });
  if (pick.canceled) return;
  const f = new File(pick.assets[0].uri);
  if (f.size > 512000) throw Error('Choose a text LRC file under 500 KB.');
  const raw = await f.text();
  const parsed = parseLyrics(raw);
  if (!parsed.length) throw Error('Choose an LRC file with lines starting with [mm:ss.xx].');
  await lyricFile(s).write(raw);
  return parsed;
}
