<script setup lang="ts">
import { computed } from 'vue';
import {
  auditActionLabel,
  exclusionScopeLabel,
  exclusionStatusLabel,
  gateLabel,
  issueStatusLabel,
  languageLabel,
  reportFormatLabel,
  reportTypeLabel,
  roleLabel,
  runStatusLabel,
  severityLabel
} from '@/utils/enums';

type TagKind = 'severity' | 'issue' | 'run' | 'gate' | 'role' | 'exclusion' | 'scope' | 'language' | 'reportType' | 'format' | 'audit' | 'plain';

const props = withDefaults(
  defineProps<{
    kind?: TagKind;
    value?: string;
    label?: string;
    size?: 'sm' | 'md';
    dot?: boolean;
  }>(),
  { kind: 'plain', value: '', size: 'md', dot: false }
);

const text = computed(() => {
  if (props.label) {
    return props.label;
  }
  const value = props.value;
  switch (props.kind) {
    case 'severity':
      return severityLabel(value);
    case 'issue':
      return issueStatusLabel(value);
    case 'run':
      return runStatusLabel(value);
    case 'gate':
      return gateLabel(value);
    case 'role':
      return roleLabel(value);
    case 'exclusion':
      return exclusionStatusLabel(value);
    case 'scope':
      return exclusionScopeLabel(value);
    case 'language':
      return languageLabel(value);
    case 'reportType':
      return reportTypeLabel(value);
    case 'format':
      return reportFormatLabel(value);
    case 'audit':
      return auditActionLabel(value);
    default:
      return value || '—';
  }
});

const cls = computed(() => {
  const base = ['cs-tag', `cs-tag--${props.size}`];
  if (props.kind === 'severity') {
    base.push(`cs-tag--sev-${props.value || 'INFO'}`);
  } else if (props.kind === 'plain') {
    base.push('cs-tag--outline');
  } else {
    base.push(`cs-tag--${props.value || 'unknown'}`);
  }
  return base;
});
</script>

<template>
  <span :class="cls">
    <i v-if="dot || kind === 'severity'" class="cs-tag__dot" />
    {{ text }}
  </span>
</template>
