// Bounded ID3v2.3/2.4 reader. Unsupported tag layouts fall back to the file name.
type Tags = { title?: string; artist?: string; cover?: Uint8Array };
function numberAt(data: Uint8Array, offset: number, sync: boolean) {
  let value = 0;
  for (let i = 0; i < 4; i++) {
    const b = data[offset + i];
    if (sync && b > 127) return -1;
    value = value * (sync ? 128 : 256) + b;
  }
  return value;
}
export function tagLength(header: Uint8Array) {
  if (
    header.length < 10 ||
    header[0] !== 73 ||
    header[1] !== 68 ||
    header[2] !== 51 ||
    ![3, 4].includes(header[3]) ||
    header[5] & 0xc0
  )
    return 0;
  const len = numberAt(header, 6, true);
  return len > 0 && len <= 3 * 1024 * 1024 ? len : 0;
}
function textFrame(d: Uint8Array) {
  const bytes = d.subarray(1, 513);
  let text = '';
  if (d[0] === 3) text = new TextDecoder().decode(bytes);
  else if (d[0] === 0) text = String.fromCharCode(...bytes);
  else if (d[0] === 1 || d[0] === 2) {
    const le = bytes[0] === 255 && bytes[1] === 254;
    for (let i = 0; i + 1 < bytes.length; i += 2) {
      const unit = le ? bytes[i] + bytes[i + 1] * 256 : bytes[i] * 256 + bytes[i + 1];
      if (unit !== 0xfeff) text += String.fromCharCode(unit);
    }
  }
  return text.split('\0')[0].trim().slice(0, 150);
}
export function parseTags(version: number, bytes: Uint8Array) {
  const tags: Tags = {};
  for (let i = 0; i + 10 <= bytes.length; ) {
    const type = String.fromCharCode(...bytes.subarray(i, i + 4));
    const len = numberAt(bytes, i + 4, version === 4);
    if (len <= 0 || i + 10 + len > bytes.length) break;
    const flagged = bytes[i + 9];
    const data = bytes.subarray(i + 10, i + 10 + len);
    i += 10 + len;
    if (flagged) continue;
    if (type === 'TIT2' || type === 'TPE1') {
      const value = textFrame(data);
      if (value) tags[type === 'TIT2' ? 'title' : 'artist'] = value;
    }
    if (type === 'APIC' && !tags.cover) {
      const end = data.indexOf(0, 1);
      if (end < 2 || end > 48) continue;
      const step = data[0] === 1 || data[0] === 2 ? 2 : 1;
      for (let pos = end + 2; pos < Math.min(data.length, 2048); pos += step) {
        if (data[pos] !== 0 || (step === 2 && data[pos + 1] !== 0)) continue;
        const picture = data.subarray(pos + step);
        if (
          (picture[0] === 255 && picture[1] === 216 && picture[2] === 255) ||
          (picture[0] === 137 && picture[1] === 80 && picture[2] === 78 && picture[3] === 71)
        )
          tags.cover = picture;
        break;
      }
    }
  }
  return tags;
}
