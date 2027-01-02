import React, { createContext, useContext } from 'react';
import { Text, Pressable, StyleSheet, TextInput, View, Image, type TextInputProps } from 'react-native';
import { LinearGradient } from 'expo-linear-gradient';
import Ionicons from '@expo/vector-icons/Ionicons';
import type { Song } from './model';

export const accents = ['#c6acff', '#8ae2cf', '#ffa9b8', '#ffcf87'];
export const Theme = createContext(accents[0]);
export const muted = '#bcb6cc',
  bg = '#100e18',
  panel = '#211e2e';
export const art = [
  ['#bb9df5', '#543e89', '#2e204b'],
  ['#f8aa87', '#a34168', '#3c1b3f'],
  ['#98e4ca', '#2d858a', '#133543'],
  ['#e1abfa', '#884990', '#401c51'],
  ['#9ed9ff', '#4970c2', '#263059'],
  ['#f8cd85', '#b36b43', '#4b2926'],
] as const;
export const s = StyleSheet.create({
  screen: { flex: 1, backgroundColor: bg },
  row: { flexDirection: 'row', alignItems: 'center', gap: 10 },
  spread: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', gap: 8 },
  title: { fontSize: 32, fontWeight: '800', color: 'white', letterSpacing: -1.1 },
  h: { fontSize: 20, fontWeight: '700', color: 'white', letterSpacing: -0.45 },
  name: { fontSize: 16, fontWeight: '600', color: '#f9f7ff' },
  copy: { color: muted, fontSize: 14, lineHeight: 21 },
  label: { fontSize: 11, letterSpacing: 1.7, fontWeight: '800', color: muted },
  card: {
    backgroundColor: panel,
    borderColor: '#ffffff14',
    borderWidth: 1,
    borderRadius: 23,
    padding: 18,
    gap: 14,
  },
  field: {
    backgroundColor: '#ffffff0e',
    flex: 1,
    color: 'white',
    borderRadius: 15,
    paddingHorizontal: 15,
    minHeight: 48,
    fontSize: 16,
  },
  stack: { gap: 16, padding: 18, paddingBottom: 38 },
  line: { borderBottomWidth: StyleSheet.hairlineWidth, borderColor: '#ffffff18', paddingVertical: 8 },
  center: { justifyContent: 'center', alignItems: 'center' },
});
export type IconName = React.ComponentProps<typeof Ionicons>['name'];
export function Icon({
  name,
  size = 22,
  color = 'white',
}: {
  name: IconName;
  size?: number;
  color?: string;
}) {
  return <Ionicons name={name} size={size} color={color} />;
}
export function Btn({
  icon,
  label,
  action,
  primary = false,
  selected = false,
  small = false,
  disabled = false,
  text = true,
}: {
  icon?: IconName;
  label: string;
  action: () => void;
  primary?: boolean;
  selected?: boolean;
  small?: boolean;
  disabled?: boolean;
  text?: boolean;
}) {
  const accent = useContext(Theme);
  const color = primary ? bg : selected ? accent : '#faf8ff';
  return (
    <Pressable
      onPress={action}
      accessibilityRole="button"
      accessibilityLabel={label}
      accessibilityState={{ disabled, selected }}
      disabled={disabled}
      style={({ pressed }) => [
        s.row,
        s.center,
        {
          gap: 7,
          opacity: disabled ? 0.36 : pressed ? 0.65 : 1,
          borderRadius: 32,
          minHeight: small ? 40 : 48,
          minWidth: small ? 40 : 48,
          paddingHorizontal: text ? 15 : 0,
          backgroundColor: primary
            ? accent
            : selected
              ? accent + '23'
              : text
                ? '#ffffff10'
                : 'transparent',
        },
      ]}
    >
      {icon && <Icon name={icon} size={small ? 19 : 23} color={color} />}
      {text && <Text style={{ fontSize: 14, color, fontWeight: '700', flexShrink: 1 }}>{label}</Text>}
    </Pressable>
  );
}
export function Field(props: TextInputProps) {
  return (
    <View style={s.row}>
      <TextInput placeholderTextColor="#aaa3ba" autoCorrect={false} style={s.field} {...props} />
    </View>
  );
}
export function Sleeve({ song, size }: { song: Song; size: number }) {
  if (song.cover)
    return (
      <Image
        source={{ uri: song.cover }}
        style={{ width: size, height: size, borderRadius: size * 0.14 }}
      />
    );
  const colors = art[song.tint];
  return (
    <LinearGradient
      colors={colors}
      start={{ x: 0, y: 0 }}
      end={{ x: 0.85, y: 1 }}
      style={[s.center, { width: size, height: size, borderRadius: size * 0.14, overflow: 'hidden' }]}
    >
      {[0, 1, 2, 3, 4, 5, 6].map((i) => (
        <View
          key={i}
          style={{
            position: 'absolute',
            width: size * (1.25 - 0.12 * i),
            height: size * (1.25 - 0.12 * i),
            borderRadius: size,
            borderWidth: Math.max(0.8, size / 180),
            borderColor: '#ffffff40',
            left: -size * 0.22 + i * size * 0.06,
            top: size * 0.03 + i * size * 0.06,
          }}
        />
      ))}
      {size >= 100 ? (
        <Image
          source={require('../assets/logo.png')}
          style={{ width: size * 0.71, height: size * 0.71 }}
        />
      ) : (
        <Icon name="musical-note" size={size * 0.45} />
      )}
    </LinearGradient>
  );
}
export function Titles({
  title,
  sub,
  active = false,
}: {
  title: string;
  sub: string;
  active?: boolean;
}) {
  const accent = useContext(Theme);
  return (
    <View style={{ flex: 1, gap: 2 }}>
      <Text style={[s.name, active && { color: accent }]} numberOfLines={1}>
        {title}
      </Text>
      <Text style={s.copy} numberOfLines={1}>
        {sub}
      </Text>
    </View>
  );
}
export const message = (e: unknown) => (e instanceof Error ? e.message : 'Please try again.');
