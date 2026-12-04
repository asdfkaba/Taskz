<script setup>
import Button from 'primevue/button'

// The footer of a settings card: Save and Discard while something changed, "Saved" right after.
// Used with useSettingsDraft; the card's form submits on Save.
defineProps({
  dirty: { type: Boolean, required: true },
  saving: { type: Boolean, default: false },
  saved: { type: Boolean, default: false },
  // False while the draft can't be saved, e.g. an empty name.
  valid: { type: Boolean, default: true },
})
defineEmits(['discard'])
</script>

<template>
  <div class="flex items-center justify-end gap-2 border-t border-slate-100 pt-3 dark:border-slate-800">
    <span role="status" class="mr-auto text-sm">
      <span v-if="saved" class="text-emerald-700 dark:text-emerald-400"><i class="pi pi-check mr-1 text-xs" />Saved</span>
      <span v-else-if="dirty" class="text-slate-500 dark:text-slate-400">Unsaved changes</span>
    </span>
    <Button label="Discard" severity="secondary" text size="small" :disabled="!dirty || saving" @click="$emit('discard')" />
    <Button type="submit" label="Save" icon="pi pi-check" size="small" :disabled="!dirty || !valid" :loading="saving" />
  </div>
</template>
