<script setup>
import {computed, onMounted, ref} from 'vue'
import {ArrowUp, RefreshCw, Database, ChevronRight} from 'lucide-vue-next'
import {api} from './api'
const emit=defineEmits(['detail'])
const question=ref(''), busy=ref(''), error=ref(''), index=ref(null), response=ref(null)
const term=ref(''), submitted=ref(''), message=ref('')
const matches=computed(()=>index.value?.items.filter(a=>a.title.toLowerCase().includes(term.value.toLowerCase()))||[])
async function run(action) {
  if(busy.value || (action==='ask'&&!question.value.trim())) return
  busy.value=action
  error.value=''
  response.value=null
  message.value=''
  try{
    const text=question.value.trim()
    const result=await api('/knowledge/'+action,'POST',action==='ask'?{question:text}:undefined)
    index.value=result
    if(action==='ask'){
      submitted.value=text
      response.value=result
    }else{
      message.value='已更新 '+result.changed+' 段，移除 '+result.removed+' 段'
    }
  }catch(e){error.value=e.message+'。请检查本机工作台服务后重试。'}
  finally{busy.value=''}
}
onMounted(()=>run('sync'))
</script>
<template>
  <section class="knowledge">
    <form @submit.prevent="run('ask')">
      <label for="query">向我的素材提问</label>
      <textarea id="query" rows="3" maxlength="300" placeholder="例如，哪些镜头的提示词提到了夕阳和远山？" v-model="question" @keydown.ctrl.enter.prevent="run('ask')"/>
      <div class="row"><small>检索标题、项目、标签、说明和生成记录</small>
        <button class="primary" :disabled="!!busy||!question.trim()"><ArrowUp :size="16"/>提问</button>
      </div>
    </form>
    <p v-if="busy" role="status">{{busy==='ask'?'正在检索素材并用本机模型整理回答…':'正在更新本机索引…'}}</p>
    <p v-if="error" role="alert" class="error">{{error}}</p>
    <article v-if="response">
      <h2>{{submitted}}</h2>
      <small v-if="response.mode==='extract'">原文摘录 · 生成结果未通过引用检查或模型暂不可用</small>
      <small v-else-if="response.mode==='qwen'">Qwen 生成 · 点击来源核对原文</small>
      <p class="answer">{{response.answer}}</p>
      <div v-for="(source,i) in response.sources" :key="source.id" class="source">
        <button class="link" @click="emit('detail',source.id)">[{{i+1}}] {{source.title}} <ChevronRight :size="16"/></button>
        <details><summary>检索片段 · 余弦相似度 {{source.score}}</summary>
          <p v-for="(part,n) in source.passages" :key="n">{{part}}</p>
        </details>
      </div>
    </article>
    <div class="row"><h2><Database :size="18"/> 向量索引</h2>
      <div class="actions"><button class="secondary" :disabled="!!busy" @click="run('sync')"><RefreshCw :size="14"/>同步</button>
      <button class="link" :disabled="!!busy" @click="run('rebuild')">全部重建</button></div>
    </div>
    <template v-if="index">
      <p>{{index.total}} 段素材 · {{index.vectors}} 条向量 · BGE 中文 512 维</p>
      <small>上次同步 {{new Date(index.updated).toLocaleString('zh-CN')}}　{{message}}</small>
      <input aria-label="查找已索引素材" v-model="term" placeholder="按标题查找已索引素材" type="search">
      <p v-if="!matches.length">{{index.total?'没有匹配的素材':'导入视频后即可建立索引。'}}</p>
      <button class="row entry" v-for="a in matches" :key="a.id" @click="emit('detail',a.id)"><span>{{a.title}}</span><small>{{a.count}} 个片段</small></button>
    </template>
  </section>
</template>
<style scoped>
.knowledge{max-width:900px;overflow-wrap:anywhere}
form,article{border-block:1px solid var(--line);padding:20px 0;margin-bottom:24px}
form label{font-size:18px}textarea,input{margin:12px 0}.row,h2{display:flex;align-items:center;gap:10px}.row{justify-content:space-between;flex-wrap:wrap}
small,details{font-size:13px;color:var(--muted)}summary{cursor:pointer;margin-top:7px}
p{margin:12px 0;white-space:pre-wrap}.answer{font-size:16px;line-height:1.8}.source,.entry{border-top:1px solid var(--line);padding:13px 0}.entry{width:100%;text-align:left}.entry:hover{color:var(--accent);background:#e8efe5}.link{padding:0;text-align:left}
</style>