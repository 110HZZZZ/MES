<template>
  <a-layout style="min-height: 100vh">
    <a-layout-sider v-model:collapsed="collapsed" collapsible theme="dark">
      <div class="logo">
        <span v-if="!collapsed">MES 核心流转引擎</span>
        <span v-else>MES</span>
      </div>
      <a-menu v-model:selectedKeys="selectedKeys" theme="dark" mode="inline" @click="onMenuClick">
        <a-menu-item key="/dashboard">
          <span>生产总览</span>
        </a-menu-item>
        <a-menu-item key="/lots">
          <span>Lot 批次管理</span>
        </a-menu-item>
        <a-sub-menu key="modeling">
          <template #title>
            <span>工厂建模</span>
          </template>
          <a-menu-item key="/modeling/products">产品管理</a-menu-item>
          <a-menu-item key="/modeling/machines">机台管理</a-menu-item>
          <a-menu-item key="/modeling/machine-groups">机台组管理</a-menu-item>
          <a-menu-item key="/modeling/routes">工艺路线</a-menu-item>
          <a-menu-item key="/modeling/recipes">产品配方</a-menu-item>
        </a-sub-menu>
      </a-menu>
    </a-layout-sider>
    <a-layout>
      <a-layout-header class="header">
        <a-breadcrumb>
          <a-breadcrumb-item>MES</a-breadcrumb-item>
          <a-breadcrumb-item>{{ route.meta.title }}</a-breadcrumb-item>
        </a-breadcrumb>
      </a-layout-header>
      <a-layout-content class="content">
        <router-view />
      </a-layout-content>
    </a-layout>
  </a-layout>
</template>

<script setup>
import { ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'

const route = useRoute()
const router = useRouter()
const collapsed = ref(false)
const selectedKeys = ref([route.path])

watch(() => route.path, (path) => {
  selectedKeys.value = [path]
})

const onMenuClick = ({ key }) => {
  if (key !== route.path) router.push(key)
}
</script>

<style scoped>
.logo {
  height: 48px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #fff;
  font-weight: 600;
  font-size: 15px;
  background: rgba(255, 255, 255, 0.08);
}
.header {
  background: #fff;
  padding: 0 24px;
  display: flex;
  align-items: center;
}
.content {
  margin: 16px;
}
</style>
