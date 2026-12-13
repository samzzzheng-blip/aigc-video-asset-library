<script setup>
defineProps({studio:Object,offline:Boolean})
defineEmits(['detail'])
</script>
<template>
  <details class="studio-inbox"><summary>ComfyUI 自动入库 · {{offline?'连接中断':studio.error?'目录待检查':'监听中'}} · {{studio.total}} 个来源文件</summary>
    <p>{{studio.output}}</p>
    <p v-if="studio.lastScan">上次扫描 {{new Date(studio.lastScan).toLocaleTimeString('zh-CN')}}</p>
    <p v-if="studio.error" class="error">{{studio.error}}</p>
    <p v-for="r in studio.errors" :key="r.file" class="error">{{r.file}} · {{r.message}}</p>
    <ul><li v-for="r in studio.files" :key="r.file"><button class="link" @click="$emit('detail',r.id)">{{r.file}}</button></li></ul>
  </details>
</template>
<style scoped>
.studio-inbox{margin:0 0 16px;padding:10px 14px;border:1px solid var(--line);border-radius:6px;background:#eef3ea;font-size:14px}
summary{cursor:pointer;font-weight:600} p,li{margin:6px 0;overflow-wrap:anywhere}ul{padding-left:18px}.link{text-align:left}
</style>
