<template>
  <a-card>
    <div class="toolbar">
      <a-space>
        <a-select
          v-model:value="queryProductId"
          placeholder="按产品筛选"
          allow-clear
          style="width: 220px"
          :options="productOptions"
          @change="reload"
        />
        <a-button type="primary" @click="openCreate">新建配方</a-button>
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
        <template v-if="column.key === 'action'">
          <a-space>
            <a-button type="link" size="small" @click="openEdit(record)">修改名称/参数</a-button>
            <a-popconfirm title="复制既有配方定义生成新版本？" @confirm="upgrade(record)">
              <a-button type="link" size="small">升版本</a-button>
            </a-popconfirm>
          </a-space>
        </template>
      </template>
    </a-table>

    <a-modal v-model:open="createOpen" title="新建配方" :confirm-loading="saving" @ok="submitCreate">
      <a-form layout="vertical">
        <a-form-item label="配方编码" required>
          <a-input v-model:value="form.recipeCode" placeholder="如 RC-ETCH-STD" />
        </a-form-item>
        <a-form-item label="配方名称" required>
          <a-input v-model:value="form.recipeName" placeholder="如 标准刻蚀配方" />
        </a-form-item>
        <a-form-item label="产品" required>
          <a-select v-model:value="form.productId" :options="productOptions" placeholder="选择产品" />
        </a-form-item>
        <a-form-item label="绑定工序（route_step）" required>
          <a-select v-model:value="form.routeStepId" :options="stepOptions" placeholder="选择工序" />
        </a-form-item>
        <a-form-item label="参数摘要">
          <a-textarea v-model:value="form.paramDigest" :rows="3" placeholder="工艺参数 JSON 摘要" />
        </a-form-item>
      </a-form>
    </a-modal>

    <a-modal v-model:open="editOpen" title="修改配方（仅名称与参数摘要）" :confirm-loading="saving" @ok="submitEdit">
      <a-form layout="vertical">
        <a-form-item label="配方名称">
          <a-input v-model:value="editForm.recipeName" />
        </a-form-item>
        <a-form-item label="参数摘要">
          <a-textarea v-model:value="editForm.paramDigest" :rows="3" />
        </a-form-item>
      </a-form>
    </a-modal>
  </a-card>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { message } from 'ant-design-vue'
import { createRecipe, newRecipeVersion, pageRecipes, updateRecipeDigest } from '../../api/modeling'
import { pageProducts } from '../../api/modeling'
import { getRouteDetail } from '../../api/modeling'

const loading = ref(false)
const rows = ref([])
const queryProductId = ref()
const pageNum = ref(1)
const pageSize = ref(20)
const total = ref(0)

const columns = [
  { title: 'ID', dataIndex: 'id', width: 80 },
  { title: '配方编码', dataIndex: 'recipeCode' },
  { title: '配方名称', dataIndex: 'recipeName' },
  { title: '版本', dataIndex: 'version', width: 80 },
  { title: '产品 ID', dataIndex: 'productId', width: 100 },
  { title: '工序 ID', dataIndex: 'routeStepId', width: 100 },
  { title: '参数摘要', dataIndex: 'paramDigest', ellipsis: true },
  { title: '操作', key: 'action', width: 200 }
]

const pagination = computed(() => ({
  current: pageNum.value,
  pageSize: pageSize.value,
  total: total.value,
  showTotal: (t) => `共 ${t} 条`
}))

const productOptions = ref([])
const stepOptions = ref([])

async function reload() {
  loading.value = true
  try {
    const page = await pageRecipes(pageNum.value, pageSize.value, queryProductId.value)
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

async function loadProducts() {
  const products = await pageProducts(1, 200)
  productOptions.value = (products.records || []).map((p) => ({
    value: p.id,
    label: `${p.productCode} / ${p.productName}`
  }))
}

async function loadSteps(routeId) {
  const data = await getRouteDetail(routeId)
  stepOptions.value = (data.steps || []).map((s) => ({
    value: s.id,
    label: `#${s.stepSeq} ${s.stepCode} / ${s.stepName}（路线 ${routeId}）`
  }))
}

// ---------- 新建 ----------
const createOpen = ref(false)
const saving = ref(false)
const form = reactive({ recipeCode: '', recipeName: '', productId: undefined, routeStepId: undefined, paramDigest: '' })

async function openCreate() {
  Object.assign(form, { recipeCode: '', recipeName: '', productId: undefined, routeStepId: undefined, paramDigest: '' })
  createOpen.value = true
  await loadProducts()
}

async function submitCreate() {
  if (!form.recipeCode || !form.recipeName || !form.productId || !form.routeStepId) return
  saving.value = true
  try {
    await createRecipe({ ...form, paramDigest: form.paramDigest || undefined })
    message.success('创建成功')
    createOpen.value = false
    await reload()
  } finally {
    saving.value = false
  }
}

// ---------- 编辑 ----------
const editOpen = ref(false)
const editForm = reactive({ id: null, recipeName: '', paramDigest: '' })

function openEdit(record) {
  Object.assign(editForm, {
    id: record.id,
    recipeName: record.recipeName,
    paramDigest: record.paramDigest || ''
  })
  editOpen.value = true
}

async function submitEdit() {
  saving.value = true
  try {
    await updateRecipeDigest(editForm.id, editForm.recipeName, editForm.paramDigest)
    message.success('更新成功')
    editOpen.value = false
    await reload()
  } finally {
    saving.value = false
  }
}

async function upgrade(record) {
  await newRecipeVersion(record.id)
  message.success('已生成新版本')
  await reload()
}

onMounted(reload)
</script>

<style scoped>
.toolbar {
  margin-bottom: 16px;
}
</style>
