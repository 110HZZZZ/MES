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
        <a-button type="primary" @click="openCreate">创建 Lot</a-button>
        <a-button @click="reload">刷新</a-button>
      </a-space>
    </div>

    <a-table
      :columns="columns"
      :data-source="rows"
      :loading="loading"
      :pagination="pagination"
      row-key="lotId"
      @change="onTableChange"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'status'">
          <a-tag :color="LOT_STATUS[record.status]?.color">{{ LOT_STATUS[record.status]?.label || record.status }}</a-tag>
        </template>
        <template v-else-if="column.key === 'action'">
          <a-button type="link" size="small" @click="goDetail(record.lotId)">详情 / 过账操作</a-button>
        </template>
      </template>
    </a-table>

    <a-modal v-model:open="createOpen" title="创建 Lot" @ok="submitCreate" :confirm-loading="creating">
      <a-form layout="vertical">
        <a-form-item label="批次编号（留空由后端生成）">
          <a-input v-model:value="form.lotNo" placeholder="如 LOT-20261228-001" />
        </a-form-item>
        <a-form-item label="产品" required>
          <a-select v-model:value="form.productId" :options="productOptions" placeholder="选择产品" />
        </a-form-item>
        <a-form-item label="工艺路线" required>
          <a-select v-model:value="form.routeId" :options="routeOptions" placeholder="选择路线（创建后锁定版本）" />
        </a-form-item>
        <a-form-item label="数量" required>
          <a-input-number v-model:value="form.qty" :min="1" style="width: 100%" />
        </a-form-item>
        <a-form-item label="操作员" required>
          <a-input v-model:value="form.operator" placeholder="操作员工号" />
        </a-form-item>
      </a-form>
    </a-modal>
  </a-card>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { createLot, pageLots } from '../../api/lots'
import { pageProducts, pageRoutes } from '../../api/modeling'
import { LOT_STATUS } from '../../constants'

const router = useRouter()
const loading = ref(false)
const rows = ref([])
const queryStatus = ref()
const pageNum = ref(1)
const pageSize = ref(20)
const total = ref(0)

const columns = [
  { title: '批次编号', dataIndex: 'lotId', key: 'lotId' },
  { title: '产品 ID', dataIndex: 'productId', key: 'productId', width: 100 },
  { title: '路线 ID', dataIndex: 'routeId', key: 'routeId', width: 100 },
  { title: '路线版本', dataIndex: 'routeVersion', key: 'routeVersion', width: 90 },
  { title: '当前工序', dataIndex: 'currentStepSeq', key: 'currentStepSeq', width: 90 },
  { title: '数量', dataIndex: 'qty', key: 'qty', width: 80 },
  { title: '状态', key: 'status', width: 100 },
  { title: '在机机台', dataIndex: 'currentMachineId', key: 'currentMachineId', width: 100 },
  { title: '操作', key: 'action', width: 150 }
]

const statusOptions = Object.entries(LOT_STATUS).map(([value, meta]) => ({ value, label: meta.label }))

const pagination = computed(() => ({
  current: pageNum.value,
  pageSize: pageSize.value,
  total: total.value,
  showTotal: (t) => `共 ${t} 条`
}))

async function reload() {
  loading.value = true
  try {
    const page = await pageLots(pageNum.value, pageSize.value, queryStatus.value)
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

function goDetail(lotId) {
  router.push(`/lots/${lotId}`)
}

// ---------- 创建 ----------
const createOpen = ref(false)
const creating = ref(false)
const form = reactive({ lotNo: '', productId: undefined, routeId: undefined, qty: 1, operator: '' })
const productOptions = ref([])
const routeOptions = ref([])

async function openCreate() {
  createOpen.value = true
  const [products, routes] = await Promise.all([pageProducts(1, 200), pageRoutes(1, 200)])
  productOptions.value = (products.records || []).map((p) => ({
    value: p.id,
    label: `${p.productCode} / ${p.productName}`
  }))
  routeOptions.value = (routes.records || []).map((r) => ({
    value: r.id,
    label: `${r.routeCode} v${r.version} / ${r.routeName}`
  }))
}

async function submitCreate() {
  if (!form.productId || !form.routeId || !form.operator) {
    return
  }
  creating.value = true
  try {
    const payload = {
      lotNo: form.lotNo || undefined,
      productId: form.productId,
      routeId: form.routeId,
      qty: form.qty,
      operator: form.operator
    }
    const lotId = await createLot(payload)
    createOpen.value = false
    Object.assign(form, { lotNo: '', productId: undefined, routeId: undefined, qty: 1, operator: '' })
    await reload()
    router.push(`/lots/${lotId}`)
  } finally {
    creating.value = false
  }
}

onMounted(reload)
</script>

<style scoped>
.toolbar {
  margin-bottom: 16px;
}
</style>
