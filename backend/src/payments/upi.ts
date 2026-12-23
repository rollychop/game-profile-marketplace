import QRCode from 'qrcode';
import type { Settings } from '../settings.js';
import type { PaymentContext, PaymentProvider } from './types.js';

export const UTR = /^\d{12}$/;

export class UpiManual implements PaymentProvider {
  readonly id = 'upi_manual';
  readonly label = 'UPI QR and UTR';
  readonly kind = 'manual';
  readonly holdMinutes = 15;
  readonly where = ['direct'] as const;
  constructor(private settings: Settings) {}
  available() { return !!this.settings.get('payments').upi.vpa; }
  async create(ctx: PaymentContext) {
    const { payeeName, vpa, reviewHours } = this.settings.get('payments').upi;
    const uri = `upi://pay?pa=${encodeURIComponent(vpa).replace('%40', '@')}&pn=${encodeURIComponent(payeeName)}&am=${ctx.amount}.00&cu=INR&tn=${encodeURIComponent(ctx.orderCode)}`;
    const { size, data } = QRCode.create(uri, { errorCorrectionLevel: 'M' }).modules;
    const qr = Array.from({ length: size }, (_, y) => Array.from({ length: size }, (_, x) => (data[y * size + x] ? '1' : '0')).join(''));
    return { ref: ctx.orderId, action: { type: 'upi_qr' as const, payeeName, vpa, amount: ctx.amount, note: ctx.orderCode, uri, qr, reviewHours } };
  }
}
