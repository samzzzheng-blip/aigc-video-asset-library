import fs from 'node:fs/promises'
import { openAsBlob } from 'node:fs'
import path from 'node:path'
import { readSource,fail } from './media.mjs'

export class FrameSession {
  constructor(config,cookie=''){this.base=config.api;this.cookie=cookie}
  async request(route,method='GET',body) {
    const headers={'X-Frame-Request':'1',Cookie:this.cookie}
    if(body && !(body instanceof FormData)){headers['Content-Type']='application/json';body=JSON.stringify(body)}
    const r=await fetch(this.base+route,{method,body,headers,redirect:'error',signal:AbortSignal.timeout(240000)})
    if(!r.ok){
      const value=await r.json().catch(()=>({}))
      throw Object.assign(fail(r.status,value.message||'帧库请求失败'),{data:value.data})
    }
    return r
  }
  get(route){return this.request(route)}
  async json(route,method,body){return (await (await this.request(route,method,body)).json()).data}
  async login(username,password){
    const r=await this.request('/auth/login','POST',{username,password})
    this.cookie=r.headers.get('set-cookie').split(';')[0]
    this.owner=(await r.json()).data.id
  }
}

async function scan(root) {
  const base=await fs.realpath(root)
  const pending=[base],files=[]
  while(pending.length){
    const dir=pending.pop()
    for(const entry of await fs.readdir(dir,{withFileTypes:true})){
      const file=path.join(dir,entry.name)
      if(entry.isSymbolicLink()) continue
      if(entry.isDirectory()) {
        const real=await fs.realpath(file)
        if(real.startsWith(base+path.sep) && real===file) pending.push(file)
      } else if(entry.isFile() && /\.mp4$/i.test(entry.name)) files.push(file)
    }
  }
  return {base,files:files.sort()}
}
async function stamp(file) {
  const v=await fs.stat(file)
  const side=await fs.lstat(file.slice(0,-4)+'.json').catch(e=>{if(e.code!=='ENOENT')throw e})
  return {size:v.size,version:[v.size,v.mtimeMs,side?.size||0,side?.mtimeMs||0].join(':')}
}
export class Inbox {
  constructor(config,password){
    this.c=config;this.password=password;this.session=new FrameSession(config)
    this.observed=new Map();this.saved={};this.lastScan=null;this.error='';this.errors=new Map();this.revision=0
    this.stateFile=path.join(config.state,'inbox.json')
  }
  async init(){
    await fs.mkdir(this.c.state,{recursive:true})
    try{
      const data=JSON.parse(await fs.readFile(this.stateFile,'utf8'))
      if(data.output===this.c.output && data.account===this.c.username && data.api===this.c.api) this.saved=data.files
    }catch(e){if(e.code!=='ENOENT') throw e}
  }
  async commit(){
    const temp=this.stateFile+'.tmp'
    await fs.writeFile(temp,JSON.stringify({account:this.c.username,output:this.c.output,api:this.c.api,files:this.saved}),'utf8')
    await fs.rename(temp,this.stateFile)
  }
  async upload(file,rel,expected){
    if(!this.session.cookie) await this.session.login(this.c.username,this.password)
    const {docs,metadata}=await readSource(file,this.c.ffprobe)
    const form=new FormData()
    form.append('file',await openAsBlob(file,{type:'video/mp4'}),path.basename(file))
    form.append('metadata',new Blob([JSON.stringify(metadata)],{type:'application/json'}))
    let id
    try{id=(await this.session.json('/assets','POST',form)).id}
    catch(e){if(e.status===409 && Number.isSafeInteger(e.data?.id))id=e.data.id;else throw e}
    for(const [kind,doc] of Object.entries(docs)) await this.session.json('/assets/'+id+'/documents/'+kind,'PUT',doc)
    if((await stamp(file)).version!==expected) throw Error('源文件仍在更新，将重新检查')
    const entry={id,version:expected,documents:Object.keys(docs),importedAt:new Date().toISOString()}
    const previous=this.saved[rel];this.saved[rel]=entry
    try{await this.commit()}catch(e){if(previous)this.saved[rel]=previous;else delete this.saved[rel];throw e}
    this.revision++
  }
  async once(active=()=>true){
    try{
      const {files,base}=await scan(this.c.output)
      const present=new Set()
      for(const f of files){
        if(!active())return
        const rel=path.relative(base,f);present.add(rel)
        try{
          const {size,version}=await stamp(f)
          if(this.saved[rel]?.version===version){this.errors.delete(rel);continue}
          let obs=this.observed.get(rel)
          if(obs?.version!==version){obs={version,seen:Date.now(),retry:0,failures:0};this.observed.set(rel,obs);this.errors.delete(rel);continue}
          if(!size) throw Error('视频为空，等待写入')
          if(Date.now()-obs.seen<this.c.stableMs || Date.now()<obs.retry) continue
          if(size>200*1024*1024)throw Error('超过帧库 200 MiB 文件上限')
          await this.upload(f,rel,version)
          this.errors.delete(rel)
        }catch(e){
          if(e.status===401)this.session.cookie=''
          const obs=this.observed.get(rel)
          if(obs){obs.failures++;obs.retry=Date.now()+Math.min(300000,3000*2**Math.min(obs.failures,7))}
          this.errors.set(rel,e.message)
        }
      }
      for(const key of this.observed.keys()) if(!present.has(key)){this.observed.delete(key);this.errors.delete(key)}
      this.error='';this.lastScan=new Date().toISOString()
    }catch(e){this.error=e.message}
  }
  status(){
    return {lastScan:this.lastScan,error:this.error,revision:this.revision,output:this.c.output,
      files:Object.entries(this.saved).map(([file,entry])=>({file,...entry})).sort((a,b)=>b.importedAt.localeCompare(a.importedAt)).slice(0,30),
      total:Object.keys(this.saved).length,errors:Array.from(this.errors,([file,message])=>({file,message})).slice(0,10)}
  }
}