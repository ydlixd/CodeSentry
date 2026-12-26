<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { Message } from '@arco-design/web-vue';
import { useAuthStore } from '@/stores/auth';
import { useAppStore } from '@/stores/app';

/** 登录页：视觉与原型 prototype/index.html + styles.css 的 .login 区块逐像素对齐。 */
const router = useRouter();
const route = useRoute();
const auth = useAuthStore();
const app = useAppStore();

const REMEMBER_KEY = 'codesentry.remember.username';
const CAPTCHA_CHARS = 'ABCDEFGHJKLMNPQRSTUVWXY3456789';

const username = ref('');
const password = ref('');
const rememberMe = ref(true);
const captchaCode = ref('');
const captchaInput = ref('');
const loginError = ref('');

const redirect = (() => {
  const value = route.query.redirect;
  return typeof value === 'string' && value.startsWith('/') ? value : '/dashboard';
})();

const deployFoot = computed(() => (app.deployMode === 'offline' ? '本地部署' : '在线部署'));

onMounted(() => {
  refreshCaptcha();
  const remembered = window.localStorage.getItem(REMEMBER_KEY);
  if (remembered) {
    username.value = remembered;
  }
});

function refreshCaptcha(): void {
  let code = '';
  for (let i = 0; i < 4; i += 1) {
    code += CAPTCHA_CHARS.charAt(Math.floor(Math.random() * CAPTCHA_CHARS.length));
  }
  captchaCode.value = code;
  captchaInput.value = code;
}

async function submit(): Promise<void> {
  loginError.value = '';
  if (!username.value.trim()) {
    loginError.value = '请输入账号';
    return;
  }
  if (!password.value) {
    loginError.value = '请输入口令';
    return;
  }
  if (!captchaInput.value.trim()) {
    loginError.value = '请输入验证码';
    return;
  }
  if (captchaInput.value.trim().toUpperCase() !== captchaCode.value) {
    loginError.value = '验证码不正确，已刷新验证码';
    refreshCaptcha();
    return;
  }
  try {
    const user = await auth.login({
      username: username.value.trim(),
      password: password.value,
      rememberMe: rememberMe.value
    });
    if (rememberMe.value) {
      window.localStorage.setItem(REMEMBER_KEY, username.value.trim());
    } else {
      window.localStorage.removeItem(REMEMBER_KEY);
    }
    Message.success(`欢迎回来，${user.displayName || user.username}`);
    await router.replace(redirect);
  } catch (error) {
    loginError.value = error instanceof Error ? error.message : '登录失败，请检查账号与口令';
    refreshCaptcha();
  }
}
</script>

<template>
  <div class="login">
    <section class="login__brand">
      <div class="login__grid" />
      <div class="login__glow" />
      <div class="login__shield" aria-hidden="true">
        <svg width="220" height="220" viewBox="0 0 220 220" fill="none">
          <path
            d="M110 18 190 42v58c0 47-31 82-80 99-49-17-80-52-80-99V42l80-24Z"
            fill="#165DFF"
            fill-opacity=".1"
            stroke="#3F6BE0"
            stroke-width="2"
          />
          <circle cx="110" cy="96" r="50" stroke="#36CFC9" stroke-width="1.4" stroke-dasharray="6 6" opacity=".65" />
          <circle cx="110" cy="96" r="30" stroke="#4E7BFF" stroke-width="1.2" opacity=".8" />
          <circle cx="110" cy="96" r="12" fill="#36CFC9" fill-opacity=".9" />
          <path d="M110 96 156 58" stroke="#E8F0FF" stroke-width="2" stroke-linecap="round" />
          <path
            d="M110 30v10M110 152v10M44 96h10M166 96h10"
            stroke="#4E7BFF"
            stroke-width="1.6"
            stroke-linecap="round"
            opacity=".7"
          />
        </svg>
      </div>

      <div class="login__brand-inner">
        <div class="login__logo">
          <svg width="38" height="38" viewBox="0 0 34 34" fill="none" aria-hidden="true">
            <path
              d="M17 2.6 29 6.7v9.1c0 7.4-4.9 13.1-12 15.8C9.9 28.9 5 23.2 5 15.8V6.7L17 2.6Z"
              fill="#165DFF"
              fill-opacity=".2"
              stroke="#4E7BFF"
              stroke-width="1.5"
            />
            <circle cx="17" cy="15" r="7.6" stroke="#36CFC9" stroke-width="1.1" stroke-dasharray="3 3" />
            <circle cx="17" cy="15" r="3.1" fill="#36CFC9" />
            <path d="M17 15 23.8 9.4" stroke="#E8F0FF" stroke-width="1.4" stroke-linecap="round" />
          </svg>
          <div>
            <div class="login__logo-name">码巡 CodeSentry</div>
            <div class="login__logo-sub">CODE REVIEW PLATFORM</div>
          </div>
        </div>

        <div class="login__slogan">
          <h1>巡代码<br /><span>识隐患</span></h1>
          <p>面向研发流程的静态代码审查平台：接入仓库、扫描任务、门禁判定与问题闭环一体化，内置规则与本地数据可离线维护。</p>
        </div>

        <div class="login__points">
          <div class="login__point">
            <b>内置</b>
            <span>多语言规则库</span>
          </div>
          <div class="login__point">
            <b>全量 / 增量</b>
            <span>扫描任务</span>
          </div>
          <div class="login__point">
            <b>本地</b>
            <span>可离线运行</span>
          </div>
        </div>

        <div class="login__foot">
          <span>© 2026 码巡 CodeSentry · {{ deployFoot }}</span>
          <span>Apache-2.0 · 可本地部署</span>
        </div>
      </div>
    </section>

    <section class="login__panel">
      <div class="login-card">
        <h2>登录控制台</h2>
        <div class="login-card__sub">使用本地账号登录，账号由系统管理员在「用户与角色」中开通。</div>

        <form @submit.prevent="submit">
          <div class="field">
            <label for="login-account">账号</label>
            <input
              id="login-account"
              v-model="username"
              class="input"
              type="text"
              autocomplete="username"
              placeholder="请输入账号"
            />
          </div>
          <div class="field">
            <label for="login-password">口令</label>
            <input
              id="login-password"
              v-model="password"
              class="input"
              type="password"
              autocomplete="current-password"
              placeholder="请输入口令"
            />
          </div>
          <div class="field">
            <label for="login-captcha">验证码</label>
            <div class="captcha-row">
              <input
                id="login-captcha"
                v-model="captchaInput"
                class="input"
                type="text"
                autocomplete="off"
                placeholder="请输入右侧验证码"
              />
              <div class="captcha" title="点击刷新" role="button" tabindex="0" @click="refreshCaptcha" @keydown.enter="refreshCaptcha">
                {{ captchaCode }}
              </div>
            </div>
          </div>

          <div class="login-row">
            <label class="check"><input v-model="rememberMe" type="checkbox" />记住我（7 天）</label>
            <a href="#/login" @click.prevent="Message.info('请联系系统管理员重置口令')">忘记口令</a>
          </div>

          <div v-if="loginError" class="login-error">{{ loginError }}</div>

          <button class="btn btn--primary btn--block" type="submit" :disabled="auth.loading" style="height: 40px; font-size: 14px">
            登 录
          </button>
        </form>

        <div class="login-tip">
          部署形态：<b>{{ app.deployLabel }}</b> · 开源版<br />本地账号认证；其他身份源可按扩展接口接入。
        </div>
        <div class="login-version">
          <span>CodeSentry {{ app.version }}</span>
          <span>构建号 20261205.1</span>
        </div>
      </div>
    </section>
  </div>
</template>
