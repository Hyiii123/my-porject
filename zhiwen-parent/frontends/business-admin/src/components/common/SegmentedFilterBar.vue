<template>
  <div class="segmented-filter-group">
    <button
      v-for="item in items"
      :key="String(item.value)"
      type="button"
      class="filter-chip"
      :class="{ active: modelValue === item.value }"
      @click="$emit('update:modelValue', item.value); $emit('change', item.value)"
    >
      <span class="chip-label">{{ item.label }}</span>
      <span v-if="item.count !== undefined && item.count !== null" class="chip-count">
        {{ item.count }}
      </span>
    </button>
  </div>
</template>

<script setup>
defineProps({
  modelValue: { type: [String, Number], default: '' },
  items: { type: Array, default: () => [] },
});
defineEmits(['update:modelValue', 'change']);
</script>
