<template>
  <a-card>
    <div class="toolbar">
      <a-space>
        <a-select
          v-model:value="queryStatus"
          placeholder="状态筛选"
          allow-clear
          style="width: 160px"
          :options="statusOptions"
          @change="reload"
        />
        <a-button type="primary" @click="openCreate">新建机台</a-button>
        <a-button @click="reload">刷新</a-button>
      </a-space>
    </div>

    <a-table
      :columns="columns"
      :data-source="rows"
      :loading="loading"
      :pagination="pagination"
      row-key="id"
      @change="onTableChange"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'status'">
          <a-tag :color="MACHINE_STATUS[record.status]?.color">
            {{ MACHINE_STATUS[record.status]?.label || record.status }}
          </a-tag>
        </template>
        <template v-else-if="column.key === 'capacity'">
          {{ record.currentQty }} / {{ record.maxQty }}
        </template>
        <template v-else-if="column.key === 'action'">
          <a-button type="link" size="small" @click="openManage(record)">状态 / 容量 / Recipe</a-button>
        </template>
      </template>
    </a-table>

    <a-modal v-model:open="createOpen" title="新建机台" :confirm-loading="saving" @ok="submitCreate">
      <a-form layout="vertical">
        <a-form-item label="机台编码" required>
          <a-input v-model:value="createForm.machineCode" placeholder="如 ETCH-01" />
        </a-form-item>
        <a-form-item label="机台名称" required>
          <a-input v-model:value="createForm.machineName" placeholder="如 刻蚀机台 01" />
        </a-form-item>
        <a-form-item label="最大容量（片）" required>
          <a-input-number v-model:value="createForm.maxQty" :min="1" style="width: 100%" />
        </a-form-item>
      </a-form>
    </a-modal>

    <a-modal v-model:open="manageOpen" title="机台管理" :confirm-loading="saving" @ok="submitManage">
      <a-descriptions :column="1" size="small" bordered class="mb">
        <a-descriptions-item label="当前状态">
          <a-tag :color="MACHINE_STATUS[current.status]?.color">
            {{ MACHINE_STATUS[current.status]?.label || current.status }}
          </a-tag>
        </a-descriptions-item>
        <a-descriptions-item label="容量占用">{{ current.currentQty }} / {{ current.maxQty }}</a-descriptions-item>
        <a-descriptions-item label="装载 Recipe">{{ current.loadedRecipeCode || '未装载' }}</a-descriptions-item>
      </a-descriptions>

      <a-form layout="vertical">
        <a-form-item label="状态变更（SEMI E10）">
          <a-select v-model:value="manageForm.status" :options="statusOptions" />
        </a-form-item>
        <a-form-item label="容量调整（不得低于当前在机数量）">
          <a-input-number v-model:value="manageForm.maxQty" :min="current.currentQty || 1" style="width: 100%" />
        </a-form-item>
        <a-form-item label="装载 Recipe（进站一致性比对基准）">
          <a-select
            v-model:value="manageForm.recipeId"
            :options="recipeOptions"
            show-search
            option-filter-prop="label"
            placeholder="选择配方（code#version）"
          />
        </a-form-item>
      </a-form>
    </a-modal>
  </a-card>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { message } from 'ant-design-vue'
import {
  changeMachineStatus,
  createMachine,
  loadMachineRecipe,
  pageMachines,
  pageRecipes,
  updateMachineCapacity
} from '../../api/modeling'
import { MACHINE_STATUS } from '../../constants'

const loading = ref(false)
const rows = ref([])
const queryStatus = ref()
const pageNum = ref(1)
const pageSize = ref(20)
const total = ref(0)

const columns = [
  { title: 'ID', dataIndex: 'id', width: 70 },
  { title: '机台编码', dataIndex: 'machineCode' },
  { title: '机台名称', dataIndex: 'machineName' },
  { title: '状态', key: 'status', width: 110 },
  { title: '容量（在机/最大）', key: 'capacity', width: 130 },
  { title: '装载 Recipe', dataIndex: 'loadedRecipeCode' },
  { title: '操作', key: 'action', width: 170 }
]

const statusOptions = Object.entries(MACHINE_STATUS).map(([value, meta]) => ({ value, label: meta.label }))
const recipeOptions = ref([])

const pagination = computed(() => ({
  current: pageNum.value,
  pageSize: pageSize.value,
  total: total.value,
  showTotal: (t) => `共 ${t} 条`
}))

async function reload() {
  loading.value = true
  try {
    const page = await pageMachines(pageNum.value, pageSize.value, queryStatus.value)
    rows.value = page.records || []
    total.value = page.total || 0
  } finally {
    loading.value = false
  }
}

function onTableChange(p) {
  pageNum.value = p.current
  pageSize.value = p.pageSize
  reload()
}

// ---------- 新建 ----------
const createOpen = ref(false)
const saving = ref(false)
const createForm = reactive({ machineCode: '', machineName: '', maxQty: 25 })

function openCreate() {
  Object.assign(createForm, { machineCode: '', machineName: '', maxQty: 25 })
  createOpen.value = true
}

async function submitCreate() {
  if (!createForm.machineCode || !createForm.machineName) return
  saving.value = true
  try {
    await createMachine({ ...createForm, status: 'IDLE', currentQty: 0 })
    message.success('创建成功')
    createOpen.value = false
    await reload()
  } finally {
    saving.value = false
  }
}

// ---------- 管理 ----------
const manageOpen = ref(false)
const current = ref({})
const manageForm = reactive({ status: undefined, maxQty: undefined, recipeId: undefined })

async function openManage(record) {
  current.value = record
  Object.assign(manageForm, { status: record.status, maxQty: record.maxQty, recipeId: undefined })
  manageOpen.value = true
  const page = await pageRecipes(1, 200)
  recipeOptions.value = (page.records || []).map((r) => ({
    value: r.id,
    label: `${r.recipeCode}#v${r.version} / ${r.recipeName}`
  }))
}

async function submitManage() {
  saving.value = true
  try {
    if (manageForm.status && manageForm.status !== current.value.status) {
      await changeMachineStatus(current.value.id, manageForm.status)
    }
    if (manageForm.maxQty && manageForm.maxQty !== current.value.maxQty) {
      await updateMachineCapacity(current.value.id, manageForm.maxQty)
    }
    if (manageForm.recipeId) {
      await loadMachineRecipe(current.value.id, manageForm.recipeId)
    }
    message.success('保存成功')
    manageOpen.value = false
    await reload()
  } finally {
    saving.value = false
  }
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
</style>
