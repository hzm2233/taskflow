import { defineStore } from 'pinia'

/**
 * 全局 UI 状态：目前只保存侧边栏折叠状态，避免把业务数据塞进 Pinia。
 */
export const useAppStore = defineStore('app', {
  state: () => ({
    sidebarCollapsed: false
  }),
  actions: {
    toggleSidebar() {
      this.sidebarCollapsed = !this.sidebarCollapsed
    }
  }
})
