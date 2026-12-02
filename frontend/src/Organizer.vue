<script setup>
import { ref, computed } from 'vue'
import { Pencil, Trash2, Plus } from 'lucide-vue-next'
import { ElMessageBox } from 'element-plus'
import { api } from './api'
const props=defineProps({kind:String,items:Array})
const emit=defineEmits(['change','filter'])
const title=computed(()=>props.kind==='projects'?'项目':'标签')
const editing=ref(null), name=ref(''),description=ref(''),error=ref(''),busy=ref(false)
function begin(row) { editing.value=row||{}; name.value=row?.name||'';description.value=row?.description||'';error.value='' }
async function save() {
  busy.value=true;error.value=''
  try {
    const id=editing.value.id
    await api('/'+props.kind+(id?'/'+id:''),id?'PUT':'POST',{name:name.value,description:description.value})
    editing.value=null;emit('change')
  } catch(e){error.value=e.message} finally{busy.value=false}
}
async function remove(row) {
  try { await ElMessageBox.confirm('「'+row.name+'」关联 '+row.total+' 段素材。'+(props.kind==='projects'?'移除后素材会转入未归档。':'移除后将解除标签关联。'),'删除'+title.value,{confirmButtonText:'确认删除',cancelButtonText:'取消',type:'warning'}) } catch{return}
  try{await api('/'+props.kind+'/'+row.id,'DELETE');emit('change')}catch(e){error.value=e.message}
}
</script>
<template>
  <div class="section-bar"><span>{{items.length}} 个{{title}}</span><button class="primary" @click="begin()"><Plus :size="16"/>新建{{title}}</button></div>
  <p v-if="!items.length" class="empty">还没有{{title}}，可以先创建一个。</p>
  <div class="category-row" v-for="r in items" :key="r.id">
    <button class="category-name" @click="emit('filter',r.id)">{{r.name}}<small>{{r.description}}</small></button><span>{{r.total}} 段</span>
    <button class="icon" :aria-label="'编辑'+r.name" @click="begin(r)"><Pencil/></button><button class="icon" :aria-label="'删除'+r.name" @click="remove(r)"><Trash2/></button>
  </div>
  <p class="error" role="alert" v-if="error && !editing">{{error}}</p>
  <el-dialog :model-value="!!editing" @close="editing=null" :title="(editing?.id?'编辑':'新建')+title" width="min(480px,94vw)">
    <form class="editor" @submit.prevent="save"><label>名称<input v-model="name" required maxlength="80"></label>
    <label v-if="kind==='projects'">说明<textarea v-model="description" maxlength="500"/></label>
    <p v-if="error" class="error">{{error}}</p><button class="primary" :disabled="busy">保存</button></form>
  </el-dialog>
</template>
