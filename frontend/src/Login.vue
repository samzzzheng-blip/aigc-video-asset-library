<script setup>
import { ref } from 'vue'
import { Aperture, ArrowRight } from 'lucide-vue-next'
import { api } from './api'
const emit = defineEmits(['login'])
const props = defineProps({ expired: Boolean })
const username = ref(''), password = ref(''), signup = ref(false), busy = ref(false), error = ref('')
async function submit() {
  busy.value = true
  error.value = ''
  try {
    const body = {username: username.value.trim(), password: password.value}
    if (signup.value) await api('/auth/register','POST',body)
    emit('login', await api('/auth/login','POST',body))
  } catch (e) { error.value = e.message } finally { busy.value = false }
}
</script>
<template>
  <main class="auth">
    <figure class="auth-frame">
      <img src="/afterglow.jpg" alt="暮色漫过层叠山脊，远处落日照亮天空">
      <div class="auth-brand"><Aperture/> 帧库</div>
      <figcaption><span>暮色漫过山脊</span><small>山脊光线研究 · 演示镜头</small></figcaption>
    </figure>
    <section class="auth-panel"><form class="auth-form" @submit.prevent="submit">
      <h1>{{signup ? '创建账号' : '登录帧库'}}</h1>
      <p>{{expired ? '会话已到期，请重新登录。' : '保存视频镜头，随时找回生成它的提示词。'}}</p>
      <label>用户名<input required minlength="3" maxlength="48" v-model="username" autocomplete="username" placeholder="输入用户名"></label>
      <label>密码<input required minlength="8" maxlength="72" type="password" v-model="password" :autocomplete="signup?'new-password':'current-password'" placeholder="至少 8 个字符"></label>
      <p class="error" role="alert" v-if="error">{{error}}</p>
      <button class="primary wide" :disabled="busy">{{busy?'处理中…':signup?'注册并进入':'进入素材库'}} <ArrowRight :size="17"/></button>
      <button type="button" class="link" @click="signup=!signup;error=''">{{signup?'已有账号？去登录':'还没有账号？注册'}}</button>
    </form></section>
  </main>
</template>
