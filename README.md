# 帧库 · AI 生成视频素材管理仓库

从 ComfyUI 生成一批视频后，怎么找到想用的镜头，查回当时的提示词，再交给剪辑软件？帧库把原片、生成记录和项目放在一起。可以按首帧挑选，也可以向本地知识库提问，从回答里的引用直接打开素材。

![按视频首帧浏览素材库](docs/images/素材库.png)

## 选一种使用方式

| 想做什么 | 需要启动的组件 | 从哪里开始 |
| --- | --- | --- |
| 播放、搜索、下载视频，管理项目、标签和来源关系 | MySQL、Java 后端、Vue 前端、FFmpeg | [运行素材库](#本地运行)，可导入三段演示视频 |
| 自动接收 ComfyUI 输出，把视频交给 Premiere Pro 或把音轨送到 Audition | 基础素材库 + Windows 工作台服务 | [配置专用账号与输出目录](#windows-创作工作台) |
| 管理向量索引，按提示词、模型或项目查找素材 | 基础素材库 + 本地知识库服务 | [配置本地 RAG 问答](#本地素材知识库)，沿用工作台配置 |

基础素材库可以独立使用。知识库按当前登录账号检索，只有自动入库和 Adobe 交接需要登录工作台专用账号。

<details>
<summary>查看素材详情与移动端界面</summary>

![素材详情与生成记录](docs/images/素材详情.png)

<img src="docs/images/移动端.png" alt="移动端素材库" width="320">

</details>

## 本地运行

运行环境为 Java 17、Maven 3.9、MySQL 8、Node.js 22.12+ 或 24，以及含 ffprobe 和 ffmpeg 的 FFmpeg 工具集。后端使用 Spring Boot 3、Spring Security、MyBatis，前端使用 Vue 3、Vite、Element Plus。以下命令使用 PowerShell，每个新终端从仓库根目录开始。需要接入工作台时建议直接使用 Node.js 24。

**1. 准备数据库。** 在本机 MySQL 中用有建库权限的账号执行以下 SQL。请自行设置专用数据库密码。应用启动时会根据 `backend/src/main/resources/schema.sql` 创建表。所有授权仅用于这个课程库。

```sql
CREATE DATABASE frame_library CHARACTER SET utf8mb4;
CREATE USER 'frame'@'127.0.0.1' IDENTIFIED BY '替换为自己的数据库密码';
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, REFERENCES ON frame_library.* TO 'frame'@'127.0.0.1';
```

**2. 启动后端。** 保持终端打开。默认监听本机 8080，视频存放在后端目录下的 `storage/`。下方启用了演示账号，仅供本机体验。使用自己的素材时，跳过设置 `SPRING_PROFILES_ACTIVE` 的一行和第 4 步，自行注册账号。

```powershell
cd backend
$env:DB_USER = 'frame'
$env:DB_PASSWORD = Read-Host '输入课程数据库密码'
$env:JWT_SECRET = [guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N')
$env:SPRING_PROFILES_ACTIVE = 'demo'
mvn package
java -jar target/library-1.0.0.jar
```

如果 FFmpeg 未加入 PATH，可在启动前分别设置 `FFPROBE`、`FFMPEG` 为可执行文件绝对路径。可通过 `DB_URL`、`MEDIA_DIR` 和 `PORT` 修改数据库连接、文件目录和 API 端口。重启后如需沿用登录会话，请从本地私有配置载入同一个 JWT 密钥。在 HTTPS 部署时设置 `HTTPS_COOKIE=true`。

**3. 启动前端。** 在第二个终端执行以下命令，打开 Vite 输出的本机地址（默认 [127.0.0.1:5173](http://127.0.0.1:5173/)）。开发代理将 `/api` 转发到后端，浏览器在同一来源登录、预览和下载。如果改变后端端口，请在启动 Vite 前设置 `VIDEO_API` 为对应的后端地址。

```powershell
cd frontend
npm ci
npm run dev
```

**4. 导入演示镜头。** 在仓库根目录的第三个终端执行下列命令，然后以 **studio_demo / FrameDemo2026** 登录。脚本通过正常的上传接口导入三段本地合成的 H.264 山景，建立项目、标签和来源关系。可以重复执行。独立注册的账号首次进入时素材库为空。

```powershell
node demo/import.mjs
```

## Windows 创作工作台

启动后登录配置中的专用账号，即可在素材库顶部查看“ComfyUI 自动入库”。展开可查看输出目录、扫描时间、最近处理的文件和失败原因。其他账号可继续使用原有素材库。

- **打开与暂停。** 运行下方启动脚本。专用账号的页面每 6 秒发送一次请求，服务每 4 秒扫描一次。关闭全部工作台页面或退出账号后约 90 秒暂停扫描，重新打开时补扫。无需操作 Windows 登录启动项。
- **自动入库。** 递归检查 ComfyUI 输出目录中不超过 200 MiB 的 MP4，文件和同名 JSON 连续稳定 8 秒后再读取。原视频保留在 ComfyUI 输出目录。按用户和 SHA-256 去重，已处理的来源记录写入本地 inbox.json。删除帧库中的素材后，同一份未改动的来源文件不会在下次扫描时重新导入。
- **生成信息。** 可识别嵌入视频的 workflow、prompt、部分 comment 元数据与同名 JSON。支持直接写入提示词的 Seedance 节点和常见正负提示词连线。详情页可下载可用的工作流、执行图或任务记录。单份 JSON 最大 2 MiB。只有任务记录时，界面显示源文件实际提供的信息。
- **送到 Premiere Pro。** 在素材详情底部生成并校验 MP4 工作副本，启动 PR 并在资源管理器定位副本。将选中文件拖入当前项目面板。后续剪辑时保留该文件，便于项目继续链接素材。
- **提取音轨到 Audition。** 提取第一条音轨，转换为 48 kHz、24 位 PCM WAV，在 AU 中打开。每次交接都创建独立目录，无音轨时界面提示原因。

### 配置与复现

先按上节启动基础素材库，保持前后端运行。以下配置使用 Windows PowerShell 和 Node.js 24。将示例中的路径换成本机绝对路径，确认 `output` 指向希望导入的目录。**首次登录专用账号时也会扫描目录中已有的 MP4。**

在仓库外创建工作目录，将下面的 JSON 保存为 `D:/FrameStudio/config.json`。若 Vite 分配了其他端口，同步修改 `site`。若调整工作台的 `port`，启动 Vite 前设置 `FRAME_STUDIO_URL` 为对应的本机 HTTP 地址。

```powershell
New-Item -ItemType Directory -Force D:/FrameStudio
```

```json
{
  "username": "creator",
  "api": "http://127.0.0.1:8080/api",
  "site": "http://127.0.0.1:5173/",
  "port": 18477,
  "state": "D:/FrameStudio",
  "exports": "D:/FrameStudio/exports",
  "output": "D:/ComfyUI/output",
  "python": "D:/Python313/python.exe",
  "node": "D:/node/node.exe",
  "ffprobe": "D:/ffmpeg/bin/ffprobe.exe",
  "ffmpeg": "D:/ffmpeg/bin/ffmpeg.exe",
  "premiere": "D:/pr/Adobe Premiere Pro 2025/Adobe Premiere Pro.exe",
  "audition": "D:/au/Adobe Audition 2025/Adobe Audition.exe"
}
```

首次启动时将 `username` 设为未注册的用户名，在仓库根目录执行初始化。启动器会生成随机密码，并使用当前 Windows 用户的 DPAPI 加密保存。

```powershell
powershell.exe -NoProfile -File studio/Start-Studio.ps1 -Config D:/FrameStudio/config.json -Initialize
```

视频、生成记录、手工导出的交接文件和账号凭据均保存在本机。备份工作台时一并保存数据库、媒体目录与导入记录。

日常启动和查看账号信息分别使用以下命令。第二条会在终端显示明文密码，请勿分享终端截图。

```powershell
powershell.exe -NoProfile -File studio/Start-Studio.ps1 -Config D:/FrameStudio/config.json
powershell.exe -NoProfile -File studio/Start-Studio.ps1 -Config D:/FrameStudio/config.json -LoginInfo
```

上面的配置只启动辅助服务。若需脚本同时启动 MySQL、Java 和 Vite，可按 [Start-Studio.ps1](studio/Start-Studio.ps1) 的 `runtime` 分支配置本机环境，先完成后端打包和前端依赖安装。请将密码、密钥、索引和媒体文件保存在仓库外。

## 本地素材知识库

打开侧栏的「知识库」，试着问「哪些镜头的提示词提到了夕阳和远山？」。按 **Ctrl + Enter** 提交，点击回答下方的编号标题播放原片，展开「检索片段」核对原文。相似度表示文本与问题的相关程度，不能用来判断回答是否正确。

| 操作 | 实际效果 |
| --- | --- |
| 打开知识库、点击「同步」或提交问题 | 读取当前账号的素材详情，按摘要更新发生变化的内容，移除已删除素材的索引 |
| 按标题查找 | 查看已索引素材及各自的片段数，点击标题打开详情 |
| 全部重建 | 重新计算当前账号全部向量，素材较多时需要更长时间 |

**检索范围**包括标题、项目、标签、说明、来源、提示词、模型、种子、日期和媒体参数。视频画面与对白尚未参与索引。比如画面里有夕阳，但文字记录里没有相关描述，检索就可能漏掉这个镜头。

[检索服务](knowledge/server.py) 使用 BGE 中文模型生成 512 维向量，每个账号独立保存一个 `knowledge-<用户编号>.sqlite` 文件。sqlite-vec 按余弦相似度检索，明确的英文模型名和文件编号优先匹配原文。每次最多选取 3 段素材，每段最多 2 个片段。[本地生成程序](knowledge/generate.mjs) 调用 Qwen2.5-0.5B 整理回答。模型不可用或引用检查未通过时，页面显示原文摘录。

### Windows 环境复现

先完成工作台初始化，确保 `$state` 与配置中的 `state` 一致。以下 PowerShell 示例从项目根目录运行，按本机情况调整路径。使用 Python 3.13、Node 24 和 Windows x64。在工作台配置中把 python 字段设为 python.exe 的绝对路径。

```powershell
$state='D:/FrameStudio'
python -m pip install --target "$state/python-libs" sqlite-vec==0.1.9 onnxruntime==1.32.0 tokenizers==0.23.3 numpy==2.5.5
npm install --prefix "$state/llm" --omit=optional --ignore-scripts node-llama-cpp@3.22.4 @node-llama-cpp/win-x64@3.22.4
New-Item -ItemType Directory -Force "$state/models"
$repo='https://modelscope.cn/models'
curl.exe -fL "$repo/Xenova/bge-small-zh-v1.5/resolve/master/tokenizer.json" -o "$state/models/tokenizer.json"
curl.exe -fL "$repo/Xenova/bge-small-zh-v1.5/resolve/master/onnx/model_quantized.onnx" -o "$state/models/model_quantized.onnx"
curl.exe -fL "$repo/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/master/qwen2.5-0.5b-instruct-q4_k_m.gguf" -o "$state/models/qwen2.5-0.5b-instruct-q4_k_m.gguf"
powershell.exe -NoProfile -File studio/Start-Studio.ps1 -Config "$state/config.json"
```

启动器检测到 `state/python-libs` 后会尝试启动知识库。若启动失败，检查工作目录的 `knowledge.err`，确认 Python 版本、依赖和模型文件路径。

## 服务与接口

以下为手动启动时的默认端口。浏览器通过 [Vite 代理](frontend/vite.config.js) 访问各服务，工作台实际端口以本机配置为准。

| 服务 | 本机端口 | 请求路径 |
| --- | --- | --- |
| Vue 前端 | 5173 | `/` |
| Spring Boot 后端 | 8080 | 其余 `/api` 请求 |
| Node.js 工作台 | 18477 | `/api/studio/` |
| Python 知识库 | 18478 | `/api/knowledge/` |

知识库的 `sync`、`rebuild`、`ask` 均使用 POST，沿用帧库 Cookie 和 `X-Frame-Request: 1` 请求头。`ask` 接收 JSON 字段 `question`（1～300 字），返回 `answer`、`mode`、`sources` 和索引统计。

## 演示与验证

1. 点击“暮色漫过山脊”，播放并拖动进度条，复制提示词或下载原文件。
2. 搜索“蓝绿色”，打开“蓝调时刻”，点击“打开来源素材”查看原始镜头。
3. 导入 `demo/monitor.mp4` 并归档，再次上传它，检查重复提示。统计页显示当前账号可用素材数量、原视频大小与项目分布。
4. 创建新账号检查用户隔离。桌面与移动端支持同一组功能。
5. 从仓库根目录执行 `node tests/acceptance.mjs` 可运行八组接口验收。请使用测试数据库，脚本会新建两个独立的临时测试账号。正常结束时会清除本轮素材。可设置 `TEST_LARGE=1` 增加 200 MiB 边界外一字节的上传测试，两个脚本均可通过 `API_URL` 指向其他本机后端（包含 `/api`）。
6. 在 `frontend` 目录执行 `npm run build` 可生成前端静态产物。在正式环境中将静态文件与 `/api` 反向代理放在同一个站点。

交互式接口文档位于 [Swagger UI](http://127.0.0.1:8080/api/docs)，机器可读定义位于 [OpenAPI](http://127.0.0.1:8080/api/openapi)。接口采用 HttpOnly 会话 Cookie，所有写入请求需要 `X-Frame-Request: 1`。带登录态的调用示例见验收脚本。

## 课程材料

- [需求分析](2024337621128_郑子渲_需求分析.md) 和 [Word 文档](2024337621128_郑子渲_需求分析.docx)
- [课程设计选题设计文档](docs/课程设计选题设计文档.md)
- [验收记录与界面截图](docs/验收记录.md)
- [数据库建表脚本](backend/src/main/resources/schema.sql) 和 [演示数据脚本](backend/src/main/resources/demo-data.sql)

## AI 使用记录

Codex 协助整理需求、实现前后端、制作程序化演示样片并执行联调。项目负责人确认选题已通过审核，指定优先看镜头画面、打开详情后再看提示词。测试使用真实 MySQL、FFmpeg 和 Chrome；样片的“提示词”记载画面设计意图。视频管理功能独立于外部模型服务。
