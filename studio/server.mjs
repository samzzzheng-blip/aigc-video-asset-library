import http from 'node:http'
import fs from 'node:fs/promises'
import path from 'node:path'
import { FrameSession, Inbox } from './inbox.mjs'
import { handoff,fail } from './media.mjs'

const config=JSON.parse((await fs.readFile(process.argv[2],'utf8')).replace(/^\uFEFF/,''))
if(!/^http:\/\/127\.0\.0\.1:\d+\/api$/.test(config.api)) throw Error('api 须为本机帧库地址')
for(const field of ['output','state','exports','ffprobe','ffmpeg','premiere','audition']){
  if(!path.isAbsolute(config[field]))throw Error(field+' 须为绝对路径')
}
if(!config.username || !process.env.FRAME_STUDIO_PASSWORD)throw Error('缺少专用账号或本地凭据')
config.stableMs=8000
const inbox=new Inbox(config,process.env.FRAME_STUDIO_PASSWORD)
delete process.env.FRAME_STUDIO_PASSWORD
await inbox.init()
const pending=new Set()
let lastActive=0
const active=()=>Date.now()-lastActive<90000
async function route(req){
  if(req.headers['x-frame-request']!=='1')throw fail(403,'缺少本机工作台请求标记')
  const client=new FrameSession(config,req.headers.cookie||'')
  const user=await client.json('/auth/me')
  if(user.username!==config.username)throw fail(403,'请使用本机工作台专用账号')
  client.owner=user.id
  if(req.method==='GET' && req.url==='/api/studio/status'){
    lastActive=Date.now()
    return inbox.status()
  }
  const match=/^\/api\/studio\/assets\/(\d+)\/(premiere|audition)\/(prepare|open)$/.exec(req.url)
  if(req.method==='POST' && match){
    const [,id,target,mode]=match
    if(pending.has(id)||pending.size>=3)throw fail(409,'正在准备交接文件，请稍候')
    pending.add(id)
    try{return await handoff(config,client,id,target,mode==='open')}finally{pending.delete(id)}
  }
  throw fail(404,'工作台操作不存在')
}
const server=http.createServer(async(req,res)=>{
  res.setHeader('Content-Type','application/json; charset=utf-8');res.setHeader('Cache-Control','no-store')
  try{res.end(JSON.stringify({code:0,data:await route(req)}))}
  catch(e){res.statusCode=e.status||503;res.end(JSON.stringify({code:res.statusCode,message:e.status?e.message:'本机服务或媒体工具暂时不可用'}))}
})
server.listen(config.port||18477,'127.0.0.1',async()=>{
  console.log('本机工作台已启动')
  for(;;){
    if(active()) await inbox.once(active)
    await new Promise(r=>setTimeout(r,4000))
  }
})