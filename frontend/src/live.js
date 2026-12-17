import { onScopeDispose } from "vue";

const listeners = new Set();
export function onOrderChange(callback) {
  listeners.add(callback);
  onScopeDispose(() => listeners.delete(callback));
}
export function refreshOrders(change) {
  for (const callback of listeners) callback(change);
}
