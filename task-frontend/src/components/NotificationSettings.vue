<script setup>
import { computed, onMounted, ref } from 'vue'
import Select from 'primevue/select'
import RadioButton from 'primevue/radiobutton'
import { useToast } from 'primevue/usetoast'
import { useNotificationStore } from '@/stores/notifications'

// Part of the account settings: when due tasks remind the user (DueReminders in the backend), in
// which time zone, and whether notifications also come by mail.
const store = useNotificationStore()
const toast = useToast()

const REMINDER_OPTIONS = [
  { value: 'DAY_BEFORE', label: '24 hours before' },
  { value: 'HOUR_BEFORE', label: '1 hour before' },
  { value: 'AT_DUE', label: 'When due' },
  { value: 'OFF', label: 'Off' },
]

const MAIL_OPTIONS = [
  { value: 'OFF', label: 'Off', hint: 'Only the bell.' },
  { value: 'IMMEDIATE', label: 'Right away', hint: 'One mail per notification.' },
  { value: 'DAILY', label: 'Daily summary', hint: 'Once a day, what is still unread. No mail if there is nothing new.' },
  { value: 'WEEKLY', label: 'Weekly summary', hint: 'Once a week, what is still unread.' },
]

const reminders = ref(null) // { timeZone, dueReminder }
const mail = ref(null) // { available, address, delivery }
const status = ref('loading') // 'loading' | 'ok' | 'error'
const saving = ref(false)

// The browser's list; the saved zone is added if the browser calls it differently (e.g. an old name).
const zones = computed(() => {
  const all = Intl.supportedValuesOf('timeZone')
  const saved = reminders.value?.timeZone
  return saved && !all.includes(saved) ? [saved, ...all] : all
})

onMounted(async () => {
  try {
    ;[reminders.value, mail.value] = await Promise.all([store.fetchReminderSettings(), store.fetchMailSettings()])
    status.value = 'ok'
  } catch (err) {
    if (err.name !== 'AuthError') status.value = 'error'
  }
})

async function save(target, change, request) {
  const before = { ...target.value }
  Object.assign(target.value, change)
  saving.value = true
  try {
    target.value = await request(target.value)
  } catch (err) {
    target.value = before
    toast.add({ severity: 'error', summary: 'Could not save', detail: err.message, life: 5000 })
  } finally {
    saving.value = false
  }
}

const setReminders = (change) => save(reminders, change, store.setReminderSettings)
const setMail = (delivery) => save(mail, { delivery }, (m) => store.setMailDelivery(m.delivery))
</script>

<template>
  <i v-if="status === 'loading'" class="pi pi-spin pi-spinner text-slate-400" />
  <p v-else-if="status === 'error'" class="text-sm text-red-600 dark:text-red-400">Could not load the settings.</p>
  <div v-else class="flex flex-col gap-4" data-testid="notification-settings">
    <p class="text-sm text-slate-600 dark:text-slate-400">
      The bell shows them. Tasks with a due date remind everyone on the board; note reminders come at their time.
    </p>

    <div class="flex flex-wrap items-center gap-x-4 gap-y-2">
      <span id="due-reminder-label" class="w-40 text-sm text-slate-700 dark:text-slate-300">Remind me of due tasks</span>
      <Select
        :modelValue="reminders.dueReminder"
        :options="REMINDER_OPTIONS"
        optionLabel="label"
        optionValue="value"
        ariaLabelledby="due-reminder-label"
        :disabled="saving"
        class="min-w-48"
        @update:modelValue="(dueReminder) => setReminders({ dueReminder })"
      />
    </div>

    <div class="flex flex-wrap items-center gap-x-4 gap-y-2">
      <span id="time-zone-label" class="w-40 text-sm text-slate-700 dark:text-slate-300">Time zone</span>
      <Select
        :modelValue="reminders.timeZone"
        :options="zones"
        filter
        placeholder="Not set: no reminders"
        ariaLabelledby="time-zone-label"
        :disabled="saving"
        class="min-w-48"
        @update:modelValue="(timeZone) => setReminders({ timeZone })"
      />
    </div>

    <p v-if="!mail.available" class="text-sm text-slate-500 dark:text-slate-400" data-testid="mail-unavailable">
      Mail isn't set up on this server.
    </p>
    <fieldset class="flex flex-col gap-2" :disabled="!mail.available || saving">
      <legend class="mb-1 text-sm text-slate-700 dark:text-slate-300">
        Mail to <strong>{{ mail.address }}</strong>
      </legend>
      <div v-for="option in MAIL_OPTIONS" :key="option.value" class="flex items-start gap-2">
        <RadioButton
          :modelValue="mail.delivery"
          :inputId="`mail-${option.value}`"
          name="mail-delivery"
          :value="option.value"
          :disabled="!mail.available || saving"
          @update:modelValue="setMail"
        />
        <label :for="`mail-${option.value}`" class="text-sm">
          <span class="text-slate-800 dark:text-slate-200">{{ option.label }}</span>
          <span class="block text-xs text-slate-500 dark:text-slate-400">{{ option.hint }}</span>
        </label>
      </div>
    </fieldset>
  </div>
</template>
