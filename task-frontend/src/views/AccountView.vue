<script setup>
import { ref } from 'vue'
import Button from 'primevue/button'
import ApiTokens from '@/components/ApiTokens.vue'
import NotificationSettings from '@/components/NotificationSettings.vue'
import AccountSessions from '@/components/AccountSessions.vue'
import AccountDeleteDialog from '@/components/AccountDeleteDialog.vue'
import SidebarLayout from '@/components/SidebarLayout.vue'
import BoardsMenuButton from '@/components/BoardsMenuButton.vue'

// The user's own settings: notifications, logins, API tokens, their data.
const deleting = ref(false)
</script>

<template>
  <SidebarLayout v-slot="{ openBoards }">
  <div class="mx-auto flex w-full max-w-4xl min-w-0 flex-col gap-6 px-4 py-4 md:py-8" data-testid="account">
    <div class="flex items-center gap-1">
        <BoardsMenuButton @click="openBoards()" />
      <h1 class="text-2xl font-semibold text-slate-900 dark:text-slate-100">Account</h1>
    </div>

    <section class="flex flex-col gap-3 rounded-lg border border-slate-200 bg-white p-4 dark:border-slate-700 dark:bg-slate-800">
      <h2 class="font-semibold text-slate-900 dark:text-slate-100">Notifications</h2>
      <NotificationSettings />
    </section>

    <section class="flex flex-col gap-3 rounded-lg border border-slate-200 bg-white p-4 dark:border-slate-700 dark:bg-slate-800">
      <h2 class="font-semibold text-slate-900 dark:text-slate-100">Logged in on</h2>
      <AccountSessions />
    </section>

    <section class="flex flex-col gap-3 rounded-lg border border-slate-200 bg-white p-4 dark:border-slate-700 dark:bg-slate-800">
      <h2 class="font-semibold text-slate-900 dark:text-slate-100">API tokens</h2>
      <ApiTokens />
    </section>

    <section class="flex flex-col gap-3 rounded-lg border border-slate-200 bg-white p-4 dark:border-slate-700 dark:bg-slate-800">
      <h2 class="font-semibold text-slate-900 dark:text-slate-100">Your data</h2>
      <p class="text-sm text-slate-600 dark:text-slate-400">
        The download has your profile, your boards with tasks and notes, and the boards you joined, as JSON.
        Attached files are listed, not included.
      </p>
      <div class="flex flex-wrap gap-2">
        <!-- A plain link, so the browser saves the file itself (the server sends it as attachment). -->
        <Button
          as="a"
          href="/api/account/export"
          download
          label="Download my data"
          icon="pi pi-download"
          severity="secondary"
          outlined
          class="no-underline"
          data-testid="export"
        />
        <Button label="Delete account" icon="pi pi-trash" severity="danger" outlined @click="deleting = true" />
      </div>
    </section>

    <AccountDeleteDialog v-model:visible="deleting" />
  </div>
  </SidebarLayout>
</template>
