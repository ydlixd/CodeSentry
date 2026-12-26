<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { Message } from '@arco-design/web-vue';
import AppIcon from '@/components/AppIcon.vue';
import * as reportApi from '@/api/reports';
import type { Report, ReportFormat } from '@/api/types';

/** 报表预览：直接渲染后端 /reports/{id}/model，保证"预览所见 = 下载所得"。 */
interface ModelKeyValue {
  label: string;
  value: string;
}

interface ModelSection {
  title: string;
  level: number;
  paragraphs?: string[];
  headers?: string[];
  rows?: string[][];
  note?: string;
}

interface ModelTocEntry {
  level: number;
  title: string;
}

interface ReportDocModel {
  reportNo?: string;
  title?: string;
  subtitle?: string;
  version?: string;
  reviewDate?: string;
  classification?: string;
  projectName?: string;
  generatedBy?: string;
  generatedAt?: string;
  docInfo?: ModelKeyValue[];
  revisions?: string[][];
  basicInfo?: ModelKeyValue[];
  toc?: ModelTocEntry[];
  sections?: ModelSection[];
}

const route = useRoute();
const router = useRouter();
const reportId = computed(() => String(route.params.id ?? ''));

const loading = ref(true);
const downloading = ref('');
const report = ref<Report | null>(null);
const model = ref<ReportDocModel | null>(null);

const sections = computed(() => model.value?.sections ?? []);

async function load(): Promise<void> {
  loading.value = true;
  try {
    report.value = await reportApi.getReport(reportId.value);
    model.value = await reportApi.getReportModel(reportId.value);
  } catch {
    Message.error('报表不存在或已过期');
    await router.replace('/reports');
  } finally {
    loading.value = false;
  }
}

async function download(format: ReportFormat): Promise<void> {
  downloading.value = format;
  try {
    const fileName = await reportApi.downloadReport(reportId.value, format);
    if (fileName) {
      Message.success(`已开始下载 ${fileName}`);
    }
  } finally {
    downloading.value = '';
  }
}

function printPage(): void {
  window.print();
}

onMounted(load);
</script>

<template>
  <div class="page">
    <div class="page-head no-print">
      <div>
        <h1>报表预览</h1>
        <div class="page-head__desc">
          预览内容与 PDF / Word / Excel 下载件同源生成，版式对齐标准代码走查报告
        </div>
      </div>
      <div class="page-head__actions">
        <button class="btn btn--sm" type="button" @click="router.push('/reports')">
          <AppIcon name="arrow-left" :size="13" /> 返回报表列表
        </button>
        <button class="btn btn--sm" type="button" @click="printPage">打印</button>
        <button class="btn btn--sm" type="button" :disabled="downloading === 'PDF'" @click="download('PDF')">
          下载 PDF
        </button>
        <button class="btn btn--sm" type="button" :disabled="downloading === 'WORD'" @click="download('WORD')">
          下载 Word
        </button>
        <button class="btn btn--sm" type="button" :disabled="downloading === 'EXCEL'" @click="download('EXCEL')">
          下载 Excel
        </button>
      </div>
    </div>

    <div v-if="loading" class="card"><div class="card__body">加载中…</div></div>
    <div v-else-if="!model" class="card"><div class="card__body">未获取到报表内容</div></div>

    <article v-else class="doc">
      <!-- 封面 -->
      <header class="doc__cover">
        <h1 class="doc__title">{{ model.title }}</h1>
        <p class="doc__subtitle">{{ model.subtitle }}</p>
        <div class="doc__badge">代码走查报告</div>
        <p class="doc__meta">{{ model.reportNo }} ｜ {{ model.version }}</p>
        <p class="doc__meta">密级：{{ model.classification }}</p>
      </header>

      <!-- 文档信息 -->
      <section class="doc__block">
        <h2 class="doc__h1">文档信息</h2>
        <table class="doc__kv">
          <tbody>
            <tr v-for="item in model.docInfo || []" :key="item.label">
              <th>{{ item.label }}</th>
              <td>{{ item.value }}</td>
            </tr>
          </tbody>
        </table>
      </section>

      <!-- 修订记录 -->
      <section v-if="model.revisions && model.revisions.length > 1" class="doc__block">
        <h2 class="doc__h1">修订记录</h2>
        <table class="doc__table">
          <thead>
            <tr><th v-for="(head, i) in model.revisions[0]" :key="i">{{ head }}</th></tr>
          </thead>
          <tbody>
            <tr v-for="(row, ri) in model.revisions.slice(1)" :key="ri">
              <td v-for="(cell, ci) in row" :key="ci">{{ cell }}</td>
            </tr>
          </tbody>
        </table>
      </section>

      <!-- 审查基本信息 -->
      <section v-if="model.basicInfo && model.basicInfo.length" class="doc__block">
        <h2 class="doc__h1">审查基本信息</h2>
        <table class="doc__kv">
          <tbody>
            <tr v-for="item in model.basicInfo" :key="item.label">
              <th>{{ item.label }}</th>
              <td>{{ item.value }}</td>
            </tr>
          </tbody>
        </table>
      </section>

      <!-- 目录 -->
      <section v-if="model.toc && model.toc.length" class="doc__block doc__toc">
        <h2 class="doc__h1">目　录</h2>
        <ol>
          <li v-for="(entry, index) in model.toc" :key="index" :class="{ 'is-sub': entry.level === 2 }">
            {{ entry.title }}
          </li>
        </ol>
      </section>

      <!-- 正文 -->
      <section v-for="(section, si) in sections" :key="si" class="doc__block">
        <h2 v-if="section.level === 1" class="doc__h1">{{ section.title }}</h2>
        <h3 v-else class="doc__h2">{{ section.title }}</h3>
        <p v-for="(text, ti) in section.paragraphs || []" :key="ti" class="doc__p">{{ text }}</p>
        <table v-if="section.headers && section.headers.length" class="doc__table">
          <thead>
            <tr><th v-for="(head, hi) in section.headers" :key="hi">{{ head }}</th></tr>
          </thead>
          <tbody>
            <tr v-for="(row, ri) in section.rows || []" :key="ri">
              <td v-for="(cell, ci) in row" :key="ci">{{ cell }}</td>
            </tr>
          </tbody>
        </table>
        <p v-if="section.note" class="doc__note">注：{{ section.note }}</p>
      </section>

      <footer class="doc__footer">
        本报告仅用于内部代码质量评估，请勿外传
      </footer>
    </article>
  </div>
</template>

<style scoped>
.doc {
  background: #fff;
  border: 1px solid var(--line-2, #e5e6eb);
  border-radius: 8px;
  padding: 36px 48px 28px;
  max-width: 1000px;
  margin: 0 auto;
  color: #1f2937;
}

.doc__cover {
  text-align: center;
  padding: 48px 0 32px;
  border-bottom: 2px solid #165dff;
  margin-bottom: 24px;
}

.doc__title {
  font-size: 26px;
  font-weight: 700;
  margin: 0 0 10px;
}

.doc__subtitle {
  color: #4e5969;
  font-size: 12.5px;
  margin: 0 0 26px;
}

.doc__badge {
  display: inline-block;
  font-size: 20px;
  font-weight: 700;
  color: #165dff;
  letter-spacing: 2px;
  margin-bottom: 24px;
}

.doc__meta {
  color: #86909c;
  font-size: 12px;
  margin: 4px 0;
}

.doc__block {
  margin-bottom: 22px;
}

.doc__h1 {
  font-size: 16px;
  font-weight: 700;
  margin: 22px 0 10px;
  padding-left: 10px;
  border-left: 4px solid #165dff;
}

.doc__h2 {
  font-size: 13.5px;
  font-weight: 700;
  margin: 16px 0 8px;
  color: #1f2937;
}

.doc__p {
  font-size: 12.5px;
  line-height: 1.85;
  margin: 6px 0;
  color: #374151;
}

.doc__kv,
.doc__table {
  width: 100%;
  border-collapse: collapse;
  font-size: 12px;
  margin: 8px 0;
}

.doc__kv th,
.doc__kv td,
.doc__table th,
.doc__table td {
  border: 1px solid #e5e6eb;
  padding: 7px 9px;
  text-align: left;
  vertical-align: top;
  line-height: 1.6;
}

.doc__kv th {
  width: 140px;
  background: #f7f8fa;
  font-weight: 600;
}

.doc__table th {
  background: #edf2ff;
  font-weight: 600;
  text-align: center;
}

.doc__table tbody tr:nth-child(even) {
  background: #fcfcfd;
}

.doc__note {
  font-size: 11px;
  color: #86909c;
  margin: 6px 0 0;
}

.doc__toc ol {
  margin: 0;
  padding-left: 20px;
  font-size: 12.5px;
  line-height: 2;
}

.doc__toc li.is-sub {
  list-style: none;
  margin-left: 16px;
  color: #4e5969;
}

.doc__footer {
  margin-top: 32px;
  padding-top: 12px;
  border-top: 1px dashed #e5e6eb;
  text-align: center;
  font-size: 11px;
  color: #86909c;
}

@media print {
  .no-print {
    display: none !important;
  }

  .doc {
    border: 0;
    padding: 0;
    max-width: none;
  }
}
</style>
