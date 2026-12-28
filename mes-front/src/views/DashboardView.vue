<template>
  <a-spin :spinning="loading">
    <a-row :gutter="16">
      <a-col :span="8">
        <a-card title="Lot 状态分布">
          <template #extra>
            <router-link to="/lots">前往管理</router-link>
          </template>
          <div class="stat-grid">
            <div v-for="(meta, key) in LOT_STATUS" :key="key" class="stat-item">
              <a-badge :color="badgeColor(meta.color)" :text="meta.label" />
              <span class="stat-num">{{ countByStatus(key) }}</span>
            </div>
          </div>
        </a-card>
      </a-col>
      <a-col :span="8">
        <a-card title="机台状态（SEMI E10）">
          <template #extra>
            <router-link to="/modeling/machines">前往管理</router-link>
          </template>
          <div class="stat-grid">
            <div v-for="(meta, key) in MACHINE_STATUS" :key="key" class="stat-item">
              <a-badge :color="badgeColor(meta.color)" :text="meta.label" />
              <span class="stat-num">{{ machineCountByStatus(key) }}</span>
            </div>
          </div>
        </a-card>
      </a-col>
      <a-col :span="8">
        <a-card title="机台容量占用">
          <template #extra>
            <router-link to="/modeling/machines">前往管理</router-link>
          </template>
          <div class="capacity-list">
            <div v-for="m in machines" :key="m.id" class="capacity-row">
              <span class="cap-code">{{ m.machineCode }}</span>
              <a-progress
                :percent="m.maxQty ? Math.round((m.currentQty / m.maxQty) * 100) : 0"
                :status="m.maxQty && m.currentQty >= m.maxQty ? 'exception' : 'normal'"
                size="small"
              />
              <span class="cap-qty">{{ m.currentQty }}/{{ m.maxQty }}</span>
            </div>
            <a-empty v-if="!machines.length" description="暂无机台" />
          </div>
        </a-card>
      </a-col>
    </a-row>
  </a-spin>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { pageLots } from '../api/lots'
import { pageMachines } from '../api/modeling'
import { LOT_STATUS, MACHINE_STATUS } from '../constants'

const loading = ref(false)
const lots = ref([])
const machines = ref([])

const colorMap = {
  default: 'gray',
  blue: 'blue',
  green: 'green',
  orange: 'orange',
  purple: 'purple',
  red: 'red'
}

function badgeColor(color) {
  return colorMap[color] || 'blue'
}

function countByStatus(status) {
  return lots.value.filter((l) => l.status === status).length
}

function machineCountByStatus(status) {
  return machines.value.filter((m) => m.status === status).length
}

onMounted(async () => {
  loading.value = true
  try {
    const [lotPage, machinePage] = await Promise.all([pageLots(1, 200), pageMachines(1, 200)])
    lots.value = lotPage.records || []
    machines.value = machinePage.records || []
  } finally {
    loading.value = false
  }
})
</script>

<style scoped>
.stat-grid {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.stat-item {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.stat-num {
  font-size: 18px;
  font-weight: 600;
}
.capacity-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
  max-height: 240px;
  overflow: auto;
}
.capacity-row {
  display: flex;
  align-items: center;
  gap: 8px;
}
.cap-code {
  width: 90px;
  flex-shrink: 0;
}
.cap-qty {
  width: 60px;
  text-align: right;
  flex-shrink: 0;
  color: rgba(0, 0, 0, 0.45);
}
</style>
