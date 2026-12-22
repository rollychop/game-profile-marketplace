import { randomBytes } from 'node:crypto';
import { writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import sharp from 'sharp';
import { ApiError } from './errors.js';

/** Re-encodes to WebP, which also drops location data. Full keeps the whole screenshot; thumb is a 4:3 crop around the busiest part. */
export async function storeImage(dataDir: string, input: Buffer) {
  const id = randomBytes(16).toString('hex');
  try {
    const src = sharp(input, { limitInputPixels: 50_000_000 }).rotate();
    const full = await src.clone().resize({ width: 1600, height: 1600, fit: 'inside', withoutEnlargement: true }).webp({ quality: 80 }).toBuffer({ resolveWithObject: true });
    const thumb = await src.clone().resize({ width: 480, height: 360, fit: 'cover', position: sharp.strategy.attention }).webp({ quality: 74 }).toBuffer();
    await Promise.all([writeFile(join(dataDir, 'media', `${id}-full.webp`), full.data), writeFile(join(dataDir, 'media', `${id}-thumb.webp`), thumb)]);
    return { id, w: full.info.width, h: full.info.height };
  } catch {
    throw new ApiError(400, 'bad_image', 'That file is not an image we can read. Use JPG, PNG or WebP.');
  }
}
