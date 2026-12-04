import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { useConfirm } from 'primevue/useconfirm'
import { useToast } from 'primevue/usetoast'

// Settings cards edit a draft and save it with their footer (SettingsFooter.vue). The draft follows
// the saved values until the user changes something; leaving the page with changes asks first.

const SAVED_MESSAGE_MS = 2500
const forms = new Set() // the dirty flags of the mounted cards

/**
 * stored: the saved values (a getter). save(draft): stores them and resolves once `stored` shows
 * the new values. same(draft, stored): whether nothing changed; plain equality of the values by default.
 */
export function useSettingsDraft(stored, save, { same = (a, b) => JSON.stringify(a) === JSON.stringify(b), errorTitle = 'Could not save' } = {}) {
  const toast = useToast()
  const copy = (value) => (value && typeof value === 'object' ? { ...value } : value)
  const draft = ref(copy(stored()))
  const dirty = computed(() => !same(draft.value, stored()))
  const saving = ref(false)
  const saved = ref(false)
  let timer

  // Values changed elsewhere (another tab, a reload) show up, unless the user changed the old ones.
  watch(stored, (value, old) => {
    if (same(draft.value, old)) draft.value = copy(value)
  }, { deep: true })
  watch(dirty, (changed) => changed && (saved.value = false))

  forms.add(dirty)
  onBeforeUnmount(() => {
    forms.delete(dirty)
    clearTimeout(timer)
  })

  async function submit() {
    if (!dirty.value || saving.value) return
    saving.value = true
    try {
      await save(draft.value)
      draft.value = copy(stored())
      saved.value = true
      clearTimeout(timer)
      timer = setTimeout(() => (saved.value = false), SAVED_MESSAGE_MS)
    } catch (err) {
      toast.add({ severity: 'error', summary: errorTitle, detail: err.message, life: 5000 })
    } finally {
      saving.value = false
    }
  }

  function discard() {
    draft.value = copy(stored())
  }

  return { draft, dirty, saving, saved, submit, discard }
}

export function anyUnsaved() {
  return [...forms].some((dirty) => dirty.value)
}

// Once, in App.vue (where the ConfirmDialog is): asks before leaving a page with unsaved settings.
// Staying on the same page (e.g. the new address after renaming a board) doesn't ask.
export function useUnsavedGuard() {
  const router = useRouter()
  const confirm = useConfirm()
  router.beforeEach((to, from) => {
    if (to.name === from.name || !anyUnsaved()) return true
    return new Promise((resolve) =>
      confirm.require({
        header: 'Unsaved changes',
        message: 'Leave without saving your changes?',
        icon: 'pi pi-exclamation-triangle',
        rejectProps: { label: 'Stay', severity: 'secondary', text: true },
        acceptProps: { label: 'Leave', severity: 'danger' },
        accept: () => resolve(true),
        reject: () => resolve(false),
        onHide: () => resolve(false),
      }),
    )
  })
  // Closing or reloading the tab: browsers only allow their own question there.
  window.addEventListener('beforeunload', (event) => {
    if (anyUnsaved()) event.preventDefault()
  })
}
