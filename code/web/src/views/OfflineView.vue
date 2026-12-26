<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { Message } from '@arco-design/web-vue';
import AppIcon from '@/components/AppIcon.vue';
import * as offlineApi from '@/api/offline';
import * as userApi from '@/api/users';
import { ApiError } from '@/api/http';
import type { Id, OfflineLicense, OfflinePackage, OfflinePackageType } from '@/api/types';
import { formatBytes, formatDate, formatDateTime, truncateMiddle } from '@/utils/format';
import { useAppStore } from '@/stores/app';

/**
 * 离线包与许可：版式对齐 prototype 第 20 页。
 * 许可、导入与历史记录均来自 /offline 接口；接口未上线时展示错误码与空态，不伪造成功数据。
 */
const app = useAppStore();

const license = ref<OfflineLicense | null>(null);
const licenseLoading = ref(false);
const licenseError = ref('');
const licenseDetailOpen = ref(false);

const activationText = ref('');
const activationSignature = ref('');
const activating = ref(false);
const activationErrorCode = ref('');
const activationErrorText = ref('');

const packages = ref<OfflinePackage[]>([]);
const packageTotal = ref(0);
const packagePage = ref(1);
const packageSize = 10;
const packagesLoading = ref(false);
const packagesError = ref('');
const userNames = ref<Record<string, string>>({});

const packageTypeOptions: Array<{ value: OfflinePackageType; label: string }> = [
  { value: 'RULE', label: '规则包' },
  { value: 'VULN', label: '漏洞库' }
];
const importType = ref<OfflinePackageType>('RULE');
const fileInput = ref<HTMLInputElement | null>(null);
const selectedFile = ref<File | null>(null);
const importForm = reactive({ fileName: '', version: '', sha256: '', signature: '' });
const importProgress = ref(0);
const importRunning = ref(false);
const importStarted = ref(false);
const importResult = ref<'' | 'ok' | 'fail'>('');
const importErrorCode = ref('');
const importErrorText = ref('');

interface ImportStep {
  name: string;
  state: number;
  meta: string;
}

function baseSteps(): ImportStep[] {
  return [
    { name: 'SHA-256 文件完整性校验', state: 0, meta: '等待校验' },
    { name: '签名与签发者校验', state: 0, meta: '等待校验' },
    { name: '版本与许可兼容性检查', state: 0, meta: '等待校验' }
  ];
}

const importSteps = ref<ImportStep[]>(baseSteps());

interface LicenseStatusMeta {
  label: string;
  tagClass: string;
  sealTop: string;
  sealBottom: string;
  sealStyle: Record<string, string>;
}

const inactiveSealStyle: Record<string, string> = { borderColor: '#E5E6EB', color: '#86909C' };

const statusMeta = computed<LicenseStatusMeta>(() => {
  const status = license.value?.status;
  if (status === 'ACTIVE') {
    return { label: '生效', tagClass: 'tag--SUCCESS', sealTop: '许可', sealBottom: '有效', sealStyle: {} };
  }
  if (status === 'EXPIRED') {
    return { label: '已过期', tagClass: 'tag--WARN', sealTop: '许可', sealBottom: '过期', sealStyle: {} };
  }
  if (status === 'UNLICENSED') {
    return { label: '未激活', tagClass: 'tag--CLOSED', sealTop: '未', sealBottom: '激活', sealStyle: inactiveSealStyle };
  }
  return {
    label: licenseError.value ? '未获取' : '未知',
    tagClass: 'tag--CLOSED',
    sealTop: '状态',
    sealBottom: '未知',
    sealStyle: inactiveSealStyle
  };
});

const features = computed(() =>
  (license.value?.features ?? []).filter((item): item is string => typeof item === 'string' && item.trim().length > 0)
);

const showActivation = computed(() => license.value?.status === 'UNLICENSED');
const showDetail = computed(() => Boolean(license.value) && license.value?.status !== 'UNLICENSED');

const validityText = computed(() => {
  const start = formatDate(license.value?.notBefore);
  const end = formatDate(license.value?.notAfter);
  return start === '—' && end === '—' ? '—' : `${start} 至 ${end}`;
});

/** 由 notBefore / notAfter 计算许可总天数；接口缺字段时不渲染进度条，避免编造比例。 */
const licenseTotalDays = computed(() => {
  const startText = license.value?.notBefore;
  const endText = license.value?.notAfter;
  if (!startText || !endText) {
    return 0;
  }
  const start = new Date(startText.replace(' ', 'T'));
  const end = new Date(endText.replace(' ', 'T'));
  if (Number.isNaN(start.getTime()) || Number.isNaN(end.getTime())) {
    return 0;
  }
  return Math.max(0, Math.round((end.getTime() - start.getTime()) / 86400000));
});

const daysPercent = computed(() => {
  const total = licenseTotalDays.value;
  const remaining = license.value?.remainingDays;
  if (!total || remaining === undefined || remaining === null) {
    return 0;
  }
  return Math.max(0, Math.min(100, Math.round((remaining / total) * 100)));
});

const daysBarClass = computed(() => {
  const remaining = license.value?.remainingDays ?? 0;
  if (license.value?.status === 'EXPIRED' || remaining <= 0) {
    return 'progress__bar--danger';
  }
  return remaining <= 30 ? 'progress__bar--warn' : 'progress__bar--teal';
});

const packageTotalPages = computed(() => Math.max(1, Math.ceil(packageTotal.value / packageSize)));
const selectedFileSize = computed(() => (selectedFile.value ? formatBytes(selectedFile.value.size) : '—'));

let fileToken = 0;

function errorCodeOf(error: unknown): string {
  if (error instanceof ApiError) {
    return error.code;
  }
  if (typeof error === 'object' && error !== null) {
    const candidate = error as { code?: unknown; response?: { data?: { code?: unknown } } };
    const responseCode = candidate.response?.data?.code;
    if (typeof responseCode === 'string' && responseCode) {
      return responseCode;
    }
    if (typeof candidate.code === 'string' && candidate.code) {
      return candidate.code;
    }
  }
  return 'NETWORK';
}

function errorTextOf(error: unknown): string {
  if (error instanceof ApiError) {
    return error.message;
  }
  if (typeof error === 'object' && error !== null) {
    const candidate = error as { response?: { data?: { message?: unknown } } };
    const responseMessage = candidate.response?.data?.message;
    if (typeof responseMessage === 'string' && responseMessage) {
      return responseMessage;
    }
  }
  if (error instanceof Error && error.message) {
    return error.message;
  }
  return '请求失败';
}

function describeError(error: unknown): string {
  return `${errorTextOf(error)}（${errorCodeOf(error)}）`;
}

async function loadLicense(): Promise<void> {
  licenseLoading.value = true;
  licenseError.value = '';
  try {
    license.value = await offlineApi.getLicense();
  } catch (error) {
    license.value = null;
    licenseError.value = describeError(error);
  } finally {
    licenseLoading.value = false;
  }
}

async function loadPackages(): Promise<void> {
  packagesLoading.value = true;
  packagesError.value = '';
  try {
    const result = await offlineApi.listPackages({ page: packagePage.value, size: packageSize });
    packages.value = result.items ?? [];
    packageTotal.value = result.total ?? packages.value.length;
  } catch (error) {
    packages.value = [];
    packageTotal.value = 0;
    packagesError.value = describeError(error);
  } finally {
    packagesLoading.value = false;
  }
}

/** 后端 importedBy 为用户 ID 时映射为姓名；映射失败时保留原 ID，不伪造操作人。 */
async function loadUserNames(): Promise<void> {
  try {
    const result = await userApi.listUsers({ page: 1, size: 200 }, true);
    const mapping: Record<string, string> = {};
    for (const user of result.items ?? []) {
      mapping[String(user.id)] = user.displayName || user.username;
    }
    userNames.value = mapping;
  } catch {
    userNames.value = {};
  }
}

function importedByText(value?: Id): string {
  if (value === undefined || value === null || value === '') {
    return '—';
  }
  const key = String(value);
  return userNames.value[key] ?? key;
}

function goPage(next: number): void {
  packagePage.value = Math.min(Math.max(1, next), packageTotalPages.value);
  void loadPackages();
}

function packageTypeText(value?: string): string {
  const normalized = (value ?? '').toUpperCase();
  if (normalized === 'RULE') {
    return '规则包';
  }
  if (normalized === 'VULN') {
    return '漏洞库';
  }
  if (normalized === 'LICENSE') {
    return '许可文件';
  }
  return value || '—';
}

function statusText(value?: string): string {
  const normalized = (value ?? '').trim().toUpperCase();
  if (normalized === 'ACTIVE') {
    return '生效';
  }
  if (normalized === 'SUPERSEDED') {
    return '已替换';
  }
  if (['SUCCESS', 'IMPORTED', 'OK', 'PASS', '成功', '已导入'].includes(normalized)) {
    return '成功';
  }
  if (['FAILED', 'ERROR', 'REJECTED', 'INVALID', '失败'].includes(normalized)) {
    return '失败';
  }
  return value || '—';
}

function statusTagClass(value?: string): string {
  const text = statusText(value);
  if (text === '成功' || text === '生效') {
    return 'tag--SUCCESS';
  }
  if (text === '失败') {
    return 'tag--FAILED';
  }
  return 'tag--CLOSED';
}

function sha256Text(value?: string): string {
  return value ? truncateMiddle(value, 16, 10) : '—';
}

function copyFingerprint(): void {
  const text = license.value?.fingerprint;
  if (!text) {
    Message.info('接口未返回部署指纹');
    return;
  }
  if (!navigator.clipboard?.writeText) {
    Message.error('当前浏览器不支持剪贴板');
    return;
  }
  navigator.clipboard
    .writeText(text)
    .then(() => Message.success('部署指纹已复制'))
    .catch(() => Message.error('浏览器未授予剪贴板权限'));
}

function extractSignature(text: string): string {
  const pem = /-----BEGIN [^-]*SIGNATURE-----([\s\S]*?)-----END [^-]*SIGNATURE-----/.exec(text);
  if (pem?.[1]) {
    return pem[1].replace(/\s+/g, '');
  }
  const inline = /(?:^|\n)\s*(?:signature|sig)\s*[:=]\s*([^\r\n]+)/i.exec(text);
  return inline?.[1]?.trim() ?? '';
}

async function submitActivation(): Promise<void> {
  if (activating.value) {
    return;
  }
  const licenseText = activationText.value.trim();
  if (!licenseText) {
    Message.error('请粘贴许可文件内容');
    return;
  }
  const signature = activationSignature.value.trim() || extractSignature(licenseText);
  if (!signature) {
    Message.error('请填写许可签名（或许可文件内嵌签名）');
    return;
  }
  activating.value = true;
  activationErrorCode.value = '';
  activationErrorText.value = '';
  try {
    await offlineApi.activateLicense({ licenseText, signature });
    Message.success('许可已激活');
    activationText.value = '';
    activationSignature.value = '';
    await loadLicense();
  } catch (error) {
    activationErrorCode.value = errorCodeOf(error);
    activationErrorText.value = errorTextOf(error);
    Message.error(`许可导入失败（${activationErrorCode.value}）`);
  } finally {
    activating.value = false;
  }
}

async function sha256Hex(file: File): Promise<string> {
  const subtle = window.crypto?.subtle;
  if (!subtle) {
    throw new Error('浏览器不支持本地摘要计算');
  }
  const digest = await subtle.digest('SHA-256', await file.arrayBuffer());
  return Array.from(new Uint8Array(digest))
    .map((byte) => byte.toString(16).padStart(2, '0'))
    .join('');
}

/** 内网 HTTP 部署时 Web Crypto 可能不可用；此时返回 null，由服务端完成摘要校验。 */
async function trySha256Hex(file: File): Promise<string | null> {
  try {
    return await sha256Hex(file);
  } catch {
    return null;
  }
}

function inferVersion(fileName: string): string {
  const match = /(\d{4})[._-](\d{1,2})/.exec(fileName);
  if (!match?.[1] || !match[2]) {
    return '';
  }
  return `${match[1]}.${match[2].padStart(2, '0')}`;
}

function resetImportResult(): void {
  importProgress.value = 0;
  importStarted.value = false;
  importResult.value = '';
  importErrorCode.value = '';
  importErrorText.value = '';
  importSteps.value = baseSteps();
}

function clearFile(): void {
  fileToken += 1;
  selectedFile.value = null;
  importForm.fileName = '';
  importForm.version = '';
  importForm.sha256 = '';
  importForm.signature = '';
  resetImportResult();
  if (fileInput.value) {
    fileInput.value.value = '';
  }
}

function switchType(type: OfflinePackageType): void {
  if (importRunning.value || importType.value === type) {
    return;
  }
  importType.value = type;
  clearFile();
}

function pickFile(): void {
  if (!importRunning.value) {
    fileInput.value?.click();
  }
}

async function applyFile(file: File): Promise<void> {
  if (importRunning.value) {
    return;
  }
  if (file.size === 0) {
    Message.error('文件为空，请重新选择');
    return;
  }
  if (file.size > 2 * 1024 * 1024 * 1024) {
    Message.error('单个离线包不超过 2 GB');
    return;
  }
  selectedFile.value = file;
  importForm.fileName = file.name;
  importForm.version = inferVersion(file.name);
  importForm.sha256 = '';
  importForm.signature = '';
  resetImportResult();
  const token = ++fileToken;
  const digest = await trySha256Hex(file);
  if (token !== fileToken || selectedFile.value !== file) {
    return;
  }
  if (digest) {
    importForm.sha256 = digest;
  } else {
    Message.warning('当前浏览器无法本地计算摘要，请手动填写 SHA-256');
  }
}

function onFileChange(event: Event): void {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0];
  input.value = '';
  if (file) {
    void applyFile(file);
  }
}

function onDragOver(event: DragEvent): void {
  event.preventDefault();
}

function onDrop(event: DragEvent): void {
  event.preventDefault();
  const file = event.dataTransfer?.files?.[0];
  if (file) {
    void applyFile(file);
  }
}

function fileToBase64(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => {
      const result = typeof reader.result === 'string' ? reader.result : '';
      const comma = result.indexOf(',');
      resolve(comma >= 0 ? result.slice(comma + 1) : result);
    };
    reader.onerror = () => reject(reader.error ?? new Error('读取文件失败'));
    reader.readAsDataURL(file);
  });
}

function importFailedStepIndex(code: string): number {
  const lower = code.toLowerCase();
  return lower.includes('version') || lower.includes('compat') ? 2 : 1;
}

async function submitImport(): Promise<void> {
  if (importRunning.value) {
    return;
  }
  const file = selectedFile.value;
  if (!file) {
    Message.error('请选择离线包文件');
    return;
  }
  const version = importForm.version.trim();
  const sha256 = importForm.sha256.trim().toLowerCase();
  const signature = importForm.signature.trim();
  if (!version) {
    Message.error('请填写离线包版本');
    return;
  }
  if (!/^[a-f0-9]{64}$/.test(sha256)) {
    Message.error('SHA-256 需为 64 位十六进制字符串');
    return;
  }
  if (!signature) {
    Message.error('请填写离线包签名');
    return;
  }

  importStarted.value = true;
  importRunning.value = true;
  importResult.value = '';
  importErrorCode.value = '';
  importErrorText.value = '';
  importProgress.value = 8;
  importSteps.value = baseSteps();

  const summaryStep = importSteps.value[0];
  if (summaryStep) {
    summaryStep.state = 2;
    summaryStep.meta = '计算中…';
  }

  try {
    const digest = await trySha256Hex(file);
    if (digest && digest !== sha256) {
      if (summaryStep) {
        summaryStep.state = -1;
        summaryStep.meta = '摘要不一致';
      }
      importResult.value = 'fail';
      importProgress.value = 33;
      importErrorCode.value = 'CLIENT-SHA256-MISMATCH';
      importErrorText.value = '本地计算的 SHA-256 与填写值不一致，请核对文件或摘要后再试。';
      Message.error('导入失败（CLIENT-SHA256-MISMATCH）');
      return;
    }
    if (summaryStep) {
      summaryStep.state = 1;
      summaryStep.meta = digest ? 'sha256 一致' : '交由服务端校验';
    }
    importProgress.value = 45;

    const signatureStep = importSteps.value[1];
    if (signatureStep) {
      signatureStep.state = 2;
      signatureStep.meta = '服务端校验中…';
    }
    const contentBase64 = await fileToBase64(file);
    await offlineApi.importPackage({
      packageType: importType.value,
      fileName: importForm.fileName || file.name,
      version,
      contentBase64,
      sha256,
      signature
    });
    if (signatureStep) {
      signatureStep.state = 1;
      signatureStep.meta = '签名通过';
    }
    const versionStep = importSteps.value[2];
    if (versionStep) {
      versionStep.state = 1;
      versionStep.meta = '版本兼容';
    }
    importProgress.value = 100;
    importResult.value = 'ok';
    Message.success(`离线包导入成功：${importForm.fileName || file.name}`);
    packagePage.value = 1;
    await loadPackages();
  } catch (error) {
    const code = errorCodeOf(error);
    const failedAt = importFailedStepIndex(code);
    importSteps.value.forEach((step, index) => {
      if (index === failedAt) {
        step.state = -1;
        step.meta = `失败 ${code}`;
      } else if (index > failedAt) {
        step.state = 0;
        step.meta = '未执行';
      } else if (step.state === 2) {
        step.state = 0;
        step.meta = '未确认';
      }
    });
    importResult.value = 'fail';
    importProgress.value = failedAt === 2 ? 80 : 60;
    importErrorCode.value = code;
    importErrorText.value = errorTextOf(error);
    Message.error(`导入失败（${code}）`);
  } finally {
    importRunning.value = false;
  }
}

onMounted(() => {
  void loadLicense();
  void loadPackages();
  void loadUserNames();
});
</script>

<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h1>离线包与许可</h1>
        <div class="page-head__desc">
        离线能力：许可绑定部署指纹，规则与漏洞库通过签名离线包导入，适合隔离环境
        </div>
      </div>
      <div class="page-head__actions">
        <span v-if="app.deployMode === 'online'" class="tag tag--WARN">当前为在线版，导入通道已停用</span>
        <span v-else class="tag tag--soft">deploy.mode = offline</span>
      </div>
    </div>

    <div class="license-grid">
      <section class="card">
        <div class="card__head">
          <div class="card__title">许可信息</div>
          <div class="row" style="gap: 8px">
            <span class="tag" :class="statusMeta.tagClass">{{ statusMeta.label }}</span>
            <button v-if="showDetail" class="btn btn--sm" type="button" @click="licenseDetailOpen = true">查看详情</button>
          </div>
        </div>
        <div class="card__body">
          <div v-if="licenseLoading" class="small muted is-pulsing">许可信息加载中…</div>
          <div v-else-if="licenseError" class="notice notice--danger">
            <AppIcon name="alert" :size="14" />
            <span style="flex: 1">许可信息加载失败：{{ licenseError }}</span>
            <button class="btn btn--sm" type="button" @click="loadLicense">重试</button>
          </div>
          <template v-else-if="license">
            <div class="row" style="gap: 18px; align-items: flex-start">
              <div class="license-seal" :style="statusMeta.sealStyle">{{ statusMeta.sealTop }}<br />{{ statusMeta.sealBottom }}</div>
              <div style="flex: 1; min-width: 0">
                <div style="font-size: 16px; font-weight: 600">{{ license.subject || '接口未返回授权对象' }}</div>
                <div class="small muted mt-8">
                  仓库上限 {{ license.repoLimit ?? '—' }}{{ license.repoLimit == null ? '' : ' 个' }}
                  <template v-if="license.activatedAt"> · 激活于 {{ formatDateTime(license.activatedAt) }}</template>
                </div>
                <div class="mt-12">
                  <div class="row row--between small">
                    <span class="muted">有效期 {{ validityText }}</span>
                    <span>剩余 <b class="num">{{ license.remainingDays ?? '—' }}</b> 天</span>
                  </div>
                  <div v-if="licenseTotalDays > 0" class="progress mt-8">
                    <div class="progress__bar" :class="daysBarClass" :style="{ width: `${daysPercent}%` }" />
                  </div>
                </div>
              </div>
            </div>
            <div class="row row--wrap mt-16" style="gap: 8px">
              <span v-for="feature in features" :key="feature" class="tag tag--soft">{{ feature }}</span>
              <span v-if="!features.length" class="small muted">接口未返回功能项</span>
            </div>
            <div class="mt-16">
              <div class="small muted mb-8">部署指纹（由机器码派生，许可绑定）</div>
              <div class="row">
                <code class="fingerprint" style="flex: 1">{{ license.fingerprint || '接口未返回部署指纹' }}</code>
                <button class="btn btn--sm" type="button" :disabled="!license.fingerprint" @click="copyFingerprint">
                  <AppIcon name="copy" :size="12" />
                  复制
                </button>
              </div>
            </div>
            <div v-if="license.status === 'EXPIRED'" class="notice notice--warn mt-16">
              <AppIcon name="alert" :size="14" />
              <span>许可已过期，扫描执行与离线包导入可能被拒绝；请联系厂商获取新许可后重新导入。</span>
            </div>
            <div v-if="showActivation" class="mt-16" style="border-top: 1px dashed var(--line-2); padding-top: 16px">
              <div class="small muted mb-8">粘贴许可文件内容，导入后绑定当前部署指纹</div>
              <textarea
                v-model="activationText"
                class="textarea"
                style="width: 100%; min-height: 96px"
                placeholder="-----BEGIN LICENSE-----&#10;...&#10;-----END LICENSE-----"
                :disabled="activating"
              ></textarea>
              <div class="row mt-8" style="gap: 8px; align-items: flex-start">
                <input
                  v-model="activationSignature"
                  class="input"
                  style="flex: 1"
                  placeholder="签名（Base64）；许可文件内嵌签名时可留空"
                  :disabled="activating"
                />
                <button class="btn btn--primary" type="button" :disabled="activating" @click="submitActivation">
                  <AppIcon name="upload" :size="13" />
                  {{ activating ? '导入中…' : '导入' }}
                </button>
              </div>
              <div v-if="activationErrorCode" class="notice notice--danger mt-12">
                <AppIcon name="alert" :size="14" />
                <span>许可导入失败：{{ activationErrorText }}（{{ activationErrorCode }}）</span>
              </div>
              <div class="small muted mt-8">许可文件与签名由厂商离线签发；导入失败时展示后端返回的错误码。</div>
            </div>
          </template>
        </div>
      </section>

      <section class="card">
        <div class="card__head">
          <div class="card__title">离线包导入</div>
          <span class="small muted">SHA-256 → 签名 → 版本兼容</span>
        </div>
        <div class="card__body">
          <div class="row mb-12" style="gap: 6px">
            <button
              v-for="option in packageTypeOptions"
              :key="option.value"
              class="btn btn--sm"
              :class="{ 'btn--primary': importType === option.value }"
              type="button"
              :disabled="importRunning"
              @click="switchType(option.value)"
            >
              {{ option.label }}
            </button>
            <span class="small muted" style="margin-left: auto">签名算法 SHA256withRSA</span>
          </div>

          <input ref="fileInput" type="file" accept=".csrule,.csvuln" style="display: none" @change="onFileChange" />

          <div
            v-if="!selectedFile"
            class="dropzone"
            role="button"
            tabindex="0"
            @click="pickFile"
            @keydown.enter="pickFile"
            @dragover="onDragOver"
            @drop="onDrop"
          >
            <svg width="40" height="40" viewBox="0 0 40 40" fill="none" style="margin: 0 auto 8px">
              <path d="M20 6v18M13 15l7-7 7 7" stroke="#165DFF" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" />
              <path d="M6 26v5a3 3 0 0 0 3 3h22a3 3 0 0 0 3-3v-5" stroke="#165DFF" stroke-width="2" stroke-linecap="round" />
            </svg>
            <div style="font-size: 13px; color: #1d2129">
              拖拽离线包到此，或 <span style="color: #165dff">选择文件</span>
            </div>
            <div class="small muted mt-8">支持 .csrule（规则包）/ .csvuln（漏洞库），单文件不超过 2 GB；导入前校验 SHA-256、签名与版本兼容</div>
          </div>

          <div v-else>
            <div class="row row--between mb-12" style="gap: 8px">
              <div style="min-width: 0">
                <div style="font-size: 13px" class="cell-mono" :title="importForm.fileName">{{ importForm.fileName }}</div>
                <div class="small muted">{{ selectedFileSize }} · {{ packageTypeText(importType) }}</div>
              </div>
              <button class="btn btn--sm" type="button" :disabled="importRunning" @click="clearFile">重新选择</button>
            </div>

            <div class="form-grid">
              <div class="field">
                <label>版本<span class="req">*</span></label>
                <input v-model="importForm.version" class="input" placeholder="如 2026.12" :disabled="importRunning" />
              </div>
              <div class="field">
                <label>SHA-256<span class="req">*</span></label>
                <input v-model="importForm.sha256" class="input" placeholder="64 位十六进制" :disabled="importRunning" />
              </div>
              <div class="field span-2">
                <label>签名<span class="req">*</span></label>
                <input
                  v-model="importForm.signature"
                  class="input"
                  placeholder="离线包签名（Base64）；演示环境不具备签名工具"
                  :disabled="importRunning"
                />
              </div>
            </div>
            <div class="small muted mt-8">SHA-256 默认按所选文件自动计算，可手动覆盖；签名由厂商离线签发。</div>

            <div class="row mt-12" style="gap: 8px">
              <button class="btn btn--primary" type="button" :disabled="importRunning" @click="submitImport">
                <AppIcon name="upload" :size="13" />
                {{ importRunning ? '校验中…' : importResult === 'fail' ? '重新导入' : '开始导入' }}
              </button>
              <span v-if="importRunning" class="small muted is-pulsing">正在执行三步校验…</span>
            </div>

            <template v-if="importStarted">
              <div class="progress mt-16 mb-12">
                <div
                  class="progress__bar"
                  :style="{
                    width: `${importProgress}%`,
                    background: importResult === 'fail' ? '#F53F3F' : importResult === 'ok' ? '#00B42A' : '#165DFF'
                  }"
                />
              </div>
              <div class="check-list">
                <div
                  v-for="step in importSteps"
                  :key="step.name"
                  class="check-item"
                  :class="{ 'is-done': step.state === 1, 'is-fail': step.state === -1 }"
                >
                  <span class="check-item__ico">{{ step.state === 1 ? '✓' : step.state === -1 ? '✕' : '·' }}</span>
                  <span>{{ step.name }}</span>
                  <span class="check-item__meta">{{ step.meta }}</span>
                </div>
              </div>
              <div v-if="importResult === 'ok'" class="notice notice--success mt-12">
                <AppIcon name="check" :size="14" />
                <span>导入成功：{{ importForm.fileName }} 已生效，历史导入记录已刷新。</span>
              </div>
              <div v-if="importResult === 'fail'" class="notice notice--danger mt-12">
                <AppIcon name="alert" :size="14" />
                <span>导入失败：{{ importErrorText }}<b v-if="importErrorCode">（{{ importErrorCode }}）</b></span>
              </div>
            </template>
          </div>
        </div>
      </section>
    </div>

    <div v-if="packagesError" class="notice notice--danger mt-16">
      <AppIcon name="alert" :size="14" />
      <span style="flex: 1">历史导入记录加载失败：{{ packagesError }}</span>
      <button class="btn btn--sm" type="button" @click="loadPackages">重试</button>
    </div>

    <div class="table-card mt-16">
      <div class="table-toolbar">
        <div class="table-toolbar__meta">历史导入记录 · 共 <b>{{ packageTotal }}</b> 条</div>
        <span class="small muted">失败记录保留 180 天 · 数据来自 /offline/packages</span>
      </div>
      <div class="table-wrap">
        <table class="table">
          <thead>
            <tr>
              <th style="width: 150px">记录编号</th>
              <th style="width: 22%">文件</th>
              <th style="width: 74px">类型</th>
              <th style="width: 86px">版本</th>
              <th style="width: 78px">大小</th>
              <th style="width: 150px">SHA-256</th>
              <th style="width: 66px">结果</th>
              <th style="width: 132px">导入时间</th>
              <th style="width: 84px">操作人</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in packages" :key="String(item.id)">
              <td class="cell-mono">{{ item.packageNo || '—' }}</td>
              <td><span class="cell-strong">{{ item.fileName || '—' }}</span></td>
              <td>{{ packageTypeText(item.packageType) }}</td>
              <td class="cell-mono">{{ item.version || '—' }}</td>
              <td class="cell-num">{{ formatBytes(item.size) }}</td>
              <td class="cell-mono" :title="item.sha256 || ''">{{ sha256Text(item.sha256) }}</td>
              <td>
                <span class="tag" :class="statusTagClass(item.status)">{{ statusText(item.status) }}</span>
              </td>
              <td class="cell-num">{{ formatDateTime(item.importedAt) }}</td>
              <td>{{ importedByText(item.importedBy) }}</td>
            </tr>
            <tr v-if="packagesLoading && !packages.length">
              <td colspan="9" style="text-align: center; padding: 32px 0; color: var(--text-2)">加载中…</td>
            </tr>
            <tr v-else-if="!packages.length">
              <td colspan="9" style="text-align: center; padding: 32px 0; color: var(--text-2)">
                {{ packagesError ? '离线包接口暂不可用，请稍后重试' : '暂无离线包导入记录' }}
              </td>
            </tr>
          </tbody>
        </table>
      </div>
      <div class="pagination">
        <span>共 {{ packageTotal }} 条 · 每页 {{ packageSize }} 条</span>
        <div class="pager">
          <button class="pager__btn" type="button" :disabled="packagePage <= 1" @click="goPage(packagePage - 1)">上一页</button>
          <span class="pager__btn is-active">{{ packagePage }}</span>
          <button class="pager__btn" type="button" :disabled="packagePage >= packageTotalPages" @click="goPage(packagePage + 1)">
            下一页
          </button>
        </div>
      </div>
    </div>

        <div class="small muted mt-16" style="text-align: center">离线部署能力；当前为本地演示环境</div>

    <a-modal v-model:visible="licenseDetailOpen" title="许可详情" :width="540" :footer="false">
      <div v-if="license" class="stack" style="gap: 16px">
        <dl class="kv">
          <dt>许可状态</dt>
          <dd><span class="tag" :class="statusMeta.tagClass">{{ statusMeta.label }}</span></dd>
          <dt>授权对象</dt>
          <dd>{{ license.subject || '—' }}</dd>
          <dt>仓库上限</dt>
          <dd>{{ license.repoLimit == null ? '—' : `${license.repoLimit} 个` }}</dd>
          <dt>有效期</dt>
          <dd>{{ validityText }}</dd>
          <dt>剩余天数</dt>
          <dd>{{ license.remainingDays ?? '—' }} 天</dd>
          <dt>部署指纹</dt>
          <dd class="cell-mono" style="word-break: break-all">{{ license.fingerprint || '—' }}</dd>
          <dt>激活时间</dt>
          <dd>{{ formatDateTime(license.activatedAt) }}</dd>
        </dl>
        <div>
          <div class="small muted mb-8">功能项</div>
          <div class="row row--wrap" style="gap: 8px">
            <span v-for="feature in features" :key="feature" class="tag tag--soft">{{ feature }}</span>
            <span v-if="!features.length" class="small muted">接口未返回功能项</span>
          </div>
        </div>
      </div>
    </a-modal>
  </div>
</template>
