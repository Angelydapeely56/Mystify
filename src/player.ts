import { useState, useRef, useEffect } from 'react';
import { Alert } from 'react-native';
import { useAudioPlaylist, useAudioPlaylistStatus, setAudioModeAsync } from 'expo-audio';
import { shuffled, type Song } from './model';
import { songFile } from './storage';

const locks = { showNextTrack: true, showPreviousTrack: true };
export function usePlayer(songs: Song[], record: (id: string) => void) {
  const native = useAudioPlaylist({ updateInterval: 450 });
  const status = useAudioPlaylistStatus(native);
  const [ids, setIds] = useState<string[]>([]);
  const index = status.currentIndex;
  const map = new Map(songs.map((t) => [t.id, t]));
  const queue = ids.map((id) => map.get(id)!);
  const song = map.get(ids[index]);
  const last = useRef('');
  const locked = useRef(false);

  useEffect(() => {
    setAudioModeAsync({
      playsInSilentMode: true,
      interruptionMode: 'doNotMixPersistent',
      shouldPlayInBackground: true,
    }).catch(() =>
      Alert.alert(
        'Background playback unavailable',
        'Try the installed APK to test lock screen controls.',
      ),
    );
    const sub = native.addListener('playlistStatusUpdate', (event: any) => {
      if (event.error) {
        native.pause();
        Alert.alert(
          'Cannot play this track',
          'Try a different file or codec. You can skip this track or remove it from the library.',
        );
      }
    });
    return () => sub.remove();
  }, [native]);
  useEffect(() => {
    if (!song || !status.playing || status.isBuffering) return;
    if (last.current !== song.id) {
      last.current = song.id;
      record(song.id);
    }
    const meta = {
      title: song.title,
      artist: song.artist,
      ...(song.cover ? { artworkUrl: song.cover } : {}),
    };
    try {
      if (locked.current) native.updateLockScreenMetadata(meta);
      else {
        native.setActiveForLockScreen(true, meta, locks);
        locked.current = true;
      }
    } catch {
      /* A host without the foreground service can still play in the app. */
    }
  }, [song?.id, song?.title, song?.artist, status.playing, status.isBuffering]);

  function clear() {
    native.clear();
    if (locked.current) native.clearLockScreenControls();
    locked.current = false;
    last.current = '';
    setIds([]);
  }
  const source = (t: Song) => ({ uri: songFile(t).uri, name: t.title });
  function play(list: Song[], at = 0) {
    const target = list[at];
    if (!target) return;
    if (!songFile(target).exists) {
      Alert.alert('Missing file', 'Remove this entry and import the audio again.');
      return;
    }
    native.clear();
    for (const item of list) native.add(source(item));
    setIds(list.map((t) => t.id));
    last.current = '';
    native.skipTo(at);
    native.play();
  }
  function toggle() {
    if (status.playing) native.pause();
    else if (song) {
      if (status.duration > 0 && status.currentTime >= status.duration - 0.1) native.skipTo(index);
      native.play();
    }
  }
  function insert(t: Song, next: boolean) {
    if (!ids.length) {
      play([t]);
      return;
    }
    const pos = next ? index + 1 : ids.length;
    native.insert(source(t), pos);
    setIds([...ids.slice(0, pos), t.id, ...ids.slice(pos)]);
  }
  function remove(at: number) {
    if (ids.length === 1) {
      clear();
      return;
    }
    native.remove(at);
    setIds(ids.filter((_, i) => i !== at));
  }
  function forget(id: string) {
    if (!ids.includes(id)) return;
    if (ids.every((i) => i === id)) {
      clear();
      return;
    }
    for (let i = ids.length - 1; i >= 0; i--) if (ids[i] === id) native.remove(i);
    setIds(ids.filter((i) => i !== id));
  }
  function shuffle() {
    const tail = shuffled(queue.slice(index + 1));
    for (let i = ids.length - 1; i > index; i--) native.remove(i);
    for (const t of tail) native.add(source(t));
    setIds([...ids.slice(0, index + 1), ...tail.map((t) => t.id)]);
  }
  function seek(seconds: number) {
    native.seekTo(Math.max(0, seconds)).catch(() => Alert.alert('Unable to seek'));
  }
  return {
    native,
    song,
    status,
    queue,
    index,
    play,
    clear,
    toggle,
    insert,
    remove,
    forget,
    shuffle,
    seek,
    next: () => {
      if (index === ids.length - 1 && status.loop !== 'all') {
        native.pause();
        native.skipTo(0);
      } else native.next();
    },
    prev: () => {
      if (status.currentTime > 3 || (index === 0 && status.loop !== 'all')) seek(0);
      else native.previous();
    },
    repeat: () => {
      native.loop = status.loop === 'none' ? 'all' : status.loop === 'all' ? 'single' : 'none';
    },
    jump: (i: number) => {
      native.skipTo(i);
      native.play();
    },
  };
}
export type Player = ReturnType<typeof usePlayer>;
