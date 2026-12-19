<script setup>
import { labels } from "./shared";
import { Badge } from "@/components/ui/badge";
import {
  Clock3,
  CircleCheck,
  CircleMinus,
  UserRoundCheck,
  LoaderCircle,
} from "lucide-vue-next";
defineProps({ state: String, pendingReview: Boolean });
const signs = {
  PENDING: Clock3,
  RETURNED: Clock3,
  ASSIGNED: UserRoundCheck,
  IN_PROGRESS: LoaderCircle,
  COMPLETED: CircleCheck,
  CANCELED: CircleMinus,
};
</script>
<template>
  <Badge variant="outline" class="status border-0" :class="state"
    ><component :is="signs[state]" :size="14" />{{ labels[state]
    }}<span v-if="pendingReview" class="reviewHint">待评价</span></Badge
  >
</template>
<style scoped>
.reviewHint {
  display: none;
}
@media (max-width: 760px) {
  .reviewHint {
    display: inline;
  }
}
</style>
