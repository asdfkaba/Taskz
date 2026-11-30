<script setup>
import Button from 'primevue/button'
import { useBoardStore } from '@/stores/board'

// The ☰ button that opens the board drawer on small screens, with a small red dot under it while
// something in "What's due" is overdue or due today.
const store = useBoardStore()
</script>

<template>
  <div class="relative -ml-2 shrink-0 md:hidden">
    <Button
      icon="pi pi-bars"
      text
      rounded
      severity="secondary"
      :aria-label="store.dueNowCount > 0 ? `Show boards (${store.dueNowCount} overdue or due today)` : 'Show boards'"
    />
    <span
      v-if="store.dueNowCount > 0"
      class="pointer-events-none absolute bottom-0.5 left-1/2 size-1.5 -translate-x-1/2 rounded-full bg-red-600"
      aria-hidden="true"
      data-testid="due-dot-mobile"
    />
  </div>
</template>
