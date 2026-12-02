import {execFileSync} from 'node:child_process'
import {randomUUID} from 'node:crypto'
import assert from 'node:assert/strict'
// Use a dedicated test database. API_URL and MYSQL_PORT must point to the same instance.
const base=process.env.API_URL || 'http://127.0.0.1:8080/api'
if (!['localhost','127.0.0.1','[::1]'].includes(new URL(base).hostname)) throw Error('仅支持本机测试实例')
const mysql=process.env.MYSQL_CLIENT || 'mysql'
const sql=q=>execFileSync(mysql,['--protocol=TCP','-h','127.0.0.1','-P',process.env.MYSQL_PORT || '3306','-u',process.env.DB_USER || 'frame','-D',process.env.MYSQL_DATABASE || 'frame_library','--default-character-set=utf8mb4','-e',q])
const accounts=[]
const run=randomUUID().replaceAll('-','')
async function call(path,method,body,cookie='') {
 const res=await fetch(base+path,{method,headers:{Cookie:cookie,'Content-Type':'application/json','X-Frame-Request':'1'},body:body?JSON.stringify(body):undefined})
 assert.equal(res.status,200)
 return {value:(await res.json()).data,cookie:res.headers.get('set-cookie')?.split(';')[0]}
}
try {
 for(let i=0;i<10;i++){
   const username='load_'+run.slice(0,16)+'_'+i
   const cred={username,password:randomUUID()}
   await call('/auth/register','POST',cred)
   const login=await call('/auth/login','POST',cred)
   const id=login.value.id
   assert.ok(Number.isSafeInteger(id) && id>0)
   accounts.push({id,cookie:login.cookie,username})
   const check=execFileSync(mysql,['--protocol=TCP','-h','127.0.0.1','-P',process.env.MYSQL_PORT || '3306','-u',process.env.DB_USER || 'frame','-D',process.env.MYSQL_DATABASE || 'frame_library','-N','-e',"SELECT COUNT(*) FROM users WHERE id="+id+" AND username='"+username+"'"],{encoding:'utf8'}).trim()
   assert.equal(check,'1','API 与 SQL 客户端必须连接同一测试库')
   sql("INSERT INTO assets(owner,title,description,original_name,storage_key,digest,bytes,seconds,width,height,codec) WITH RECURSIVE seq AS (SELECT 1 n UNION ALL SELECT n+1 FROM seq WHERE n<100) SELECT "+id+",CONCAT('Perf-',n),'metadata only','sample.mp4',CONCAT('perf-',"+id+",'-',n),SHA2(CONCAT('perf-',"+id+",'-',n),256),1,4,640,360,'h264' FROM seq")
 }
 const samples=[]
 async function query(account){
   const start=performance.now()
   const {value}=await call('/assets?q=Perf-&min=4&max=4','GET',undefined,account.cookie)
   assert.equal(value.total,100);assert.equal(value.items.length,12)
   return performance.now()-start
 }
 await Promise.all(accounts.map(query))
 await Promise.all(accounts.map(async account=>{for(let i=0;i<10;i++)samples.push(await query(account))}))
 samples.sort((a,b)=>a-b)
 console.log(JSON.stringify({rows:1000,users:10,requests:samples.length,median_ms:samples[49],p95_ms:samples[94],max_ms:samples.at(-1)}))
} finally {
 for(const {id,username} of accounts){
   sql("START TRANSACTION; DELETE a FROM assets a JOIN users u ON u.id=a.owner WHERE u.id="+id+" AND u.username='"+username+"' AND a.storage_key LIKE 'perf-%'; DELETE FROM users WHERE id="+id+" AND username='"+username+"'; COMMIT;")
 }
}
