<script setup>
import { ref } from 'vue'
import { api } from './api'
const props=defineProps({id:Number})
const busy=ref(false),result=ref(null),error=ref('')
async function send(target){
  busy.value=true;result.value=null;error.value=''
  try{result.value=await api('/studio/assets/'+props.id+'/'+target+'/open','POST');result.value.target=target}
  catch(e){error.value=e.message}finally{busy.value=false}
}
</script>
<template>
  <section><h2>剪辑与音频</h2><div class="actions wrap"><button class="secondary" :disabled="busy" @click="send('premiere')">送到 Premiere Pro</button><button class="secondary" :disabled="busy" @click="send('audition')">提取音轨到 Audition</button></div>
    <p v-if="busy" role="status">正在准备工作副本…</p><p v-if="error" class="error" role="alert">{{error}}</p>
    <div v-if="result" aria-live="polite"><p>{{result.warning || (result.target==='premiere'?'将资源管理器中选中的视频拖入 PR 项目面板。':'已将 WAV 工作副本交给 Audition。')}}</p><code>{{result.path}}</code></div>
  </section>
</template>
<style scoped>p{margin:10px 0}code{overflow-wrap:anywhere;font-size:13px}</style>
