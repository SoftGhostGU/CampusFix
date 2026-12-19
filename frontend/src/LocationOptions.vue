<script setup>
import { computed } from "vue";
import { campuses, locationSections } from "./campus";
import { useSession } from "./shared";
const session = useSession();
const props = defineProps({
  buildings: { type: Array, required: true },
  filter: Boolean,
  active: Array,
  current: String,
});
const sections = computed(() =>
  locationSections(props.buildings, session.options.buildingGroups),
);
</script>
<template>
  <option v-if="filter" value="">全部楼栋</option>
  <option v-else value="" disabled>选择楼栋</option>
  <template v-if="filter">
    <option v-for="name in campuses" :key="name" :value="name">
      {{ name }}全部楼栋
    </option>
  </template>
  <optgroup v-for="g in sections" :key="g.name" :label="g.name">
    <option
      v-for="b in g.buildings"
      :key="b"
      :value="b"
      :disabled="active && !active.includes(b) && b !== current"
    >
      {{ b
      }}{{
        session.options.buildingAliases?.[b]
          ? "（" + session.options.buildingAliases[b] + "）"
          : ""
      }}
    </option>
  </optgroup>
</template>
