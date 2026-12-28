<template>
  <a-card>
    <div class="toolbar">
      <a-space>
        <a-button type="primary" @click="openCreate">新建产品</a-button>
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
            <a-button type="link" size="small" @click="openEdit(record)">编辑</a-button>
            <a-popconfirm title="确认删除该产品？" @confirm="remove(record.id)">
              <a-button type="link" size="small" danger>删除</a-button>
            </a-popconfirm>
          </a-space>
        </template>
      </template>
    </a-table>

    <a-modal v-model:open="modalOpen" :title="editing ? '编辑产品' : '新建产品'" :confirm-loading="saving" @ok="submit">
      <a-form layout="vertical">
        <a-form-item label="产品编码" required>
          <a-input v-model:value="form.productCode" :disabled="editing" placeholder="如 PROD-A100" />
        </a-form-item>
        <a-form-item label="产品名称" required>
          <a-input v-model:value="form.productName" placeholder="如 64Gb NAND" />
        </a-form-item>
      </a-form>
    </a-modal>
  </a-card>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { message } from 'ant-design-vue'
import { createProduct, deleteProduct, pageProducts, updateProduct } from '../../api/modeling'

const loading = ref(false)
const rows = ref([])
const pageNum = ref(1)
const pageSize = ref(20)
const total = ref(0)

const columns = [
  { title: 'ID', dataIndex: 'id', width: 80 },
  { title: '产品编码', dataIndex: 'productCode' },
  { title: '产品名称', dataIndex: 'productName' },
  { title: '创建时间', dataIndex: 'createdAt', width: 200 },
  { title: '操作', key: 'action', width: 140 }
]

const pagination = computed(() => ({
  current: pageNum.value,
  pageSize: pageSize.value,
  total: total.value,
  showTotal: (t) => `共 ${t} 条`
}))

async function reload() {
  loading.value = true
  try {
    const page = await pageProducts(pageNum.value, pageSize.value)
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

const modalOpen = ref(false)
const saving = ref(false)
const editing = ref(null)
const form = reactive({ productCode: '', productName: '' })

function openCreate() {
  editing.value = null
  Object.assign(form, { productCode: '', productName: '' })
  modalOpen.value = true
}

function openEdit(record) {
  editing.value = record
  Object.assign(form, { productCode: record.productCode, productName: record.productName })
  modalOpen.value = true
}

async function submit() {
  if (!form.productCode || !form.productName) return
  saving.value = true
  try {
    if (editing.value) {
      await updateProduct(editing.value.id, { ...form })
      message.success('更新成功')
    } else {
      await createProduct({ ...form })
      message.success('创建成功')
    }
    modalOpen.value = false
    await reload()
  } finally {
    saving.value = false
  }
}

async function remove(id) {
  await deleteProduct(id)
  message.success('删除成功')
  await reload()
}

onMounted(reload)
</script>

<style scoped>
.toolbar {
  margin-bottom: 16px;
}
</style>
