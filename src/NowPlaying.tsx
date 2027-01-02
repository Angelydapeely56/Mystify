import React, { useState, useEffect, useContext, useRef } from 'react';
import { View, Text, Pressable, ScrollView, useWindowDimensions, Alert, FlatList } from 'react-native';
import Slider from '@react-native-community/slider';
import { SafeAreaView } from 'react-native-safe-area-context';
import { LinearGradient } from 'expo-linear-gradient';
import type { Player } from './player';
import { activeLine, parseLyrics, time, type Line, type Song } from './model';
import { lyricFile, attachLyrics } from './storage';
import { s, art, bg, Btn, message, Theme, Sleeve, Titles } from './ui';

function Lyrics({ song, p }: { song: Song; p: Player }) {
  const [lines, setLines] = useState<Line[]>([]);
  const ref = useRef<FlatList<Line>>(null);
  const accent = useContext(Theme);
  useEffect(() => {
    let live = true;
    const file = lyricFile(song);
    if (file.exists)
      file
        .text()
        .then((raw) => {
          if (live) setLines(parseLyrics(raw));
        })
        .catch(() => {});
    return () => {
      live = false;
    };
  }, [song.id]);
  const current = activeLine(lines, p.status.currentTime);
  useEffect(() => {
    if (current >= 0) ref.current?.scrollToIndex({ index: current, viewPosition: 0.4, animated: true });
  }, [current]);
  return (
    <View style={{ gap: 14, flex: 1 }}>
      <View style={s.spread}>
        <Text style={s.h}>Synced lyrics</Text>
        <Btn
          small
          label={lines.length ? 'Replace LRC' : 'Attach LRC'}
          icon="document-text-outline"
          action={() =>
            attachLyrics(song)
              .then((value) => {
                if (value) setLines(value);
              })
              .catch((e) => Alert.alert('Lyrics', message(e)))
          }
        />
      </View>
      {lines.length ? (
        <FlatList
          style={{ flex: 1 }}
          ref={ref}
          data={lines}
          keyExtractor={(_, i) => String(i)}
          onScrollToIndexFailed={(e) =>
            ref.current?.scrollToOffset({ offset: e.index * e.averageItemLength })
          }
          renderItem={({ item, index }) => (
            <Pressable onPress={() => p.seek(item.at)}>
              <Text
                style={[
                  s.h,
                  { lineHeight: 29, paddingVertical: 8, color: index === current ? accent : '#9890aa' },
                ]}
              >
                {item.text}
              </Text>
            </Pressable>
          )}
        />
      ) : (
        <Text style={s.copy}>Choose your own timestamped .lrc file. Tap a line to seek to it.</Text>
      )}
    </View>
  );
}

export function NowPlaying({ p, close, like }: { p: Player; close: () => void; like: () => void }) {
  const [mode, setMode] = useState<'Cover' | 'Lyrics' | 'Queue'>('Cover');
  const { width, height } = useWindowDimensions();
  const accent = useContext(Theme);
  const { song: t, status: st } = p;
  if (!t) return null;
  const size = Math.max(136, Math.min(width - 80, height * 0.35, 370));
  const duration = Math.max(0, st.duration || 0);
  const Body = mode === 'Cover' ? ScrollView : View;
  return (
    <LinearGradient colors={[art[t.tint][2], bg, bg]} style={{ flex: 1 }}>
      <SafeAreaView style={{ flex: 1 }}>
        <View style={[s.spread, { paddingHorizontal: 14 }]}>
          <Btn label="Minimize" icon="chevron-down" text={false} action={close} />
          <Text style={s.label}>NOW PLAYING</Text>
          <Btn
            label={t.liked ? 'Unlike' : 'Like'}
            text={false}
            selected={t.liked}
            icon={t.liked ? 'heart' : 'heart-outline'}
            action={like}
          />
        </View>
        <Body
          {...(mode === 'Cover'
            ? { contentContainerStyle: [s.stack, { paddingTop: 6 }] }
            : { style: [s.stack, { flex: 1, paddingVertical: 8, gap: 10 }] })}
        >
          <View style={[s.row, s.center]}>
            {(['Cover', 'Lyrics', 'Queue'] as const).map((m) => (
              <Btn key={m} label={m} small selected={mode === m} action={() => setMode(m)} />
            ))}
          </View>
          {mode === 'Cover' ? (
            <View style={[s.center, { marginVertical: 8 }]}>
              <Sleeve song={t} size={size} />
            </View>
          ) : mode === 'Lyrics' ? (
            <Lyrics key={t.id} song={t} p={p} />
          ) : (
            <FlatList
              style={{ flex: 1 }}
              data={p.queue}
              keyExtractor={(x, i) => x.id + i}
              renderItem={({ item, index }) => (
                <View style={[s.row, s.line]}>
                  <Pressable style={[s.row, { flex: 1 }]} onPress={() => p.jump(index)}>
                    <Sleeve song={item} size={44} />
                    <Titles
                      title={item.title}
                      sub={index === p.index ? 'Now playing' : item.artist}
                      active={index === p.index}
                    />
                  </Pressable>
                  <Btn
                    label="Remove from queue"
                    text={false}
                    icon="close"
                    action={() => {
                      if (p.queue.length === 1) close();
                      p.remove(index);
                    }}
                  />
                </View>
              )}
            />
          )}
          <View style={{ gap: 5 }}>
            <Text numberOfLines={mode === 'Cover' ? 2 : 1} style={[s.title, { fontSize: 26 }]}>
              {t.title}
            </Text>
            <Text numberOfLines={1} style={s.copy}>
              {t.artist} · {p.index + 1} of {p.queue.length}
            </Text>
          </View>
          <View>
            <Slider
              accessibilityLabel="Playback position"
              minimumValue={0}
              maximumValue={duration || 1}
              value={Math.max(0, st.currentTime)}
              disabled={!duration}
              maximumTrackTintColor="#ffffff22"
              thumbTintColor={accent}
              minimumTrackTintColor={accent}
              onSlidingComplete={p.seek}
            />
            <View style={s.spread}>
              <Text style={s.copy}>{time(st.currentTime)}</Text>
              <Text style={s.copy}>{st.isBuffering ? 'Loading…' : time(duration)}</Text>
            </View>
          </View>
          <View style={s.spread}>
            <Btn
              label="Shuffle upcoming tracks"
              disabled={p.queue.length - p.index < 3}
              text={false}
              icon="shuffle"
              action={() => {
                p.shuffle();
                setMode('Queue');
              }}
            />
            <Btn label="Previous track" text={false} icon="play-skip-back" action={p.prev} />
            <View
              style={[s.center, { borderRadius: 40, width: 66, height: 66, backgroundColor: accent }]}
            >
              <Btn
                label={st.playing ? 'Pause' : 'Play'}
                text={false}
                primary
                icon={st.playing ? 'pause' : 'play'}
                action={p.toggle}
              />
            </View>
            <Btn label="Next track" text={false} icon="play-skip-forward" action={p.next} />
            <Btn
              label={'Repeat ' + st.loop}
              selected={st.loop !== 'none'}
              text={false}
              icon="repeat"
              action={p.repeat}
            />
          </View>
          {mode === 'Cover' && (
            <>
              <View style={s.spread}>
                <Text style={s.copy}>
                  Repeat · {st.loop === 'single' ? 'One' : st.loop === 'none' ? 'Off' : 'All'}
                </Text>
                <Btn
                  small
                  label={st.playbackRate + '× speed'}
                  action={() => {
                    const steps = [0.75, 1, 1.25, 1.5, 2];
                    p.native.playbackRate = steps[(steps.indexOf(st.playbackRate) + 1) % steps.length];
                  }}
                />
              </View>
              <View style={s.row}>
                <Text style={s.copy}>Volume</Text>
                <Slider
                  accessibilityLabel="Player volume"
                  style={{ flex: 1 }}
                  minimumTrackTintColor={accent}
                  maximumTrackTintColor="#ffffff22"
                  thumbTintColor={accent}
                  value={st.volume}
                  onSlidingComplete={(v) => {
                    p.native.volume = v;
                  }}
                />
              </View>
            </>
          )}
        </Body>
      </SafeAreaView>
    </LinearGradient>
  );
}
