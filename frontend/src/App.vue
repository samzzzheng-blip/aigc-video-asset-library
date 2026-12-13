<script setup>
import { ref, reactive, computed, onMounted, onUnmounted } from 'vue'
import { Aperture, Images, Folder, Tags, ChartColumn, LogOut, Plus, Search, SlidersHorizontal, Film, Play, Download, Copy, Pencil, Trash2, UserRound } from 'lucide-vue-next'
import { ElMessage, ElMessageBox } from 'element-plus'
import Knowledge from './Knowledge.vue'
import {BookOpen} from 'lucide-vue-next'
import Login from './Login.vue'
import Editor from './Editor.vue'
import Organizer from './Organizer.vue'
import StudioPanel from './StudioPanel.vue'
import Handoff from './Handoff.vue'
import { api, mediaUrl, duration, bytes } from './api'
const nav=[{id:'library',name:'素材库',icon:Images},{id:'projects',name:'项目',icon:Folder},{id:'tags',name:'标签',icon:Tags},{id:'stats',name:'统计',icon:ChartColumn},{id:'knowledge',name:'知识库',icon:BookOpen}]
const user=ref(null), expired=ref(false), starting=ref(true), view=ref('library'), loading=ref(false), error=ref('')
const catalog=reactive({projects:[],tags:[]}), stats=ref({total:0,bytes:0,projects:[],pending:[],unfiled:0})
const items=ref([]), total=ref(0), page=ref(1), size=ref(12), sort=ref('newest'), advanced=ref(false)
const coverErrors=reactive(new Set())
const studio=ref(null),studioOffline=ref(false)
let studioTimer
async function checkStudio() {
  const epoch=session
  try{
    const updated=await api('/studio/status')
    if(epoch!==session || !user.value) return
    const changed=studio.value && (updated.revision!==studio.value.revision || updated.total!==studio.value.total)
    studio.value=updated;studioOffline.value=false
    if(changed) await refresh()
  }catch(e){
    if(epoch===session) studioOffline.value=true
    if(e.status===403 || e.status===401) return
  }
  if(epoch===session && user.value)
    studioTimer=setTimeout(()=>checkStudio(),6000)
}
const defaults=()=>({q:'',project:null,tags:[],tool:'',min:'',max:''})
const filter=reactive(defaults())
const selected=ref(null), editing=ref(false), editAsset=ref(null), mediaError=ref(false)
let request=0,detailVersion=0,session=0
const title=computed(()=>nav.find(n=>n.id===view.value)?.name)
const activeFilters=computed(()=>filter.project!=null||filter.tags.length||filter.q||filter.tool||filter.min!==''||filter.max!=='')
const distribution=computed(()=>[...stats.value.projects,{name:'未归档',total:stats.value.unfiled}])
function resetLocal() {
  clearTimeout(studioTimer);studio.value=null;studioOffline.value=false
  request++;detailVersion++;session++;selected.value=null;editing.value=false;editAsset.value=null
  items.value=[];total.value=0;catalog.projects=[];catalog.tags=[];error.value=''
  coverErrors.clear()
  stats.value={total:0,bytes:0,projects:[],pending:[],unfiled:0}
  Object.assign(filter,defaults());page.value=1;view.value='library';advanced.value=false
}
async function loadCommon() {
  const generation=session
  const [c,s]=await Promise.all([api('/catalog'),api('/stats')])
  if(generation===session) {Object.assign(catalog,c);stats.value=s}
}
async function search(reset=true) {
  if(reset) page.value=1
  const ticket=++request
  loading.value=true;error.value=''
  const params=new URLSearchParams({page:page.value,size:size.value,sort:sort.value})
  for(const key of ['q','project','tool','min','max']) if(filter[key]!=null && filter[key]!=='') params.set(key,filter[key])
  for(const tag of filter.tags) params.append('tags',tag)
  try {
    const result=await api('/assets?'+params)
    if(ticket!==request) return
    if(page.value>1 && result.items.length===0) {page.value=1;return search(false)}
    items.value=result.items;total.value=result.total
  } catch(e){if(ticket===request){items.value=[];total.value=0;error.value=e.message}} finally{if(ticket===request) loading.value=false}
}
async function refresh() {
  try {await Promise.all([loadCommon(),search(false)])} catch(e){error.value=e.message}
}
function clear() {Object.assign(filter,defaults());search()}
function changeView(id) {view.value=id;error.value='';if(id==='library') clear()}
function fromCategory(id) {
  const section=view.value
  Object.assign(filter,defaults());if(section==='projects')filter.project=id;else filter.tags=[id]
  view.value='library';advanced.value=true;search()
}
async function login(account) {
  if(user.value?.id!==account.id) resetLocal()
  user.value=account;expired.value=false;await refresh();clearTimeout(studioTimer);checkStudio()
}
async function logout() {
  try {await api('/auth/logout','POST');resetLocal();user.value=null;expired.value=false}
  catch(e){ElMessage.error(e.message)}
}
function expire(){expired.value=true}
onMounted(async()=>{
  window.addEventListener('frame-expired',expire)
  try{await login(await api('/auth/me'))}catch(e){if(e.status!==401)ElMessage.error(e.message)}finally{starting.value=false}
})
onUnmounted(()=>{clearTimeout(studioTimer);window.removeEventListener('frame-expired',expire)})
async function detail(id) {
  const ticket=++detailVersion
  try{const data=await api('/assets/'+id);if(ticket===detailVersion){selected.value=data;mediaError.value=false}}
  catch(e){ElMessage.error(e.message)}
}
function openEditor(asset=null){editAsset.value=asset;selected.value=null;editing.value=true}
async function saved(id){editing.value=false;await refresh();await detail(id);ElMessage.success('素材已保存')}
async function remove(id,name) {
  try{await ElMessageBox.confirm('删除「'+name+'」及其视频文件？','删除素材',{confirmButtonText:'确认删除',cancelButtonText:'取消',type:'warning'})}catch{return}
  try{await api('/assets/'+id,'DELETE');selected.value=null;ElMessage.success('素材已删除')}catch(e){ElMessage.error(e.message)}finally{await refresh()}
}
async function copy(value){try{await navigator.clipboard.writeText(value);ElMessage.success('已复制')}catch{ElMessage.error('请选中文字后复制')}}
</script>
<template>
  <div v-if="starting" class="empty">正在打开素材库…</div>
  <Login v-else-if="!user" @login="login"/>
  <template v-else>
    <div v-if="expired" class="reauth"><Login expired @login="login"/></div>
    <div class="workspace">
      <aside class="sidebar"><div class="brand"><Aperture :size="31"/>帧库</div>
        <nav aria-label="主导航"><button v-for="n in nav" :key="n.id" :class="{active:view===n.id}" @click="changeView(n.id)"><component :is="n.icon" :size="18"/>{{n.name}}</button></nav>
        <div class="account"><UserRound :size="16"/><span>{{user.username}}</span><button class="icon" aria-label="退出登录" @click="logout"><LogOut/></button></div>
      </aside>
      <main class="content">
        <header class="page-head"><div><div class="crumb">我的工作区 <span>/</span> {{title}}</div><h1>{{view==='library'?'视频素材库':view==='stats'?'素材统计':view==='knowledge'?'素材知识库':title+'管理'}}</h1></div>
          <button v-if="view==='library'" class="primary" @click="openEditor()"><Plus :size="17"/>导入素材</button>
        </header>
        <section v-if="view==='library'">
          <StudioPanel v-if="studio" :studio="studio" :offline="studioOffline" @detail="detail"/>
          <form class="toolbar" @submit.prevent="search()"><div class="searchbox"><Search :size="18"/><input v-model="filter.q" type="search" aria-label="搜索素材" placeholder="搜索标题、说明或提示词"><button type="submit" class="textbtn">搜索</button></div>
            <button type="button" class="secondary" :aria-expanded="advanced" @click="advanced=!advanced"><SlidersHorizontal :size="16"/>筛选</button>
          </form>
          <form v-if="advanced" class="filters" @submit.prevent="search()">
            <label>项目<el-select v-model="filter.project" clearable placeholder="全部项目"><el-option label="未归档" :value="0"/><el-option v-for="p in catalog.projects" :key="p.id" :label="p.name" :value="p.id"/></el-select></label>
            <label>包含全部标签<el-select v-model="filter.tags" multiple clearable placeholder="全部标签"><el-option v-for="t in catalog.tags" :key="t.id" :label="t.name" :value="t.id"/></el-select></label>
            <label>来源工具<input v-model="filter.tool" placeholder="工具名称"></label>
            <label>最短时长（秒）<input type="number" min="0" step="any" v-model="filter.min"></label>
            <label>最长时长（秒）<input type="number" min="0" step="any" v-model="filter.max"></label>
            <div class="actions"><button class="primary">应用</button><button type="button" class="link" @click="clear">清除</button></div>
          </form>
          <div class="result-line"><span>共 <b>{{total}}</b> 段素材</span><div class="actions"><select aria-label="排序" v-model="sort" @change="search()"><option value="newest">最近入库</option><option value="title">标题排序</option></select><select aria-label="每页数量" v-model.number="size" @change="search()"><option :value="12">12 段 / 页</option><option :value="24">24 段 / 页</option></select></div></div>
          <div v-if="loading" class="empty" role="status">正在加载镜头…</div>
          <div v-else-if="error" class="empty error" role="alert">{{error}} <button class="link" @click="refresh">重试</button></div>
          <div v-else-if="!items.length" class="empty"><Film :size="34"/><h2>{{activeFilters?'没有找到匹配的镜头':'导入你的第一段镜头'}}</h2><p>{{activeFilters?'调整搜索词或筛选条件后再试。':'选择 MP4 文件，一起保存生成记录和项目归属。'}}</p><button class="secondary" @click="activeFilters?clear():openEditor()">{{activeFilters?'清除筛选':'选择视频'}}</button></div>
          <div v-else class="gallery"><button class="shot" v-for="item in items" :key="item.id" @click="detail(item.id)">
            <div class="frame"><img v-if="!coverErrors.has(item.id)" :src="'/api/assets/'+item.id+'/cover'" alt="" loading="lazy" @error="coverErrors.add(item.id)"><video v-else :src="mediaUrl(item.id)+'#t=0.1'" preload="metadata" muted playsinline tabindex="-1" aria-hidden="true"/><span class="play"><Play :size="19"/></span><span class="time">{{duration(item.seconds)}}</span></div>
            <h2>{{item.title}}</h2><p>{{item.projectName||'未归档'}} <span>·</span> {{item.tool||'来源待补充'}}</p>
          </button></div>
          <el-pagination v-if="total>size" small background layout="prev, pager, next" :pager-count="5" :total="total" :page-size="size" v-model:current-page="page" @current-change="search(false)"/>
        </section>
        <Knowledge v-else-if="view==='knowledge'" @detail="detail"/>
        <Organizer v-else-if="view==='projects'||view==='tags'" :key="view" :kind="view" :items="catalog[view]" @change="refresh" @filter="fromCategory"/>
        <section v-else class="stats"><div class="totals"><div>可用素材<strong>{{stats.total}} <small>段</small></strong></div><div>原文件占用<strong>{{bytes(stats.bytes)}}</strong></div></div><h2>项目分布</h2>
          <div class="bar-row" v-for="p in distribution" :key="p.id??0"><span>{{p.name}}</span><div><i :style="{width:(stats.total?p.total/stats.total*100:0)+'%'}"></i></div><b>{{p.total}}</b></div>
          <template v-if="stats.pending.length"><h2>待清理文件</h2><div class="category-row" v-for="a in stats.pending" :key="a.id">{{a.title}}<button class="link" @click="remove(a.id,a.title)">重试删除</button></div></template>
        </section>
        <p v-if="view!=='library' && error" role="alert" class="error">{{error}} <button class="link" @click="refresh">重试</button></p>
      </main>
    </div>
    <el-dialog :model-value="editing" :title="editAsset?'编辑素材':'导入素材'" width="min(660px,94vw)" @close="editing=false" destroy-on-close :close-on-click-modal="false">
      <Editor v-if="editing" :asset="editAsset" :catalog="catalog" @close="editing=false" @saved="saved" @duplicate="id=>{editing=false;detail(id)}"/>
    </el-dialog>
    <el-drawer :model-value="!!selected" @close="selected=null" :title="selected?.title" size="min(660px,100vw)" destroy-on-close>
      <article v-if="selected" class="detail">
        <video controls playsinline :key="selected.id" :src="mediaUrl(selected.id)" @error="mediaError=true"/>
        <p v-if="mediaError" role="alert" class="error">视频未能播放，请检查原文件或浏览器编码支持。</p>
        <div class="file-spec">{{selected.width}} × {{selected.height}} · {{selected.codec}} · {{duration(selected.seconds)}} · {{bytes(selected.bytes)}}</div>
        <div class="actions wrap"><a class="primary" :href="mediaUrl(selected.id)+'?download=true'" download><Download :size="16"/>下载原文件</a><button class="secondary" @click="openEditor(selected)"><Pencil :size="15"/>编辑</button><button class="icon" aria-label="删除素材" @click="remove(selected.id,selected.title)"><Trash2/></button></div>
        <h2>生成记录</h2><dl><dt>提示词</dt><dd class="prompt">{{selected.prompt||'待补充'}} <button v-if="selected.prompt" class="icon" aria-label="复制提示词" @click="copy(selected.prompt)"><Copy/></button></dd>
        <template v-for="[k,n] in [['tool','来源工具'],['model','模型'],['negativePrompt','负面提示词'],['seed','种子'],['generatedOn','生成日期'],['parameters','其他参数'],['sourceUrl','来源链接']]" :key="k"><dt>{{n}}</dt><dd>{{selected[k]||'待补充'}} <button v-if="k==='sourceUrl' && selected[k]" class="icon" aria-label="复制来源链接" @click="copy(selected[k])"><Copy/></button></dd></template>
        <dt>衍生自</dt><dd><button v-if="selected.parent" class="link" @click="detail(selected.parent)">打开来源素材 #{{selected.parent}}</button><template v-else>独立素材</template></dd></dl>
        <h2>归档信息</h2><dl><dt>所属项目</dt><dd>{{selected.projectName||'未归档'}}</dd><dt>标签</dt><dd>{{selected.tags.map(t=>t.name).join(' / ')||'无标签'}}</dd><dt>说明</dt><dd>{{selected.description||'待补充'}}</dd><dt>原文件名</dt><dd>{{selected.originalName}}</dd><dt>入库时间</dt><dd>{{new Date(selected.createdAt).toLocaleString('zh-CN')}}</dd></dl>
        <section v-if="selected.documents?.length"><h2>ComfyUI 原始记录</h2><div class="actions wrap"><a v-for="d in selected.documents" :key="d.kind" class="secondary" :href="'/api/assets/'+selected.id+'/documents/'+d.kind" download>{{({workflow:'下载工作流 JSON',prompt:'下载执行图 JSON',task:'下载任务记录 JSON'})[d.kind]}}</a></div></section>
        <Handoff v-if="studio" :key="selected.id" :id="selected.id"/>
      </article>
    </el-drawer>
  </template>
</template>