import { inflateRawSync } from 'node:zlib';
import { ApiError } from './errors.js';

const bad = () => new ApiError(400, 'bad_apk', 'This is not an Android app file.');

/** Pulls one file out of a zip, using the list at its end. */
function unzip(b: Buffer, name: string): Buffer {
  let end = b.length - 22;
  while (end >= 0 && b.readUInt32LE(end) !== 0x06054b50) end--;
  if (end < 0) throw bad();
  let at = b.readUInt32LE(end + 16);
  for (let n = b.readUInt16LE(end + 10); n > 0; n--) {
    if (b.readUInt32LE(at) !== 0x02014b50) throw bad();
    const nameLen = b.readUInt16LE(at + 28);
    if (b.toString('utf8', at + 46, at + 46 + nameLen) === name) {
      const from = b.readUInt32LE(at + 42), size = b.readUInt32LE(at + 20);
      const start = from + 30 + b.readUInt16LE(from + 26) + b.readUInt16LE(from + 28);
      const raw = b.subarray(start, start + size);
      return b.readUInt16LE(at + 10) === 0 ? raw : inflateRawSync(raw, { maxOutputLength: 4 * 1024 * 1024 });
    }
    at += 46 + nameLen + b.readUInt16LE(at + 30) + b.readUInt16LE(at + 32);
  }
  throw bad();
}

function strings(x: Buffer, at: number): string[] {
  const count = x.readUInt32LE(at + 8), utf8 = (x.readUInt32LE(at + 16) & 256) !== 0, base = at + x.readUInt32LE(at + 20);
  return Array.from({ length: count }, (_, i) => {
    let p = base + x.readUInt32LE(at + x.readUInt16LE(at + 2) + i * 4);
    if (utf8) {
      p += x[p]! & 128 ? 2 : 1;
      const len = x[p]! & 128 ? ((x[p]! & 127) << 8) | x[p + 1]! : x[p]!;
      p += x[p]! & 128 ? 2 : 1;
      return x.toString('utf8', p, p + len);
    }
    const len = x.readUInt16LE(p);
    return x.toString('utf16le', p + 2, p + 2 + len * 2);
  });
}

/** Reads the app id and version from the compiled manifest, so nobody has to type them. */
export function readApk(file: Buffer): { appId: string; version: number; name: string } {
  try {
    const x = unzip(file, 'AndroidManifest.xml');
    let words: string[] = [], ids: number[] = [];
    for (let at = x.readUInt16LE(2); at < x.length; at += x.readUInt32LE(at + 4)) {
      const type = x.readUInt16LE(at), size = x.readUInt32LE(at + 4);
      if (size < 8) throw bad();
      if (type === 0x0001) words = strings(x, at);
      else if (type === 0x0180) ids = Array.from({ length: (size - 8) / 4 }, (_, i) => x.readUInt32LE(at + 8 + i * 4));
      else if (type === 0x0102) {
        // The first element is <manifest>.
        const first = at + 16 + x.readUInt16LE(at + 24), step = x.readUInt16LE(at + 26), out = { appId: '', version: 0, name: '' };
        for (let i = 0; i < x.readUInt16LE(at + 28); i++) {
          const a = first + i * step, key = x.readUInt32LE(a + 4), text = words[x.readUInt32LE(a + 8)] ?? '';
          if (ids[key] === 0x0101021b) out.version = x.readUInt32LE(a + 16);
          else if (ids[key] === 0x0101021c) out.name = text;
          else if (words[key] === 'package') out.appId = text;
        }
        if (!out.appId || !out.version) throw bad();
        return out;
      }
    }
    throw bad();
  } catch (e) {
    throw e instanceof ApiError ? e : bad();
  }
}
