import { execFile, spawn } from 'node:child_process'
import { promisify } from 'node:util'
import fs from 'node:fs/promises'
import path from 'node:path'
import { createWriteStream } from 'node:fs'
import { pipeline } from 'node:stream/promises'
import { createHash } from 'node:crypto'
import { Transform } from 'node:stream'

const run = promisify(execFile)
const limit = 2 * 1024 * 1024
export function fail(status, message) { return Object.assign(new Error(message), {status}) }
function parseGraph(value) {
  return JSON.parse(value, (key, val, context) => {
    if(typeof val==='number' && Number.isInteger(val) && !Number.isSafeInteger(val))
      return JSON.rawJSON(context.source)
    return val
  })
}
async function objectFile(file) {
  let stat
  try { stat=await fs.lstat(file) } catch(e) { if(e.code==='ENOENT') return null; throw e }
  if(!stat.isFile() || stat.isSymbolicLink()) return null
  if(stat.size>limit) throw Error('同名 JSON 超过 2 MiB')
  return parseGraph((await fs.readFile(file,'utf8')).replace(/^\uFEFF/,''))
}
function object(value) {
  if (typeof value==='string') value=parseGraph(value)
  return value && typeof value==='object' && !Array.isArray(value) ? value : null
}
function classify(data,docs) {
  const value=object(data)
  if(!value) return
  if(Array.isArray(value.nodes)) docs.workflow=value
  else if(Object.values(value).some(n=>typeof n?.class_type==='string')) docs.prompt=value
  else docs.task=value
}
export async function readSource(file,probe) {
  const {stdout}=await run(probe,['-v','error','-protocol_whitelist','file','-f','mov','-show_entries',
    'format_tags=prompt,workflow,comment','-of','json',file],{windowsHide:true,maxBuffer:12*1024*1024,timeout:30000,encoding:'utf8'})
  const tags=JSON.parse(stdout).format?.tags||{}
  const docs={}
  // Some exporters wrap both graphs inside an MP4 comment.
  let comment={}
  if(typeof tags.comment==='string' && tags.comment.trim().startsWith('{')){
    try{comment=object(tags.comment)||{}}catch{}
  }
  for(const kind of ['workflow','prompt']){
    const value=tags[kind]??comment[kind]
    if(value) classify(value,docs)
  }
  const side=await objectFile(file.slice(0,-4)+'.json')
  if(side?.workflow || typeof side?.prompt==='object'){
    if(side.workflow) classify(side.workflow,docs)
    if(side.prompt) classify(side.prompt,docs)
  } else if(side) classify(side,docs)
  for(const doc of Object.values(docs)) if(Buffer.byteLength(JSON.stringify(doc))>limit) throw Error('生成记录超过 2 MiB')
  const graph=docs.prompt||{}, nodes=Object.values(graph)
  const sampler=nodes.find(n=>n?.inputs?.positive && n.inputs.negative)
  function textAt(ref) {
    const input=Array.isArray(ref)?graph[ref[0]]?.inputs:null
    return typeof input?.text==='string'?input.text.slice(0,8000):''
  }
  const generator=nodes.find(n=>typeof n?.inputs?.prompt==='string')?.inputs
  const model=docs.task?.model || generator?.model || nodes.map(n=>n?.inputs?.ckpt_name || n?.inputs?.unet_name).find(v=>typeof v==='string')
  const seed=nodes.map(n=>n?.inputs?.seed??n?.inputs?.noise_seed).find(v=>typeof v==='string'||Number.isSafeInteger(v)||JSON.isRawJSON(v))
  return {docs,metadata:{title:path.basename(file,path.extname(file)).slice(0,100),tool:'ComfyUI',
    model:typeof model==='string'?model.slice(0,100):'',seed:seed==null?'':String(seed.rawJSON??seed).slice(0,100),
    prompt:textAt(sampler?.inputs.positive)||generator?.prompt?.slice(0,8000)||'',negativePrompt:textAt(sampler?.inputs.negative)}}
}

function launch(exe,args) {
  return new Promise((resolve,reject)=>{
    const child=spawn(exe,args,{detached:true,stdio:'ignore',shell:false})
    child.once('error',reject)
    child.once('spawn',()=>{child.unref();resolve()})
  })
}
export async function handoff(config,session,id,target,open) {
  const asset=await session.json('/assets/'+id)
  const dirRoot=path.join(config.exports,'user-'+session.owner,'asset-'+id)
  await fs.mkdir(dirRoot,{recursive:true})
  const dir=await fs.mkdtemp(path.join(dirRoot,target+'-'))
  const stem='shot-'+id+'-'+asset.title.replace(/[^\p{L}\p{N}_-]+/gu,'-').slice(0,42)
  const video=path.join(dir,stem+'.mp4')
  let output=video
  try {
    const media=await session.get('/assets/'+id+'/media?download=true')
    const hash=createHash('sha256')
    const check=new Transform({transform(chunk,encoding,done){hash.update(chunk);done(null,chunk)}})
    await pipeline(media.body,check,createWriteStream(video,{flags:'wx'}))
    if(hash.digest('hex')!==asset.digest) throw fail(502,'交接文件校验失败，请重试')
    if(target==='audition'){
      const {stdout}=await run(config.ffprobe,['-v','error','-select_streams','a:0','-show_entries','stream=index','-of','csv=p=0',video],{windowsHide:true,timeout:30000})
      if(!stdout.trim()) throw fail(422,'这段视频没有音轨，可选择有声素材送到 Audition')
      output=path.join(dir,stem+'.wav')
      await run(config.ffmpeg,['-nostdin','-v','error','-protocol_whitelist','file','-i',video,'-map','0:a:0','-vn','-c:a','pcm_s24le','-ar','48000','-n',output],{windowsHide:true,timeout:300000})
      await fs.unlink(video)
    }
  } catch(e) {
    // Only files in the newly allocated handoff directory can be removed here.
    await Promise.all([video,...(output===video?[]:[output])].map(f=>fs.unlink(f).catch(()=>{})))
    await fs.rmdir(dir).catch(()=>{})
    throw e
  }
  let opened=false,warning=''
  if(open) {
    try {
      if(target==='premiere') {
        await launch(config.premiere,[])
        await launch(path.join(process.env.SystemRoot,'explorer.exe'),['/select,',output])
      } else await launch(config.audition,[output])
      opened=true
    } catch{warning='文件已准备好，但软件未启动，可按路径手动打开'}
  }
  return {path:output,opened,warning}
}