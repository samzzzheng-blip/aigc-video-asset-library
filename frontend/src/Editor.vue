<script setup>
import { ref, reactive, onMounted } from 'vue'
import { UploadCloud } from 'lucide-vue-next'
import { api } from './api'
const props = defineProps({ asset:Object, catalog:Object })
const emit = defineEmits(['saved','close','duplicate'])
const initial = props.asset || {}
const form = reactive(Object.fromEntries(['title','description','tool','model','prompt','negativePrompt','seed','generatedOn','sourceUrl','parameters'].map(k=>[k,initial[k] || ''])))
Object.assign(form,{project:initial.project ?? null,parent:initial.parent ?? null,tags:(initial.tags||[]).map(t=>t.id)})
const file = ref(), busy=ref(false), error=ref(''), duplicate=ref(null), parents=ref([]), loading=ref(false)
let lookupVersion=0
async function lookup(q='') {
  const version=++lookupVersion
  loading.value=true
  try {
    const r=await api('/assets?q='+encodeURIComponent(q))
    if(version===lookupVersion) parents.value=r.items.filter(a=>a.id!==initial.id)
    if(form.parent && !parents.value.some(a=>a.id===form.parent)) {
      const parent=await api('/assets/'+form.parent)
      if(version===lookupVersion) parents.value.push(parent)
    }
  } catch(e){error.value=e.message} finally {if(version===lookupVersion) loading.value=false}
}
onMounted(()=>lookup())
function pick(e) {
  file.value=e.target.files[0]
  if(!form.title && file.value) form.title=file.value.name.replace(/\.mp4$/i,'').slice(0,100)
}
async function save() {
  error.value=''; duplicate.value=null; busy.value=true
  try {
    const metadata={...form,title:form.title.trim(),generatedOn:form.generatedOn||null,project:form.project||null,parent:form.parent||null}
    let id=initial.id
    if(id) await api('/assets/'+id,'PUT',metadata)
    else {
      if(!file.value || file.value.size>200*1024*1024) throw Error('请选择 200 MB 以内的 MP4')
      const body=new FormData()
      body.append('file',file.value)
      body.append('metadata',new Blob([JSON.stringify(metadata)],{type:'application/json'}))
      id=(await api('/assets','POST',body)).id
    }
    emit('saved',id)
  } catch(e){error.value=e.message;duplicate.value=e.data?.id} finally{busy.value=false}
}
</script>
<template>
  <form class="editor" @submit.prevent="save">
    <label v-if="!asset" class="file-picker"><UploadCloud :size="23"/>选择 MP4 视频 <small>最大 200 MB</small>
      <input type="file" accept="video/mp4,.mp4" required @change="pick"></label>
    <label>素材标题<input v-model="form.title" required maxlength="100"></label>
    <label>说明<textarea v-model="form.description" maxlength="4000" rows="2"/></label>
    <div class="pair"><label>所属项目<el-select v-model="form.project" clearable placeholder="未归档"><el-option v-for="p in catalog.projects" :key="p.id" :label="p.name" :value="p.id"/></el-select></label>
    <label>标签<el-select v-model="form.tags" multiple filterable placeholder="选择标签"><el-option v-for="t in catalog.tags" :key="t.id" :label="t.name" :value="t.id"/></el-select></label></div>
    <h3>生成记录</h3>
    <div class="pair"><label>来源工具<input v-model="form.tool" maxlength="100"></label><label>模型<input v-model="form.model" maxlength="100"></label></div>
    <label>提示词<textarea v-model="form.prompt" maxlength="8000" rows="3"/></label>
    <label>负面提示词<textarea v-model="form.negativePrompt" maxlength="8000" rows="2"/></label>
    <div class="pair"><label>生成日期<input type="date" v-model="form.generatedOn"></label><label>种子<input v-model="form.seed" maxlength="100"></label></div>
    <label>衍生自<el-select v-model="form.parent" clearable filterable remote :remote-method="lookup" :loading="loading" placeholder="搜索已有镜头"><el-option v-for="p in parents" :key="p.id" :label="p.title" :value="p.id"/></el-select></label>
    <label>来源链接<input v-model="form.sourceUrl" maxlength="1000"></label>
    <label>其他生成参数<textarea v-model="form.parameters" maxlength="4000" rows="2"/></label>
    <p class="error" v-if="error" role="alert">{{error}} <button type="button" v-if="duplicate" class="link" @click="emit('duplicate',duplicate)">打开已有素材</button></p>
    <div class="actions"><button type="button" class="secondary" @click="emit('close')" :disabled="busy">取消</button><button class="primary" :disabled="busy">{{busy?'正在保存…':'保存素材'}}</button></div>
  </form>
</template>
