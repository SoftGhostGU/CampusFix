import { onScopeDispose } from "vue";
import { useEventListener } from "@vueuse/core";
import { onBeforeRouteLeave, onBeforeRouteUpdate } from "vue-router";
import { useSession } from "./shared";

// Logout clears the session before navigation. Check the same guard before
// sending the logout request, while the editor and draft are still mounted.
const guards = new Set();
export const confirmLeave = () => [...guards].every((guard) => guard());

export function useDraftGuard(
  dirty,
  saving,
  prompt = "尚有未提交的内容，确定放弃吗？",
) {
  const session = useSession();
  const guard = () =>
    !session.user || (!saving() && (!dirty() || confirm(prompt)));
  guards.add(guard);
  onScopeDispose(() => guards.delete(guard));
  onBeforeRouteLeave(guard);
  onBeforeRouteUpdate((to, from) => to.params.id === from.params.id || guard());
  useEventListener(window, "beforeunload", (event) => {
    if (!dirty() && !saving()) return;
    event.preventDefault();
    event.returnValue = true;
  });
}
