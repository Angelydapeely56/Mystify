import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import {
  activeLine,
  blank,
  labels,
  parseLyrics,
  removeSong,
  shuffled,
  spotifyRows,
  time,
  toggle,
} from '../src/model.ts';
import { tagLength, parseTags } from '../src/tags.ts';

test('File names can provide Unicode titles and artists', () => {
  assert.deepEqual(labels('Artist - Part_1 - Demo.mp3'), { artist: 'Artist', title: 'Part 1 – Demo' });
  assert.deepEqual(labels('শব্দ.flac'), { artist: 'On this device', title: 'শব্দ' });
});
test('Removing a song cleans all playlists without mutating other entries', () => {
  const before = {
    ...blank,
    songs: [{ id: 'a' }, { id: 'b' }],
    mixes: [{ ids: ['a', 'b'] }, { ids: ['b'] }],
  };
  const after = removeSong(before, 'b');
  assert.deepEqual(after.songs, [{ id: 'a' }]);
  assert.deepEqual(after.mixes, [{ ids: ['a'] }, { ids: [] }]);
  assert.equal(before.songs.length, 2);
});
test('Playlist membership is reversible', () => {
  assert.deepEqual(toggle(toggle(['a'], 'b'), 'b'), ['a']);
});
test('Queue shuffle preserves duplicates and source order in the original array', () => {
  const ids = ['a', 'b', 'a', 'c'],
    result = shuffled(ids, () => 0);
  assert.notDeepEqual(result, ids);
  assert.deepEqual(result.sort(), ['a', 'a', 'b', 'c']);
  assert.deepEqual(ids, ['a', 'b', 'a', 'c']);
});
test('LRC parser sorts repeated timestamps and applies millisecond offsets', () => {
  const lines = parseLyrics('[offset:+200]\n[00:02.50][00:05.200]two\n[00:01.2]one\n[99:92]bad');
  assert.deepEqual(lines, [
    { at: 1, text: 'one' },
    { at: 2.3, text: 'two' },
    { at: 5, text: 'two' },
  ]);
  assert.equal(activeLine(lines, 0.7), -1);
  assert.equal(activeLine(lines, 2.3), 1);
  assert.equal(activeLine(lines, 7), 2);
  assert.equal(activeLine([], 0), -1);
});
test('Unknown duration and long tracks display safely', () => {
  assert.equal(time(NaN), '0:00');
  assert.equal(time(-1), '0:00');
  assert.equal(time(3672.4), '61:12');
});
test('Spotify results read new and legacy wrappers and omit missing and local items', () => {
  const track = { uri: 'spotify:track:abc', type: 'track' };
  assert.deepEqual(
    spotifyRows({ items: [null, { item: track }, { track }, { item: { ...track, is_local: true } }] }),
    [track, track],
  );
  assert.deepEqual(spotifyRows({ tracks: { items: [track] } }), [track]);
});
test('ID3 reader bounds metadata and rejects corrupt frames', () => {
  assert.equal(tagLength(Uint8Array.from([73, 68, 51, 4, 0, 0, 0, 0, 1, 2])), 130);
  assert.equal(tagLength(Uint8Array.from([73, 68, 51, 4, 0, 0, 127, 127, 127, 127])), 0);
  assert.deepEqual(parseTags(3, Buffer.from('TIT2ffffffff')), {});
});
test('ID3 text and image data are separated from audio', () => {
  function frame(name, data) {
    return Buffer.concat([Buffer.from(name), Buffer.from([0, 0, 0, data.length, 0, 0]), data]);
  }
  const tag = Buffer.concat([
    frame('TIT2', Buffer.from([3, 84, 101, 115, 116])),
    frame('TPE1', Buffer.from([1, 255, 254, 65, 0])),
    frame('APIC', Buffer.from([0, 105, 109, 97, 103, 101, 0, 3, 0, 255, 216, 255, 0])),
  ]);
  const data = parseTags(3, tag);
  assert.equal(data.title, 'Test');
  assert.equal(data.artist, 'A');
  assert.deepEqual([...data.cover], [255, 216, 255, 0]);
});
test('Android callback, APK profile and playback permissions match the project', () => {
  const read = (p) => readFileSync(new URL('../' + p, import.meta.url), 'utf8');
  const cfg = JSON.parse(read('app.json')).expo;
  assert.ok(read('src/spotifyApi.ts').includes(cfg.scheme + '://callback'));
  assert.equal(JSON.parse(read('eas.json')).build.preview.android.buildType, 'apk');
  assert.ok(cfg.android.blockedPermissions.includes('android.permission.RECORD_AUDIO'));
  assert.equal(cfg.plugins.find((p) => p[0] === 'expo-audio')[1].enableBackgroundPlayback, true);
});
