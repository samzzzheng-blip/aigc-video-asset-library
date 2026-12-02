// Run against a disposable local database. Two unique test accounts are retained.
import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import { createHash, randomUUID } from 'node:crypto'

const base = process.env.API_URL || 'http://127.0.0.1:8080/api'
if (!['127.0.0.1','localhost','[::1]'].includes(new URL(base).hostname)) throw Error('仅支持本机测试实例')
const headers = {'X-Frame-Request':'1'}
function client() {
  let cookie=''
  return async (path,method='GET',body,expected=200) => {
    const h={...headers,Cookie:cookie}
    if(body && !(body instanceof FormData)) {h['Content-Type']='application/json';body=JSON.stringify(body)}
    const res=await fetch(base+path,{method,headers:h,body})
    const value=await res.json()
    assert.equal(res.status,expected,path+' '+JSON.stringify(value))
    if(res.headers.has('set-cookie')) cookie=res.headers.get('set-cookie').split(';')[0]
    return {data:value.data,cookie}
  }
}
const a=client(), b=client()
const key=randomUUID().slice(0,12), password=randomUUID()
for(const [name,call] of [['a',a],['b',b]]) {
  const credentials={username:'qa_'+name+key,password}
  await call('/auth/register','POST',credentials)
  await call('/auth/login','POST',credentials)
  assert.equal((await call('/auth/me')).data.username,credentials.username)
}
const sample=await readFile(new URL('../demo/monitor.mp4',import.meta.url))
const alternative=await readFile(new URL('../demo/afterglow.mp4',import.meta.url))
function form(metadata,bytes=sample,name='monitor.mp4') {
  const body=new FormData()
  body.append('metadata',new Blob([JSON.stringify(metadata)],{type:'application/json'}))
  body.append('file',new Blob([bytes],{type:'video/mp4'}),name)
  return body
}
const p=(await a('/projects','POST',{name:'验收项目'})).data
const t=(await a('/tags','POST',{name:'宽景'})).data
const t2=(await a('/tags','POST',{name:'参考'})).data
const meta={title:'校准镜头',project:p,tags:[t,t2],tool:'本地',prompt:'彩条参考'}
const id=(await a('/assets','POST',form(meta))).data.id
const url='/assets/'+id
const asset=(await a(url)).data
assert.deepEqual([asset.width,asset.height,asset.seconds,asset.codec],[640,360,4,'h264'])
assert.equal(asset.prompt,meta.prompt)
assert.equal(asset.tags.length,2)
console.log('PASS 01 真实 MP4、分辨率、时长、编码和生成记录')
assert.equal((await a('/assets','POST',form(meta),409)).data.id,id)
const child=(await a('/assets','POST',form({...meta,title:'暖色镜头',parent:id,tags:[t]},alternative))).data.id
assert.equal((await a('/assets/'+child)).data.parent,id)
await a(url,'PUT',{...meta,parent:child},400)
console.log('PASS 02 同账号去重、衍生来源和循环检查')
const query=new URLSearchParams({q:'参考',project:p,tool:'本地',min:4,max:4,sort:'title',size:24})
query.append('tags',t);query.append('tags',t2)
assert.deepEqual((await a('/assets?'+query)).data.items.map(x=>x.id),[id])
assert.equal((await a('/assets?page=2')).data.items.length,0)
await a('/assets?min=5&max=1','GET',null,400)
console.log('PASS 03 组合检索、多标签、时长端点、排序和分页')
const {cookie}=await a('/auth/me')
const cover=await fetch(base+url+'/cover',{headers:{Cookie:cookie}})
assert.equal(cover.status,200)
assert.match(cover.headers.get('content-type'),/image\/jpeg/)
assert.equal(Buffer.from(await cover.arrayBuffer()).readUInt16BE(0),0xffd8)
const raw=await fetch(base+url+'/media?download=true',{headers:{Cookie:cookie}})
assert.match(raw.headers.get('content-disposition'),/attachment/)
const hash=x=>createHash('sha256').update(x).digest('hex')
assert.equal(hash(Buffer.from(await raw.arrayBuffer())),hash(sample))
const range=await fetch(base+url+'/media',{headers:{Cookie:cookie,Range:'bytes=0-99'}})
assert.equal(range.status,206);assert.equal((await range.arrayBuffer()).byteLength,100)
console.log('PASS 04 播放分段与下载原文件摘要')
await b(url,'GET',null,404);await b(url+'/media','GET',null,404);await b(url+'/media?download=true','GET',null,404)
await b(url+'/cover','GET',null,404)
await b(url,'PUT',meta,404);await b(url,'DELETE',null,404)
await b('/assets','POST',form(meta),400)
assert.equal((await b('/stats')).data.total,0)
const second=(await b('/assets','POST',form({title:'本人校准片'}))).data.id
assert.ok(second!==id)
console.log('PASS 05 两账号间的文件、详情、项目和修改权限')
assert.equal((await a('/stats')).data.total,2)
assert.equal(Number((await a('/stats')).data.bytes),sample.length+alternative.length)
await a('/tags/'+t2,'PUT',{name:'色卡'})
assert.ok((await a(url)).data.tags.some(t=>t.name==='色卡'))
await a('/tags/'+t2,'DELETE')
assert.equal((await a(url)).data.tags.length,1)
await a('/projects/'+p,'DELETE')
assert.equal((await a('/assets?project=0')).data.total,2)
console.log('PASS 06 重命名、解除标签和项目删除后转入未归档')
for(const [buffer,name,code] of [[Buffer.from('invalid'),'bad.mp4',415],[Buffer.alloc(0),'empty.mp4',400],[sample,'wrong.txt',415]]) {
  await a('/assets','POST',form({title:'无效样本'},buffer,name),code)
}
await a('/assets','POST',form({title:'  '}),400)
if(process.env.TEST_LARGE==='1') await a('/assets','POST',form({title:'超限视频'},Buffer.alloc(200*1024*1024+1)),413)
assert.equal((await a('/stats')).data.total,2)
console.log('PASS 07 拒绝伪装、空文件、错误扩展名和空白标题')
await a(url,'DELETE')
assert.equal((await a('/assets/'+child)).data.parent,null)
await a('/assets/'+child,'DELETE');await b('/assets/'+second,'DELETE')
await a(url+'/media','GET',null,404)
assert.equal((await a('/stats')).data.total,0)
assert.equal(Number((await a('/stats')).data.bytes),0)
await a('/auth/logout','POST');await a('/auth/me','GET',null,401)
console.log('PASS 08 删除、容量统计与退出登录')
