export interface Message { title: string; body: string }
type Vars = Record<string, string>;

/** Plain facts only. Never put account logins, UTRs or full contact details in a message. */
export const templates: Record<string, (v: Vars) => Message> = {
  otp: (v) => ({ title: `Your code is ${v.code}`, body: `${v.code} is your sign-in code. It works for 5 minutes. Never share it.` }),
  payment_submitted: (v) => ({ title: 'We are checking your payment', body: `Order ${v.order}: this usually takes under ${v.hours} hours.` }),
  payment_rejected: (v) => ({ title: 'We could not match your payment', body: `Order ${v.order}: ${v.reason}` }),
  order_paid: (v) => ({ title: 'Payment received', body: `Order ${v.order}: we are preparing your login. Never share your own OTP with anyone.` }),
  order_ready: (v) => ({ title: 'Your login is ready', body: `Open order ${v.order} in the app to see it.` }),
  order_completed: (v) => ({ title: 'Order complete', body: `Order ${v.order} is done. Change the password and linked email now.` }),
  order_cancelled: (v) => ({ title: 'Order cancelled', body: `Order ${v.order}: ${v.reason}` }),
  refund_due: (v) => ({ title: 'Refund started', body: `Order ${v.order}: ${v.reason}` }),
  refunded: (v) => ({ title: 'Refund sent', body: `Order ${v.order}: your money is on its way back.` }),
  event_joined: (v) => ({ title: 'You are in', body: `${v.event}: we will remind you here when it starts.` }),
  event_changed: (v) => ({ title: v.event!, body: v.note! }),
  dispute_opened: (v) => ({ title: 'We got your report', body: `Order ${v.order}: we are looking into it and will reply soon.` }),
};
