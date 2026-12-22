import { z } from 'zod';

/** The app reads whole numbers as 32 bits. One larger value would stop a whole page from loading. */
export const MAX_ID = 2 ** 31 - 1;
export const MAX_MONEY = 10_000_000;
/** Whole rupees. */
export const money = z.number().int().min(0).max(MAX_MONEY);
