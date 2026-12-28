<template>
  <a-card>
    <div class="toolbar">
      <a-space>
        <a-input
          v-model:value="queryCode"
          placeholder="按路线编码搜索"
          allow-clear
          style="width: 200px"
          @press-enter="reload"
        />
        <a-button type="primary" @click="openCreate">新建路线</a-button>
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
            <a-button type="link" size="small" @click="openDetail(record)">工序明细</a-button>
            <a-popconfirm title="复制最新版本全部工序生成 version+1？" @confirm="upgrade(record)">
              <a-button type="link" size="small">升版本</a-button>
            </a-popconfirm>
          </a-space>
        </template>
      </template>
    </a-table>

    <!-- 新建路线：含工序序列 -->
    <a-modal v-model:open="createOpen" title="新建工艺路线" width="820px" :confirm-loading="saving" @ok="submitCreate">
      <a-form layout="vertical">
        <a-row :gutter="16">
          <a-col :span="8">
            <a-form-item label="路线编码" required>
              <a-input v-model:value="createForm.routeCode" placeholder="如 RT-NAND-STD" />
            </a-form-item>
          </a-col>
          <a-col :span="8">
            <a-form-item label="路线名称" required>
              <a-input v-model:value="createForm.routeName" placeholder="如 NAND 标准流程" />
            </a-form-item>
          </a-col>
          <a-col :span="8">
            <a-form-item label="所属产品">
              <a-select v-model:value="createForm.productId" :options="productOptions" allow-clear placeholder="选择产品" />
            </a-form-item>
          </a-col>
        </a-row>

        <a-form-item label="工序序列（step_seq 从 1 连续递增）" required>
          <a-button type="dashed" block @click="addStep">+ 添加工序</a-button>
        </a-form-item>
        <div v-for="(step, idx) in createForm.steps" :key="idx" class="step-row">
          <a-tag color="blue">{{ idx + 1 }}</a-tag>
          <a-input v-model:value="step.stepCode" placeholder="工序编码" style="width: 150px" />
          <a-input v-model:value="step.stepName" placeholder="工序名称" style="width: 160px" />
          <a-select
            v-model:value="step.machineGroupId"
            :options="groupOptions"
            placeholder="机台组"
            style="width: 200px"
          />
          <a-select
            v-model:value="step.defaultRecipeId"
            :options="recipeOptions"
            placeholder="默认配方（可选）"
            allow-clear
            style="width: 180px"
          />
          <a-button type="text" danger @click="createForm.steps.splice(idx, 1)">删除</a-button>
        </div>
      </a-form>
    </a-modal>

    <!-- 工序明细 / 编辑 -->
    <a-drawer v-model:open="detailOpen" :title="`工序明细：${current.routeCode} v${current.version}`" width="720px">
      <a-table
        :columns="stepColumns"
        :data-source="steps"
        :pagination="false"
        row-key="id"
        size="small"
        class="mb"
      />
      <a-space>
        <a-button type="primary" :disabled="stepsLocked" @click="openEditSteps">
          {{ stepsLocked ? '已被 Lot 引用，修改须升版本' : '编辑工序序列' }}
        </a-button>
        <a-popconfirm title="复制最新版本全部工序生成 version+1？" @confirm="upgrade(current)">
          <a-button>升版本</a-button>
        </a-popconfirm>
      </a-space>
    </a-drawer>

    <!-- 编辑工序序列 -->
    <a-modal v-model:open="editStepsOpen" title="全量替换工序序列" width="820px" :confirm-loading="saving" @ok="submitSteps">
      <a-alert
        v-if="stepsLocked"
        message="该路线版本已被 Lot 引用，后端将拒绝修改；请改用「升版本」。"
        type="warning"
        show-icon
        class="mb"
      />
      <div v-for="(step, idx) in editSteps" :key="idx" class="step-row">
        <a-tag color="blue">{{ idx + 1 }}</a-tag>
        <a-input v-model:value="step.stepCode" placeholder="工序编码" style="width: 150px" />
        <a-input v-model:value="step.stepName" placeholder="工序名称" style="width: 160px" />
        <a-select v-model:value="step.machineGroupId" :options="groupOptions" placeholder="机台组" style="width: 200px" />
        <a-select
          v-model:value="step.defaultRecipeId"
          :options="recipeOptions"
          placeholder="默认配方（可选）"
          allow-clear
          style="width: 180px"
        />
        <a-button type="text" danger @click="editSteps.splice(idx, 1)">删除</a-button>
      </div>
      <a-button type="dashed" block @click="editSteps.push({ stepCode: '', stepName: '', machineGroupId: undefined, defaultRecipeId: undefined })">
        + 添加工序
      </a-button>
    </a-modal>
  </a-card>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { message } from 'ant-design-vue'
import {
  createRoute,
  getRouteDetail,
  newRouteVersion,
  pageRoutes,
  updateRouteSteps
} from '../../api/modeling'
import { listMachineGroups, pageProducts, pageRecipes } from '../../api/modeling'

const loading = ref(false)
const rows = ref([])
const queryCode = ref()
const pageNum = ref(1)
const pageSize = ref(20)
const total = ref(0)

const columns = [
  { title: 'ID', dataIndex: 'id', width: 80 },
  { title: '路线编码', dataIndex: 'routeCode' },
  { title: '路线名称', dataIndex: 'routeName' },
  { title: '版本', dataIndex: 'version', width: 80 },
  { title: '产品 ID', dataIndex: 'productId', width: 100 },
  { title: '操作', key: 'action', width: 200 }
]

const pagination = computed(() => ({
  current: pageNum.value,
  pageSize: pageSize.value,
  total: total.value,
  showTotal: (t) => `共 ${t} 条`
}))

const stepColumns = [
  { title: '序号', dataIndex: 'stepSeq', width: 70 },
  { title: '工序编码', dataIndex: 'stepCode' },
  { title: '工序名称', dataIndex: 'stepName' },
  { title: '机台组', dataIndex: 'machineGroupId', width: 110 },
  { title: '默认配方', dataIndex: 'defaultRecipeId', width: 110 }
]

async function reload() {
  loading.value = true
  try {
    const page = await pageRoutes(pageNum.value, pageSize.value, queryCode.value || undefined)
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

async function upgrade(record) {
  const newId = await newRouteVersion(record.routeCode)
  message.success(`已生成新版本（route id=${newId}）`)
  await reload()
}

const productOptions = ref([])
const groupOptions = ref([])
const recipeOptions = ref([])

async function loadRefs() {
  const [products, groups, recipes] = await Promise.all([
    pageProducts(1, 200),
    listMachineGroups(),
    pageRecipes(1, 200)
  ])
  productOptions.value = (products.records || []).map((p) => ({
    value: p.id,
    label: `${p.productCode} / ${p.productName}`
  }))
  const groupList = Array.isArray(groups) ? groups : groups.records || []
  groupOptions.value = groupList.map((g) => ({ value: g.id, label: `${g.groupCode} / ${g.groupName}` }))
  recipeOptions.value = (recipes.records || []).map((r) => ({
    value: r.id,
    label: `${r.recipeCode}#v${r.version}`
  }))
}

const emptyStep = () => ({ stepCode: '', stepName: '', machineGroupId: undefined, defaultRecipeId: undefined })

// ---------- 新建 ----------
const createOpen = ref(false)
const saving = ref(false)
const createForm = reactive({ routeCode: '', routeName: '', productId: undefined, steps: [] })

async function openCreate() {
  Object.assign(createForm, { routeCode: '', routeName: '', productId: undefined, steps: [emptyStep()] })
  createOpen.value = true
  await loadRefs()
}

function addStep() {
  createForm.steps.push(emptyStep())
}

async function submitCreate() {
  if (!createForm.routeCode || !createForm.routeName || !createForm.steps.length) return
  saving.value = true
  try {
    await createRoute({
      routeCode: createForm.routeCode,
      routeName: createForm.routeName,
      productId: createForm.productId || undefined,
      steps: createForm.steps.map((s, i) => ({
        stepSeq: i + 1,
        stepCode: s.stepCode,
        stepName: s.stepName,
        machineGroupId: s.machineGroupId,
        defaultRecipeId: s.defaultRecipeId || undefined
      }))
    })
    message.success('创建成功')
    createOpen.value = false
    await reload()
  } finally {
    saving.value = false
  }
}

// ---------- 明细 / 编辑 ----------
const detailOpen = ref(false)
const current = ref({})
const steps = ref([])
const stepsLocked = ref(false)
const editStepsOpen = ref(false)
const editSteps = ref([])

async function openDetail(record) {
  detailOpen.value = true
  await loadRefs()
  const data = await getRouteDetail(record.id)
  current.value = { ...record, ...data.route }
  steps.value = data.steps || []
  stepsLocked.value = false
}

function openEditSteps() {
  editSteps.value = steps.value.map((s) => ({
    stepSeq: s.stepSeq,
    stepCode: s.stepCode,
    stepName: s.stepName,
    machineGroupId: s.machineGroupId,
    defaultRecipeId: s.defaultRecipeId || undefined
  }))
  editStepsOpen.value = true
}

async function submitSteps() {
  saving.value = true
  try {
    await updateRouteSteps(current.value.id, editSteps.value.map((s, i) => ({
      stepSeq: i + 1,
      stepCode: s.stepCode,
      stepName: s.stepName,
      machineGroupId: s.machineGroupId,
      defaultRecipeId: s.defaultRecipeId || undefined
    })))
    message.success('工序序列已替换')
    editStepsOpen.value = false
    const data = await getRouteDetail(current.value.id)
    steps.value = data.steps || []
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
.step-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
}
</style>
