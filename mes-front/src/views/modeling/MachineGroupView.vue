<template>
  <a-card>
    <div class="toolbar">
      <a-space>
        <a-button type="primary" @click="openCreate">新建机台组</a-button>
        <a-button @click="reload">刷新</a-button>
      </a-space>
    </div>

    <a-table :columns="columns" :data-source="rows" :loading="loading" :pagination="false" row-key="id">
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'action'">
          <a-button type="link" size="small" @click="openManage(record)">成员维护</a-button>
        </template>
      </template>
    </a-table>

    <a-modal v-model:open="createOpen" title="新建机台组" :confirm-loading="saving" @ok="submitCreate">
      <a-form layout="vertical">
        <a-form-item label="机台组编码" required>
          <a-input v-model:value="createForm.groupCode" placeholder="如 GRP-ETCH" />
        </a-form-item>
        <a-form-item label="机台组名称" required>
          <a-input v-model:value="createForm.groupName" placeholder="如 刻蚀机台组" />
        </a-form-item>
        <a-form-item label="成员机台" required>
          <a-select
            v-model:value="createForm.machineIds"
            mode="multiple"
            :options="machineOptions"
            placeholder="选择初始成员机台"
          />
        </a-form-item>
      </a-form>
    </a-modal>

    <a-modal v-model:open="manageOpen" :title="`成员维护：${current.groupName || ''}`" :confirm-loading="saving" @ok="submitAdd">
      <a-descriptions :column="1" size="small" bordered class="mb">
        <a-descriptions-item label="编码">{{ current.groupCode }}</a-descriptions-item>
        <a-descriptions-item label="成员机台 ID">{{ (current.memberMachineIds || []).join(', ') || '无' }}</a-descriptions-item>
      </a-descriptions>
      <a-form layout="vertical">
        <a-form-item label="追加成员机台">
          <a-select v-model:value="addIds" mode="multiple" :options="machineOptions" placeholder="选择要加入的机台" />
        </a-form-item>
      </a-form>
      <a-divider>现有成员</a-divider>
      <div class="members">
        <a-tag
          v-for="mid in current.memberMachineIds || []"
          :key="mid"
          closable
          @close.prevent="removeMember(mid)"
        >
          {{ machineLabel(mid) }}
        </a-tag>
        <span v-if="!(current.memberMachineIds || []).length" class="empty">暂无成员</span>
      </div>
    </a-modal>
  </a-card>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { message } from 'ant-design-vue'
import {
  addGroupItems,
  createMachineGroup,
  getMachineGroup,
  listMachineGroups,
  pageMachines,
  removeGroupItem
} from '../../api/modeling'

const loading = ref(false)
const rows = ref([])
const machineOptions = ref([])

const columns = [
  { title: 'ID', dataIndex: 'id', width: 80 },
  { title: '机台组编码', dataIndex: 'groupCode' },
  { title: '机台组名称', dataIndex: 'groupName' },
  { title: '操作', key: 'action', width: 140 }
]

async function reload() {
  loading.value = true
  try {
    const list = await listMachineGroups()
    rows.value = Array.isArray(list) ? list : list.records || []
  } finally {
    loading.value = false
  }
}

async function loadMachines() {
  const page = await pageMachines(1, 200)
  machineOptions.value = (page.records || []).map((m) => ({
    value: m.id,
    label: `${m.machineCode} / ${m.machineName}`
  }))
}

function machineLabel(mid) {
  const opt = machineOptions.value.find((o) => o.value === mid)
  return opt ? opt.label : `机台#${mid}`
}

// ---------- 新建 ----------
const createOpen = ref(false)
const saving = ref(false)
const createForm = reactive({ groupCode: '', groupName: '', machineIds: [] })

async function openCreate() {
  Object.assign(createForm, { groupCode: '', groupName: '', machineIds: [] })
  createOpen.value = true
  await loadMachines()
}

async function submitCreate() {
  if (!createForm.groupCode || !createForm.groupName || !createForm.machineIds.length) return
  saving.value = true
  try {
    await createMachineGroup({ ...createForm })
    message.success('创建成功')
    createOpen.value = false
    await reload()
  } finally {
    saving.value = false
  }
}

// ---------- 成员维护 ----------
const manageOpen = ref(false)
const current = ref({})
const addIds = ref([])

async function openManage(record) {
  manageOpen.value = true
  addIds.value = []
  await loadMachines()
  const data = await getMachineGroup(record.id)
  current.value = { ...record, ...data }
}

async function submitAdd() {
  if (!addIds.value.length) return
  saving.value = true
  try {
    await addGroupItems(current.value.id, addIds.value)
    message.success('追加成功')
    addIds.value = []
    const data = await getMachineGroup(current.value.id)
    current.value = { ...current.value, ...data }
  } finally {
    saving.value = false
  }
}

async function removeMember(mid) {
  await removeGroupItem(current.value.id, mid)
  message.success('已移除')
  const data = await getMachineGroup(current.value.id)
  current.value = { ...current.value, ...data }
}

onMounted(reload)
</script>

<style scoped>
.toolbar {
  margin-bottom: 16px;
}
.mb {
  margin-bottom: 16px;
}
.members {
  min-height: 32px;
}
.empty {
  color: rgba(0, 0, 0, 0.45);
}
</style>
