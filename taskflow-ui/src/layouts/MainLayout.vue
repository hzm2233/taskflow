<template>
  <el-container class="layout">
    <el-aside :width="collapsed ? '64px' : '220px'" class="sidebar">
      <div class="logo">{{ collapsed ? 'TF' : 'TaskFlow' }}</div>
      <el-menu
        :default-active="activeMenu"
        :collapse="collapsed"
        :collapse-transition="false"
        router
        class="sidebar-menu"
        background-color="#1f2d3d"
        text-color="#c0c4cc"
        active-text-color="#409eff"
      >
        <el-menu-item index="/">
          <span class="menu-icon">📊</span>
          <template #title>仪表盘</template>
        </el-menu-item>
        <el-menu-item index="/jobs">
          <span class="menu-icon">🗂</span>
          <template #title>任务管理</template>
        </el-menu-item>
        <el-menu-item index="/executions">
          <span class="menu-icon">📋</span>
          <template #title>执行记录</template>
        </el-menu-item>
        <el-menu-item index="/workers">
          <span class="menu-icon">🖥</span>
          <template #title>Worker 节点</template>
        </el-menu-item>
        <el-menu-item index="/dlq">
          <span class="menu-icon">📮</span>
          <template #title>死信队列</template>
        </el-menu-item>
      </el-menu>
    </el-aside>

    <el-container class="body">
      <el-header class="header">
        <div class="header-left">
          <el-button link type="primary" @click="store.toggleSidebar">
            {{ collapsed ? '展开' : '收起' }}
          </el-button>
          <span class="page-title">{{ pageTitle }}</span>
        </div>
        <div class="header-right">TaskFlow Admin</div>
      </el-header>
      <el-main class="content">
        <router-view />
      </el-main>
    </el-container>
  </el-container>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import { useAppStore } from '../stores/app'

const store = useAppStore()
const route = useRoute()

// 侧边栏折叠状态来自 Pinia；菜单高亮与页面标题来自当前路由。
const collapsed = computed(() => store.sidebarCollapsed)
const activeMenu = computed(() => route.path)
const pageTitle = computed(() => (route.meta.title as string) || 'TaskFlow')
</script>

<style scoped>
.layout {
  height: 100vh;
  overflow: hidden;
}

.sidebar {
  background: #1f2d3d;
  transition: width 0.2s ease;
  overflow-x: hidden;
}

.logo {
  height: 60px;
  line-height: 60px;
  text-align: center;
  color: #fff;
  font-size: 20px;
  font-weight: 700;
  letter-spacing: 0.5px;
  white-space: nowrap;
}

.sidebar-menu {
  border-right: none;
}

.menu-icon {
  display: inline-block;
  width: 24px;
  font-size: 16px;
  text-align: center;
}

.body {
  min-width: 0;
}

.header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  background: #fff;
  border-bottom: 1px solid #e4e7ed;
}

.header-left {
  display: flex;
  align-items: center;
  gap: 12px;
}

.header-right {
  color: #909399;
  font-size: 12px;
}

.content {
  background: #f5f7fa;
  padding: 20px;
  overflow-y: auto;
}
</style>
