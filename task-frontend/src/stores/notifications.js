import { defineStore } from 'pinia'
import { authFetch } from '@/api/actions.js'

async function call(url, method = 'GET') {
  const response = await authFetch(url, { method })
  if (!response.ok) {
    const error = new Error(`Notifications: HTTP ${response.status}`)
    error.status = response.status
    throw error
  }
  return response
}

async function put(url, body) {
  const response = await authFetch(url, { method: 'PUT', body: JSON.stringify(body) })
  if (!response.ok) throw new Error(`Saving failed (HTTP ${response.status})`)
  return response.json()
}

/**
 * The bell: the user's newest notifications (see NotificationService in the backend).
 * Loaded when the bell appears, when the tab gets focus, and when an open board stream says
 * "notification" (useBoardEvents).
 */
export const useNotificationStore = defineStore('notifications', {
  // New (unseen) ones count on the bell until it is opened; unread ones keep their mark in the
  // list until opened or "Mark all read", so they can wait for later.
  state: () => ({
    items: [], // [{ id, text, boardName, boardSlug, taskId, taskTitle, created, read }], newest first
    unseen: 0,
  }),
  getters: {
    anyUnread: (state) => state.items.some((item) => !item.read),
  },
  actions: {
    async load() {
      const list = await (await call('/api/notifications')).json()
      this.items = list.items
      this.unseen = list.unseen
    },

    async markSeen() {
      if (!this.unseen) return
      await call('/api/notifications/seen', 'POST')
      this.unseen = 0
    },

    async markRead(item) {
      if (item.read) return
      await call(`/api/notifications/${item.id}/read`, 'POST')
      item.read = true
    },

    // The user opened the task: what is about it counts as read, however they got there.
    async markTaskRead(taskId) {
      await call(`/api/notifications/task/${taskId}/read`, 'POST')
      const about = this.items.filter((item) => item.taskId === taskId && !item.read)
      about.forEach((item) => (item.read = true))
      // Read ones are seen too; the server knows how many unseen are left.
      if (about.length && this.unseen) await this.load()
    },

    async markAllRead() {
      await call('/api/notifications/read-all', 'POST')
      this.items.forEach((item) => (item.read = true))
      this.unseen = 0
    },

    async clearAll() {
      await call('/api/notifications', 'DELETE')
      this.items = []
      this.unseen = 0
    },

    // Mail besides the bell: { available, address, delivery: 'OFF' | 'IMMEDIATE' | 'DAILY' | 'WEEKLY' }.
    async fetchMailSettings() {
      return (await call('/api/account/notifications/mail')).json()
    },

    async setMailDelivery(delivery) {
      return put('/api/account/notifications/mail', { delivery })
    },

    // { timeZone, dueReminder: 'OFF' | 'AT_DUE' | 'HOUR_BEFORE' | 'DAY_BEFORE' }; timeZone is null
    // until the browser told it.
    async fetchReminderSettings() {
      return (await call('/api/account/notifications/reminders')).json()
    },

    async setReminderSettings({ timeZone, dueReminder }) {
      // The backend needs a zone; without one yet, the browser's.
      return put('/api/account/notifications/reminders', {
        timeZone: timeZone ?? Intl.DateTimeFormat().resolvedOptions().timeZone,
        dueReminder,
      })
    },

    // The link in a mail: works without a login.
    async unsubscribe(token) {
      const response = await fetch(`/api/mail/unsubscribe/${encodeURIComponent(token)}`, { method: 'POST' })
      if (!response.ok) {
        const error = new Error(`Unsubscribing failed (HTTP ${response.status})`)
        error.status = response.status
        throw error
      }
    },
  },
})
