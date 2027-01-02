import React, { useEffect, useRef, useState } from 'react';
import {
  ActivityIndicator,
  Alert,
  AppState,
  FlatList,
  Image,
  Linking,
  Pressable,
  ScrollView,
  Text,
  View,
} from 'react-native';
import Constants, { ExecutionEnvironment } from 'expo-constants';
import Slider from '@react-native-community/slider';
import { Btn, Field, Icon, message, s, Titles } from './ui';
import { api, logout, redirectUri, restore, signIn } from './spotifyApi';
import { spotifyRows, time } from './model';

const go = Constants.executionEnvironment === ExecutionEnvironment.StoreClient;
const home = 'https://open.spotify.com/';
const open = (url: string) => Linking.openURL(url).catch(() => Alert.alert('Could not open Spotify'));
const artists = (item: any) =>
  item?.artists?.map((a: any) => a.name).join(', ') || item?.owner?.display_name || item?.type;
const green = '#65e494';

export default function Spotify({ pauseLocal }: { pauseLocal: () => void }) {
  const [connected, setConnected] = useState(false),
    [busy, setBusy] = useState(false);
  const [client, setClient] = useState(process.env.EXPO_PUBLIC_SPOTIFY_CLIENT_ID ?? '');
  const [q, setQ] = useState(''),
    [error, setError] = useState('');
  const [now, setNow] = useState<any>(),
    [devices, setDevices] = useState<any[]>([]);
  const [rows, setRows] = useState<any[]>([]),
    [heading, setHeading] = useState('');
  const [more, setMore] = useState(''),
    [context, setContext] = useState('');
  const serial = useRef(0);
  const run = async (fn: () => Promise<void>) => {
    if (busy) return;
    setBusy(true);
    setError('');
    try {
      await fn();
    } catch (e) {
      setError(message(e));
    } finally {
      setBusy(false);
    }
  };
  const refresh = async () => {
    const id = ++serial.current;
    const value = await api('/me/player');
    if (id === serial.current) setNow(value);
  };
  useEffect(() => {
    if (!go)
      restore()
        .then(setConnected)
        .catch(() => setError('Could not load the saved session.'));
  }, []);
  useEffect(() => {
    if (!connected) return;
    refresh().catch((e) => setError(message(e)));
    const timer = setInterval(() => {
      if (AppState.currentState === 'active') refresh().catch(() => {});
    }, 12000);
    return () => {
      clearInterval(timer);
      serial.current++;
    };
  }, [connected]);
  function browse(title: string, path: string, append = false, uri = '') {
    run(async () => {
      const data = await api(path);
      const batch = spotifyRows(data);
      setHeading(title);
      setContext(uri);
      setDevices([]);
      setRows((old) => (append ? [...old, ...batch] : batch));
      const next = data?.tracks?.next ?? data?.next;
      setMore(
        next?.startsWith('https://api.spotify.com/v1/')
          ? next.slice('https://api.spotify.com/v1'.length)
          : '',
      );
    });
  }
  function command(path: string, method = 'PUT', body?: object) {
    run(async () => {
      if (path === '/play') pauseLocal();
      await api('/me/player' + path, method, body);
      await new Promise((resolve) => setTimeout(resolve, 600));
      await refresh();
    });
  }
  const search = () => {
    const term = encodeURIComponent(q.trim());
    if (!term) return;
    if (!connected) {
      open(home + 'search/' + term);
      return;
    }
    browse('Tracks', '/search?type=track&limit=10&q=' + term);
  };
  function actions(item: any) {
    const uri = encodeURIComponent(item.uri);
    const buttons = [
      {
        text: 'Add to Spotify queue',
        onPress: () =>
          run(async () => {
            await api('/me/player/queue?uri=' + uri, 'POST');
            Alert.alert('Added to Spotify queue');
          }),
      },
      {
        text: 'Save to Liked Songs',
        onPress: () =>
          run(async () => {
            await api('/me/library?uris=' + uri, 'PUT');
            Alert.alert('Saved to Spotify');
          }),
      },
      { text: 'Cancel', style: 'cancel' as const },
    ];
    Alert.alert(item.name, artists(item), buttons);
  }
  const current = now?.item;
  const header = (
    <View style={{ gap: 14 }}>
      <View style={s.spread}>
        <Text style={s.title}>Spotify</Text>
        <Btn label="Open Spotify" icon="open-outline" small action={() => open(home)} />
      </View>
      <View style={s.row}>
        <View style={{ flex: 1 }}>
          <Field
            placeholder="Find a track"
            value={q}
            onChangeText={setQ}
            returnKeyType="search"
            onSubmitEditing={search}
          />
        </View>
        <Btn
          primary
          label="Search"
          text={false}
          icon="search"
          disabled={!q.trim() || busy}
          action={search}
        />
      </View>
      {!connected ? (
        <View style={s.card}>
          <Icon name="radio-outline" size={34} color={green} />
          <Text style={s.h}>{go ? 'Spotify in Expo Go' : 'Connect your account'}</Text>
          <Text style={s.copy}>
            {go
              ? 'Search opens Spotify on your phone. Install the Mystify APK to sign in, browse your library and control Spotify Connect.'
              : 'Search opens Spotify until you sign in. With Premium, start playback in Spotify on your phone or computer, then control that device here.'}
          </Text>
          {!go && (
            <>
              <Text style={s.copy}>
                Register this exact redirect in your Spotify developer app and enter its public Client
                ID. Never enter a secret.
              </Text>
              <Text selectable style={{ color: green }}>
                {redirectUri}
              </Text>
              <Field
                placeholder="Spotify Client ID"
                autoCapitalize="none"
                value={client}
                onChangeText={setClient}
              />
              <Btn
                primary
                disabled={busy || !client.trim()}
                label="Sign in with Spotify"
                action={() => run(async () => setConnected(await signIn(client.trim())))}
              />
              <Btn
                label="Developer dashboard"
                action={() => open('https://developer.spotify.com/dashboard')}
              />
            </>
          )}
        </View>
      ) : (
        <>
          <View style={s.card}>
            <View style={s.spread}>
              <Text style={[s.label, { color: green, flex: 1 }]} numberOfLines={1}>
                {now?.device?.name || 'SPOTIFY CONNECT'}
              </Text>
              <Btn
                label="Refresh playback"
                text={false}
                icon="refresh"
                small
                action={() => run(refresh)}
              />
            </View>
            {current ? (
              <>
                <Pressable style={s.row} onPress={() => open(home + current.type + '/' + current.id)}>
                  {current.album?.images?.[0] && (
                    <Image
                      source={{ uri: current.album.images[0].url }}
                      style={{ width: 62, height: 62 }}
                    />
                  )}
                  <Titles title={current.name} sub={artists(current)} />
                </Pressable>
                <Slider
                  minimumValue={0}
                  maximumValue={current.duration_ms || 1}
                  value={now.progress_ms || 0}
                  minimumTrackTintColor={green}
                  thumbTintColor={green}
                  accessibilityLabel="Spotify position"
                  onSlidingComplete={(v) => command('/seek?position_ms=' + Math.round(v))}
                />
                <View style={s.spread}>
                  <Text style={s.copy}>{time(now.progress_ms / 1000)}</Text>
                  <Text style={s.copy}>{time(current.duration_ms / 1000)}</Text>
                </View>
              </>
            ) : (
              <Text style={s.copy}>
                Play something in Spotify and tap refresh, or choose a device below.
              </Text>
            )}
            <View style={s.spread}>
              <Btn
                small
                label="Shuffle Spotify"
                text={false}
                selected={now?.shuffle_state}
                icon="shuffle"
                action={() => command('/shuffle?state=' + !now?.shuffle_state)}
              />
              <Btn
                small
                label="Previous"
                text={false}
                icon="play-skip-back"
                action={() => command('/previous', 'POST')}
              />
              <Btn
                primary
                label={now?.is_playing ? 'Pause' : 'Resume'}
                text={false}
                icon={now?.is_playing ? 'pause' : 'play'}
                action={() => command(now?.is_playing ? '/pause' : '/play')}
              />
              <Btn
                small
                label="Next"
                text={false}
                icon="play-skip-forward"
                action={() => command('/next', 'POST')}
              />
              <Btn
                small
                label="Repeat Spotify"
                text={false}
                selected={!!now && now.repeat_state !== 'off'}
                icon={now?.repeat_state === 'track' ? 'repeat-sharp' : 'repeat-outline'}
                action={() =>
                  command(
                    '/repeat?state=' +
                      (now?.repeat_state === 'context'
                        ? 'track'
                        : now?.repeat_state === 'track'
                          ? 'off'
                          : 'context'),
                  )
                }
              />
            </View>
          </View>
          <ScrollView
            horizontal
            showsHorizontalScrollIndicator={false}
            contentContainerStyle={{ gap: 8 }}
          >
            <Btn
              label="Playlists"
              icon="albums-outline"
              action={() => browse('Playlists', '/me/playlists?limit=30')}
            />
            <Btn
              label="Liked"
              icon="heart"
              action={() => browse('Liked Songs', '/me/tracks?limit=30')}
            />
            <Btn
              label="Devices"
              icon="phone-portrait-outline"
              action={() =>
                run(async () => {
                  const data = await api('/me/player/devices');
                  setDevices(data.devices || []);
                  setHeading('Choose a device');
                  setRows([]);
                  setMore('');
                })
              }
            />
            <Btn
              label="Disconnect"
              action={() =>
                run(async () => {
                  await logout();
                  setConnected(false);
                  setRows([]);
                  setMore('');
                  setNow(null);
                  setDevices([]);
                  setHeading('');
                })
              }
            />
          </ScrollView>
        </>
      )}
      {busy && <ActivityIndicator color={green} />}
      {!!error && (
        <Text accessibilityRole="alert" style={{ color: '#ffb5be' }}>
          {error}
        </Text>
      )}
      {!!heading && <Text style={s.h}>{heading}</Text>}
      {!!heading && !busy && !rows.length && !devices.length && (
        <Text style={s.copy}>Nothing available here.</Text>
      )}
      {devices.map((d) => (
        <Btn
          key={d.id || d.name}
          selected={d.is_active}
          disabled={!d.id || d.is_restricted}
          label={d.name + (d.is_active ? '  ·  Active' : '')}
          action={() =>
            run(async () => {
              await api('/me/player', 'PUT', { device_ids: [d.id], play: false });
              setDevices([]);
              setHeading('');
              await refresh();
            })
          }
        />
      ))}
    </View>
  );
  return (
    <FlatList
      contentContainerStyle={s.stack}
      keyboardShouldPersistTaps="handled"
      data={rows}
      ListHeaderComponent={header}
      keyExtractor={(item, i) => item.uri + i}
      ListFooterComponent={
        more ? <Btn label="Load more" action={() => browse(heading, more, true, context)} /> : undefined
      }
      renderItem={({ item }) => {
        const playlist = item.type === 'playlist';
        const image = (item.album?.images ?? item.images)?.[0]?.url;
        return (
          <View style={[s.row, s.line]}>
            <Pressable
              onPress={() => open(home + item.type + '/' + item.id)}
              accessibilityLabel="Open in Spotify"
            >
              {image ? (
                <Image style={{ width: 48, height: 48 }} source={{ uri: image }} />
              ) : (
                <Icon name="open-outline" />
              )}
            </Pressable>
            <Pressable
              style={[s.row, { flex: 1 }]}
              onPress={() =>
                playlist
                  ? browse(item.name, '/playlists/' + item.id + '/items?limit=30', false, item.uri)
                  : command(
                      '/play',
                      'PUT',
                      context
                        ? { context_uri: context, offset: { uri: item.uri } }
                        : { uris: [item.uri] },
                    )
              }
            >
              <Titles title={item.name} sub={artists(item)} />
            </Pressable>
            <Btn
              label={playlist ? 'Play playlist' : 'Track options'}
              text={false}
              icon={playlist ? 'play' : 'ellipsis-horizontal'}
              action={() =>
                playlist ? command('/play', 'PUT', { context_uri: item.uri }) : actions(item)
              }
            />
          </View>
        );
      }}
    />
  );
}
