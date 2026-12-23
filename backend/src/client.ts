import type { FastifyRequest } from 'fastify';

/** How a copy of the app reached the phone. Stores have their own rules about payments and updates. */
export const CHANNELS = ['play', 'direct', 'ios'] as const;
export type AppChannel = (typeof CHANNELS)[number];
export interface Client { channel: AppChannel; version: number }

/** Builds up to 5 did not say who they are. All of them were installed from a file. */
const LAST_SILENT = 5;

/** `x-app: play/6`. The phone could lie, but that only changes which payment page it gets. */
export function clientOf(r: FastifyRequest): Client {
  const m = /^(play|direct|ios)\/(\d{1,9})$/.exec(String(r.headers['x-app'] ?? ''));
  return m ? { channel: m[1] as AppChannel, version: Number(m[2]) } : { channel: 'direct', version: LAST_SILENT };
}
