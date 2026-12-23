import type { AppChannel } from '../client.js';

export interface PaymentContext { orderId: string; orderCode: string; userId: string; amount: number; expiresAt: number }

/** What the app must show. Adding a gateway that opens a page needs no app change. */
export type PaymentAction =
  | { type: 'open_url'; url: string }
  | { type: 'upi_qr'; payeeName: string; vpa: string; amount: number; note: string; uri: string; qr: string[]; reviewHours: number }
  | { type: 'play'; productId: string; accountId: string; profileId: string; amount: number; test: boolean };

export interface PaymentEvent { eventId: string; ref: string; status: 'paid' | 'failed'; amount: number }

export interface PaymentProvider {
  readonly id: string;
  readonly label: string;
  /** hosted: the gateway tells us it was paid. manual: the buyer submits a UTR and an admin checks it. store: the phone buys, and we ask the store if it is true. */
  readonly kind: 'hosted' | 'manual' | 'store';
  readonly holdMinutes: number;
  /** Copies of the app that may use it, until the CMS says otherwise. */
  readonly where: readonly AppChannel[];
  /** Set when it cannot work anywhere else, whatever the CMS says. */
  readonly only?: readonly AppChannel[];
  /** False when this amount cannot be paid this way. */
  accepts?(amount: number): boolean;
  /** False when keys or settings are missing. An unavailable provider is never assigned. */
  available(): boolean;
  create(ctx: PaymentContext): Promise<{ ref: string; action: PaymentAction }>;
  /** Must verify the signature. Throws ApiError(401) when it does not match. Returns null for events to ignore. */
  parseWebhook?(headers: Record<string, unknown>, rawBody: string): PaymentEvent | null;
}
