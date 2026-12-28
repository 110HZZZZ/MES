<template>
  <a-spin :spinning="loading">
    <a-card title="Lot 信息" class="block">
      <template #extra>
        <a-button @click="back">返回列表</a-button>
      </template>
      <a-descriptions :column="3" bordered size="small">
        <a-descriptions-item label="批次编号">{{ lot?.lotId }}</a-descriptions-item>
        <a-descriptions-item label="状态">
          <a-tag v-if="lot" :color="LOT_STATUS[lot.status]?.color">
            {{ LOT_STATUS[lot.status]?.label || lot.status }}
          </a-tag>
        </a-descriptions-item>
        <a-descriptions-item label="数量">{{ lot?.qty }}</a-descriptions-item>
        <a-descriptions-item label="产品 ID">{{ lot?.productId }}</a-descriptions-item>
        <a-descriptions-item label="路线">{{ lot?.routeId }}（v{{ lot?.routeVersion }}）</a-descriptions-item>
        <a-descriptions-item label="当前工序">{{ lot?.currentStepSeq }}</a-descriptions-item>
        <a-descriptions-item label="在机机台">{{ lot?.currentMachineId ?? '-' }}</a-descriptions-item>
        <a-descriptions-item label="乐观锁版本">{{ lot?.version }}</a-descriptions-item>
        <a-descriptions-item label="创建时间">{{ lot?.createdAt }}</a-descriptions-item>
      </a-descriptions>

      <a-space class="actions" wrap>
        <a-button v-if="lot?.status === 'CREATED'" type="primary" @click="doRelease">Release 投料</a-button>
        <a-button v-if="lot?.status === 'WAITING'" type="primary" @click="openTrackIn">Track-In 进站</a-button>
        <a-button v-if="lot?.status === 'PROCESSING'" type="primary" @click="doTrackOut">Track-Out 出站</a-button>
        <a-button v-if="['WAITING', 'PROCESSING'].includes(lot?.status)" danger @click="openHold">Hold 暂扣</a-button>
        <a-button v-if="lot?.status === 'HELD'" type="primary" @click="doReleaseHold">Release-Hold 放行</a-button>
      </a-space>
    </a-card>

    <a-card title="状态流转轨迹" class="block">
      <a-timeline>
        <a-timeline-item v-for="h in history" :key="h.id" :color="h.toStatus === 'HELD' ? 'red' : 'green'">
          <p class="h-event">{{ LOT_EVENT[h.event] || h.event }}
            <a-tag>{{ h.fromStatus }} → {{ h.toStatus }}</a-tag>
          </p>
          <p class="h-meta">
            {{ h.createdAt }} · 操作员 {{ h.operator }}
            <template v-if="h.machineId"> · 机台 {{ h.machineId }}</template>
            <template v-if="h.requestId"> · 幂等ID {{ h.requestId }}</template>
          </p>
          <p v-if="h.remark" class="h-meta">{{ h.remark }}</p>
        </a-timeline-item>
      </a-timeline>
    </a-card>

    <!-- Track-In：选择机台 -->
    <a-modal v-model:open="trackInOpen" title="Track-In 进站" :confirm-loading="acting" @ok="submitTrackIn">
      <a-alert
        message="进站将依次执行防呆规则链（机台状态 / 容量 / Recipe 一致性 / Q-Time），通过后原子占用容量并锁定路线版本。"
        type="info"
        show-icon
        class="mb"
      />
      <a-form layout="vertical">
        <a-form-item label="目标机台" required>
          <a-select
            v-model:value="trackInMachineId"
            :options="machineOptions"
            show-search
            option-filter-prop="label"
            placeholder="选择机台（仅 Run/Idle 可进站）"
          />
        </a-form-item>
        <a-form-item label="操作员" required>
          <a-input v-model:value="operator" placeholder="操作员工号" />
        </a-form-item>
      </a-form>
    </a-modal>

    <!-- Hold -->
    <a-modal v-model:open="holdOpen" title="Hold 暂扣" :confirm-loading="acting" @ok="submitHold">
      <a-form layout="vertical">
        <a-form-item label="暂扣来源" required>
          <a-select v-model:value="holdForm.source" :options="holdSourceOptions" />
        </a-form-item>
        <a-form-item label="原因代码" required>
          <a-input v-model:value="holdForm.reasonCode" placeholder="如 EQP_DOWN / QUALITY" />
        </a-form-item>
        <a-form-item label="原因说明">
          <a-textarea v-model:value="holdForm.reasonDetail" :rows="2" />
        </a-form-item>
        <a-form-item label="操作员" required>
          <a-input v-model:value="operator" placeholder="操作员工号" />
        </a-form-item>
      </a-form>
    </a-modal>
  </a-spin>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { message } from 'ant-design-vue'
import { getLotDetail, holdLot, releaseHoldLot, releaseLot, trackInLot, trackOutLot } from '../../api/lots'
import { pageMachines } from '../../api/modeling'
import { HOLD_SOURCE, LOT_EVENT, LOT_STATUS } from '../../constants'

const route = useRoute()
const router = useRouter()
const lotId = route.params.lotId

const loading = ref(false)
const acting = ref(false)
const lot = ref(null)
const history = ref([])
const operator = ref('OP001')

const trackInOpen = ref(false)
const trackInMachineId = ref()
const machineOptions = ref([])

const holdOpen = ref(false)
const holdForm = ref({ source: 'MANUAL', reasonCode: '', reasonDetail: '' })
const holdSourceOptions = Object.entries(HOLD_SOURCE).map(([value, label]) => ({ value, label }))

async function reload() {
  loading.value = true
  try {
    const data = await getLotDetail(lotId)
    lot.value = data.lot
    history.value = data.history || []
  } finally {
    loading.value = false
  }
}

function back() {
  router.push('/lots')
}

async function doRelease() {
  acting.value = true
  try {
    await releaseLot(lotId, operator.value)
    message.success('Release 投料成功')
    await reload()
  } finally {
    acting.value = false
  }
}

async function openTrackIn() {
  trackInOpen.value = true
  const page = await pageMachines(1, 200)
  machineOptions.value = (page.records || []).map((m) => ({
    value: m.id,
    label: `${m.machineCode} / ${m.machineName}（${MACHINE_STATUS[m.status]?.label || m.status}，容量 ${m.currentQty}/${m.maxQty}）`,
    disabled: !['RUN', 'IDLE'].includes(m.status)
  }))
}

async function submitTrackIn() {
  if (!trackInMachineId.value) return
  acting.value = true
  try {
    await trackInLot(lotId, trackInMachineId.value, operator.value)
    message.success('Track-In 成功')
    trackInOpen.value = false
    await reload()
  } finally {
    acting.value = false
  }
}

async function doTrackOut() {
  acting.value = true
  try {
    await trackOutLot(lotId, operator.value)
    message.success('Track-Out 成功')
    await reload()
  } finally {
    acting.value = false
  }
}

function openHold() {
  holdOpen.value = true
}

async function submitHold() {
  if (!holdForm.value.reasonCode) return
  acting.value = true
  try {
    await holdLot(lotId, { ...holdForm.value, operator: operator.value })
    message.success('Hold 成功')
    holdOpen.value = false
    await reload()
  } finally {
    acting.value = false
  }
}

async function doReleaseHold() {
  acting.value = true
  try {
    await releaseHoldLot(lotId, operator.value)
    message.success('Release-Hold 放行成功')
    await reload()
  } finally {
    acting.value = false
  }
}

onMounted(reload)
</script>

<style scoped>
.block {
  margin-bottom: 16px;
}
.actions {
  margin-top: 16px;
}
.mb {
  margin-bottom: 16px;
}
.h-event {
  margin: 0;
  font-weight: 600;
}
.h-meta {
  margin: 0;
  color: rgba(0, 0, 0, 0.45);
  font-size: 12px;
}
</style>
