import { createApp } from 'vue';
import { createPinia } from 'pinia';
import ArcoVue from '@arco-design/web-vue';
import '@arco-design/web-vue/dist/arco.css';
import App from './App.vue';
import router from './router';
import { useThemeStore } from './stores/theme';
import './styles/index.css';
import './styles/prototype.css';
import './styles/prototype-pages.css';

const app = createApp(App);
const pinia = createPinia();

app.use(pinia);
app.use(router);
app.use(ArcoVue, { componentPrefix: 'a' });

useThemeStore().init();

app.mount('#app');
