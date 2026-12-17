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
defineProps({ state: String });
const signs = {
  PENDING: Clock3,
  ASSIGNED: UserRoundCheck,
  IN_PROGRESS: LoaderCircle,
  COMPLETED: CircleCheck,
  CANCELED: CircleMinus,
};
</script>
<template>
  <Badge variant="outline" class="status border-0" :class="state"
    ><component :is="signs[state]" :size="14" />{{ labels[state] }}</Badge
  >
</template>
