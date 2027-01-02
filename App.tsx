import React, { useState, useEffect, useMemo } from 'react';
import {
  View,
  Text,
  Pressable,
  Image,
  FlatList,
  ScrollView,
  Alert,
  Modal,
  KeyboardAvoidingView,
  ActivityIndicator,
} from 'react-native';
import { StatusBar } from 'expo-status-bar';
import { SafeAreaProvider, SafeAreaView } from 'react-native-safe-area-context';
import { LinearGradient } from 'expo-linear-gradient';
import { randomUUID } from 'expo-crypto';
import Store from '@react-native-async-storage/async-storage';
import { blank, removeSong, toggle, shuffled, type Library, type Song } from './src/model';
import {
  s,
  Theme,
  Btn,
  Icon,
  Titles,
  Sleeve,
  accents,
  Field,
  panel,
  muted,
  message,
  type IconName,
} from './src/ui';
import { erase, importSongs } from './src/storage';
import { usePlayer } from './src/player';
import { NowPlaying } from './src/NowPlaying';
import Spotify from './src/Spotify';

const key = 'mystify.library.v1';
const tabs = ['Library', 'Playlists', 'Spotify', 'Profile'] as const;
const icons: IconName[] = ['musical-notes', 'albums', 'radio', 'person-circle'];
const views = ['All tracks', 'Liked', 'Recent', 'Most played'] as const;
type Tab = (typeof tabs)[number];

function Main() {
  const [db, setDb] = useState<Library>(blank);
  const [ready, setReady] = useState(false),
    [failure, setFailure] = useState(false);
  const [tab, setTab] = useState<Tab>('Library'),
    [view, setView] = useState<(typeof views)[number]>('All tracks');
  const [query, setQuery] = useState(''),
    [mixId, setMixId] = useState(''),
    [name, setName] = useState('');
  const [full, setFull] = useState(false),
    [busy, setBusy] = useState(false),
    [selected, setSelected] = useState('');
  const [note, setNote] = useState('');
  const [edit, setEdit] = useState(false),
    [title, setTitle] = useState(''),
    [artist, setArtist] = useState('');
  const accent = accents[db.accent],
    { songs, mixes } = db;
  const mix = mixes.find((m) => m.id === mixId),
    target = songs.find((t) => t.id === selected);
  async function load() {
    setFailure(false);
    try {
      const raw = await Store.getItem(key);
      if (raw) {
        const data = JSON.parse(raw);
        if (!Array.isArray(data.songs) || !Array.isArray(data.mixes)) throw Error();
        setDb(data);
      }
      setReady(true);
    } catch {
      setFailure(true);
    }
  }
  useEffect(() => {
    load();
  }, []);
  useEffect(() => {
    if (ready)
      Store.setItem(key, JSON.stringify(db)).catch(() =>
        Alert.alert('Cannot save your library', 'Check free storage on your phone.'),
      );
  }, [db, ready]);
  function update(id: string, change: (t: Song) => Song) {
    setDb((old) => ({ ...old, songs: old.songs.map((t) => (t.id === id ? change(t) : t)) }));
  }
  const like = (t: Song) => update(t.id, (old) => ({ ...old, liked: !old.liked }));
  const p = usePlayer(songs, (id) => {
    if (db.history) update(id, (t) => ({ ...t, starts: t.starts + 1, last: Date.now() }));
  });
  const t = p.song;
  useEffect(() => {
    if (!t && p.queue.length === 0) setFull(false);
  }, [p.queue.length, t?.id]);
  const list = useMemo(() => {
    let out = songs;
    if (tab === 'Playlists' && mix) {
      const map = new Map(songs.map((t) => [t.id, t]));
      out = mix.ids.map((id) => map.get(id)).filter((t): t is Song => !!t);
    } else if (view === 'Liked') out = songs.filter((t) => t.liked);
    else if (view === 'Recent') out = songs.filter((t) => t.last > 0).sort((a, b) => b.last - a.last);
    else if (view === 'Most played')
      out = songs.filter((t) => t.starts > 0).sort((a, b) => b.starts - a.starts);
    const q = query.trim().toLowerCase();
    return q ? out.filter((t) => (t.title + ' ' + t.artist).toLowerCase().includes(q)) : out;
  }, [songs, tab, mix, view, query]);

  function navigate(next: Tab) {
    setTab(next);
    setMixId('');
    setQuery('');
    setNote('');
    setView('All tracks');
  }
  async function add() {
    if (busy) return;
    setBusy(true);
    setNote('');
    try {
      const { added, failed, skipped } = await importSongs(songs);
      if (added.length) {
        setDb((old) => ({ ...old, songs: [...added, ...old.songs] }));
        setQuery('');
        setView('All tracks');
      }
      if (added.length || skipped || failed)
        setNote(
          [
            added.length + ' added',
            skipped ? skipped + ' duplicates skipped' : '',
            failed ? failed + ' unreadable files' : '',
          ]
            .filter(Boolean)
            .join('  ·  '),
        );
    } catch (e) {
      Alert.alert('Import failed', message(e));
    } finally {
      setBusy(false);
    }
  }
  function create(song?: Song) {
    if (!name.trim()) return;
    const id = randomUUID();
    setDb((old) => ({
      ...old,
      mixes: [...old.mixes, { id, name: name.trim(), ids: song ? [song.id] : [] }],
    }));
    setName('');
    if (!song) setMixId(id);
  }
  function toggleMix(id: string, song: Song) {
    setDb((old) => ({
      ...old,
      mixes: old.mixes.map((m) => (m.id === id ? { ...m, ids: toggle(m.ids, song.id) } : m)),
    }));
  }
  function newMix(song?: Song) {
    return (
      <View style={s.row}>
        <View style={{ flex: 1 }}>
          <Field
            placeholder="New playlist name"
            maxLength={55}
            value={name}
            onChangeText={setName}
            returnKeyType="done"
            onSubmitEditing={() => create(song)}
          />
        </View>
        <Btn
          label="Create playlist"
          icon="add"
          text={false}
          primary
          disabled={!name.trim()}
          action={() => create(song)}
        />
      </View>
    );
  }
  function confirmRemove(song: Song) {
    Alert.alert(
      'Remove from Mystify?',
      'This deletes the app copy and its lyrics. Your original audio file stays on your phone.',
      [
        { text: 'Cancel', style: 'cancel' },
        {
          text: 'Remove',
          style: 'destructive',
          onPress: () => {
            setSelected('');
            p.forget(song.id);
            setDb((old) => removeSong(old, song.id));
            try {
              erase(song);
            } catch {
              Alert.alert('An app copy could not be deleted.');
            }
          },
        },
      ],
    );
  }
  if (!ready)
    return (
      <View style={[s.screen, s.center]}>
        {failure ? (
          <Btn label="Could not read library · Retry" action={load} />
        ) : (
          <ActivityIndicator color={accent} />
        )}
      </View>
    );

  const libraryHeader = (
    <View style={{ gap: 15 }}>
      {mix ? (
        <View style={{ gap: 12 }}>
          <View style={s.spread}>
            <Btn label="Playlists" icon="chevron-back" small action={() => navigate('Playlists')} />
            <Btn
              label="Delete playlist"
              text={false}
              icon="trash-outline"
              action={() =>
                Alert.alert('Delete playlist?', 'All audio files will stay in your library.', [
                  { text: 'Cancel', style: 'cancel' },
                  {
                    text: 'Delete',
                    style: 'destructive',
                    onPress: () => {
                      setDb((old) => ({ ...old, mixes: old.mixes.filter((m) => m.id !== mix.id) }));
                      navigate('Playlists');
                    },
                  },
                ])
              }
            />
          </View>
          <Text style={s.title}>{mix.name}</Text>
        </View>
      ) : (
        <>
          <View style={s.spread}>
            <View style={s.row}>
              <Image source={require('./assets/logo.png')} style={{ height: 35, width: 35 }} />
              <Text style={s.h}>Mystify</Text>
            </View>
            <Btn label={busy ? 'Importing…' : 'Import'} small icon="add" disabled={busy} action={add} />
          </View>
          {!songs.length ? (
            <LinearGradient
              colors={['#34264e', '#211a34', '#191721']}
              style={[s.card, { alignItems: 'center', paddingVertical: 26 }]}
            >
              <Image source={require('./assets/logo.png')} style={{ height: 144, width: 144 }} />
              <Text style={[s.title, { textAlign: 'center', fontSize: 28 }]}>Your music, offline</Text>
              <Text style={[s.copy, { textAlign: 'center', maxWidth: 295 }]}>
                Choose audio from your phone. Mystify keeps a private copy for listening offline.
              </Text>
              <Btn
                primary
                label={busy ? 'Importing…' : 'Choose audio files'}
                icon="folder-open-outline"
                action={add}
                disabled={busy}
              />
            </LinearGradient>
          ) : (
            <>
              <View style={s.spread}>
                <Text style={s.title}>Your library</Text>
                <Text style={s.copy}>
                  {songs.length} {songs.length === 1 ? 'track' : 'tracks'}
                </Text>
              </View>
              <ScrollView
                horizontal
                showsHorizontalScrollIndicator={false}
                contentContainerStyle={{ gap: 8 }}
              >
                {views.map((v) => (
                  <Btn key={v} label={v} small selected={view === v} action={() => setView(v)} />
                ))}
              </ScrollView>
            </>
          )}
          {!!note && <Text style={s.copy}>{note}</Text>}
        </>
      )}
      {!!songs.length && (
        <Field placeholder="Search tracks or artists" value={query} onChangeText={setQuery} />
      )}
      {!!list.length && (
        <View style={s.spread}>
          <Btn small primary icon="play" label="Play all" action={() => p.play(list)} />
          <Btn small icon="shuffle" label="Shuffle" action={() => p.play(shuffled(list))} />
        </View>
      )}
    </View>
  );

  const library = (
    <FlatList
      contentContainerStyle={s.stack}
      keyboardShouldPersistTaps="handled"
      data={list}
      keyExtractor={(item) => item.id}
      ListHeaderComponent={libraryHeader}
      ListEmptyComponent={
        mix || songs.length ? (
          <View style={s.card}>
            <Text style={s.copy}>
              {query
                ? 'No matching tracks.'
                : mix
                  ? 'Open a track’s ••• menu in your library to add it here.'
                  : view === 'Liked'
                    ? 'Tap the heart beside a track to save it here.'
                    : 'Play a track to start your listening history.'}
            </Text>
            {mix && !query && <Btn label="Go to library" action={() => navigate('Library')} />}
          </View>
        ) : (
          <View style={s.card}>
            <Text style={s.h}>Already on Spotify?</Text>
            <Text style={s.copy}>
              Find tracks in Spotify or use the installed APK to connect a Premium device.
            </Text>
            <Btn label="Explore Spotify" icon="radio-outline" action={() => navigate('Spotify')} />
          </View>
        )
      }
      renderItem={({ item, index }) => (
        <View style={[s.row, s.line, { gap: 3 }]}>
          <Pressable
            style={[s.row, { flex: 1 }]}
            onPress={() => {
              p.play(list, index);
              setFull(true);
            }}
          >
            <Sleeve song={item} size={49} />
            <Titles
              title={item.title}
              active={t?.id === item.id}
              sub={item.artist + (view === 'Most played' ? '  ·  ' + item.starts + ' starts' : '')}
            />
          </Pressable>
          <Btn
            small
            label={item.liked ? 'Unlike' : 'Like'}
            text={false}
            icon={item.liked ? 'heart' : 'heart-outline'}
            selected={item.liked}
            action={() => like(item)}
          />
          <Btn
            small
            label="Track menu"
            text={false}
            icon="ellipsis-horizontal"
            action={() => {
              setSelected(item.id);
              setName('');
              setEdit(false);
            }}
          />
        </View>
      )}
    />
  );

  const playlists = (
    <ScrollView keyboardShouldPersistTaps="handled" contentContainerStyle={s.stack}>
      <Text style={s.title}>Playlists</Text>
      {newMix()}
      {!mixes.length && (
        <Text style={s.copy}>
          Give your first playlist a name. Use the ••• menu beside a track to add or remove songs.
        </Text>
      )}
      {mixes.map((m, i) => (
        <Pressable key={m.id} style={[s.row, s.line]} onPress={() => setMixId(m.id)}>
          <View
            style={[
              s.center,
              { height: 54, width: 54, borderRadius: 15, backgroundColor: accents[i % 4] + '25' },
            ]}
          >
            <Icon name="albums" color={accents[i % 4]} />
          </View>
          <Titles title={m.name} sub={m.ids.length + (m.ids.length === 1 ? ' track' : ' tracks')} />
          <Icon name="chevron-forward" color={muted} />
        </Pressable>
      ))}
    </ScrollView>
  );

  const profile = (
    <ScrollView contentContainerStyle={s.stack}>
      <Text style={s.title}>Profile</Text>
      <View style={s.card}>
        <Text style={s.label}>ON THIS DEVICE</Text>
        <Text style={[s.title, { color: accent }]}>
          {songs.reduce((n, x) => n + x.starts, 0)} track starts
        </Text>
        <Text style={s.copy}>
          {songs.filter((x) => x.liked).length} liked · {mixes.length} playlists ·{' '}
          {(songs.reduce((n, x) => n + x.size, 0) / 1048576).toFixed(1)} MB of audio
        </Text>
        {songs.some((x) => x.starts > 0) && (
          <Btn
            label="See most played"
            icon="bar-chart-outline"
            action={() => {
              navigate('Library');
              setView('Most played');
            }}
          />
        )}
        <Btn
          label={db.history ? 'Pause history' : 'Resume history'}
          action={() => setDb((old) => ({ ...old, history: !old.history }))}
        />
        <Btn
          label="Clear listening history"
          action={() =>
            Alert.alert('Clear listening history?', 'This resets local track counts and recent plays.', [
              { text: 'Cancel', style: 'cancel' },
              {
                text: 'Clear',
                style: 'destructive',
                onPress: () =>
                  setDb((old) => ({
                    ...old,
                    songs: old.songs.map((x) => ({ ...x, starts: 0, last: 0 })),
                  })),
              },
            ])
          }
        />
      </View>
      <View style={s.card}>
        <Text style={s.h}>Accent colour</Text>
        <View style={s.spread}>
          {accents.map((color, i) => (
            <Pressable
              key={color}
              accessibilityRole="button"
              accessibilityLabel={['Lavender', 'Mint', 'Rose', 'Honey'][i]}
              onPress={() => setDb((old) => ({ ...old, accent: i }))}
              style={[s.center, { width: 48, height: 48, borderRadius: 26, backgroundColor: color }]}
            >
              {i === db.accent && <Icon name="checkmark" color={panel} />}
            </Pressable>
          ))}
        </View>
      </View>
      <Text style={s.copy}>
        Mystify for Android · 0.1.0{stringBreak}An independent mobile adaptation. Local audio and history
        stay on this device. Spotify controls use your connected account.
      </Text>
    </ScrollView>
  );

  return (
    <Theme.Provider value={accent}>
      <SafeAreaView style={s.screen}>
        <StatusBar style="light" />
        <View style={{ flex: 1 }}>
          {tab === 'Spotify' ? (
            <Spotify pauseLocal={() => p.native.pause()} />
          ) : tab === 'Profile' ? (
            profile
          ) : tab === 'Playlists' && !mix ? (
            playlists
          ) : (
            library
          )}
        </View>
        {t && (
          <View style={{ paddingHorizontal: 12 }}>
            <View style={[s.row, { backgroundColor: panel, borderRadius: 18, padding: 9, gap: 5 }]}>
              <Pressable style={[s.row, { flex: 1 }]} onPress={() => setFull(true)}>
                <Sleeve song={t} size={45} />
                <Titles title={t.title} sub={t.artist} />
              </Pressable>
              <Btn
                label={p.status.playing ? 'Pause' : 'Play'}
                small
                primary
                icon={p.status.playing ? 'pause' : 'play'}
                text={false}
                action={p.toggle}
              />
              <Btn label="Next" small icon="play-skip-forward" text={false} action={p.next} />
            </View>
            <View style={{ height: 2, marginHorizontal: 16, backgroundColor: panel }}>
              <View
                style={{
                  height: 2,
                  backgroundColor: accent,
                  width: (Math.min(
                    100,
                    Math.max(0, (p.status.currentTime / (p.status.duration || 1)) * 100),
                  ) + '%') as any,
                }}
              />
            </View>
          </View>
        )}
        <View style={[s.spread, { paddingHorizontal: 12, paddingVertical: 9 }]}>
          {tabs.map((x, i) => (
            <Pressable
              key={x}
              accessibilityRole="tab"
              accessibilityState={{ selected: x === tab }}
              onPress={() => navigate(x)}
              style={[s.center, { flex: 1, gap: 4, minHeight: 48 }]}
            >
              <Icon name={icons[i]} color={x === tab ? accent : muted} size={23} />
              <Text style={{ fontSize: 12, fontWeight: '600', color: x === tab ? accent : muted }}>
                {x}
              </Text>
            </Pressable>
          ))}
        </View>
        <Modal visible={!!t && full} animationType="slide" onRequestClose={() => setFull(false)}>
          <SafeAreaProvider>
            {t && <NowPlaying p={p} close={() => setFull(false)} like={() => like(t)} />}
          </SafeAreaProvider>
        </Modal>
        <Modal
          visible={!!target}
          transparent
          animationType="slide"
          onRequestClose={() => setSelected('')}
        >
          <KeyboardAvoidingView
            behavior="height"
            style={{ flex: 1, backgroundColor: '#05040bcc', justifyContent: 'flex-end' }}
          >
            <Pressable style={{ flex: 1 }} onPress={() => setSelected('')} />
            {target && (
              <ScrollView
                style={{
                  maxHeight: '82%',
                  backgroundColor: panel,
                  borderTopLeftRadius: 26,
                  borderTopRightRadius: 26,
                }}
                keyboardShouldPersistTaps="handled"
                contentContainerStyle={s.stack}
              >
                <View style={s.row}>
                  <Sleeve song={target} size={52} />
                  <Titles title={target.title} sub={target.artist} />
                  <Btn label="Close" icon="close" text={false} action={() => setSelected('')} />
                </View>
                {edit ? (
                  <>
                    <Field
                      value={title}
                      onChangeText={setTitle}
                      placeholder="Track title"
                      maxLength={150}
                    />
                    <Field
                      value={artist}
                      onChangeText={setArtist}
                      placeholder="Artist"
                      maxLength={150}
                    />
                    <Btn
                      primary
                      label="Save details"
                      disabled={!title.trim()}
                      action={() => {
                        update(target.id, (x) => ({
                          ...x,
                          title: title.trim(),
                          artist: artist.trim() || 'On this device',
                        }));
                        setEdit(false);
                      }}
                    />
                  </>
                ) : (
                  <>
                    <View style={s.row}>
                      <Btn
                        label="Play next"
                        small
                        icon="play-forward"
                        action={() => {
                          p.insert(target, true);
                          setSelected('');
                        }}
                      />
                      <Btn
                        label="Queue"
                        small
                        icon="add"
                        action={() => {
                          p.insert(target, false);
                          setSelected('');
                        }}
                      />
                    </View>
                    <Text style={s.label}>ADD TO PLAYLIST</Text>
                    {mixes.map((m) => (
                      <Btn
                        key={m.id}
                        selected={m.ids.includes(target.id)}
                        icon={m.ids.includes(target.id) ? 'checkmark' : 'add'}
                        label={m.name}
                        action={() => toggleMix(m.id, target)}
                      />
                    ))}
                    {newMix(target)}
                    <Btn
                      label="Edit title and artist"
                      icon="pencil"
                      action={() => {
                        setTitle(target.title);
                        setArtist(target.artist);
                        setEdit(true);
                      }}
                    />
                    <Btn
                      label="Remove from library"
                      icon="trash-outline"
                      action={() => confirmRemove(target)}
                    />
                  </>
                )}
              </ScrollView>
            )}
          </KeyboardAvoidingView>
        </Modal>
      </SafeAreaView>
    </Theme.Provider>
  );
}

const stringBreak = '\n';
export default function App() {
  return (
    <SafeAreaProvider>
      <Main />
    </SafeAreaProvider>
  );
}
