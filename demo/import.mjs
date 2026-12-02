import { readFile } from 'node:fs/promises'

const base = process.env.API_URL || 'http://127.0.0.1:8080/api'
const url = new URL(base)
if (!['localhost','127.0.0.1','[::1]'].includes(url.hostname)) throw Error('演示导入仅支持本机服务')
let cookie = ''
async function api(path, method = 'GET', body) {
  const headers = { 'X-Frame-Request': '1', Cookie: cookie }
  if (body && !(body instanceof FormData)) {
    headers['Content-Type'] = 'application/json'
    body = JSON.stringify(body)
  }
  const res = await fetch(base + path, {method, headers, body})
  const data = await res.json()
  if (res.headers.get('set-cookie')) cookie = res.headers.get('set-cookie').split(';')[0]
  if (res.status === 409 && data.data?.id) return data.data
  if (!res.ok) throw Error(data.message)
  return data.data
}
await api('/auth/login','POST',{username:'studio_demo',password:'FrameDemo2026'})
const catalog = await api('/catalog')
const project = catalog.projects.find(p=>p.name==='山脊光线研究')?.id ??
  await api('/projects','POST',{name:'山脊光线研究',description:'三段程序绘制的山景镜头，用于演示素材归档与追溯。'})
const tag = catalog.tags.find(t=>t.name==='风景')?.id ?? await api('/tags','POST',{name:'风景'})
let parent = null
for (const [file,title,prompt] of [
  ['afterglow','暮色漫过山脊','暖粉天空，低角度夕阳，镜头缓慢向右横移。'],
  ['blue-hour','蓝调时刻','蓝绿色山峦，薄雾分层，降低画面色温。'],
  ['ochre','赭色群山','保留远山轮廓，将傍晚的逆光调整为琥珀色。']
]) {
  const form = new FormData()
  const bytes = await readFile(new URL(file+'.mp4',import.meta.url))
  form.append('file',new Blob([bytes],{type:'video/mp4'}),file+'.mp4')
  form.append('metadata',new Blob([JSON.stringify({title,project,tags:[tag],parent,
    tool:'程序化样片',model:'分层地形',prompt,description:'本地合成的课堂演示素材，提示词栏记录镜头设计意图。'})],{type:'application/json'}))
  const saved = await api('/assets','POST',form)
  parent ??= saved.id
  console.log(title, saved.id)
}
