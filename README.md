# 帧库 · AI 生成视频素材管理仓库

个人创作者可以在同一处保存视频、生成参数和项目归属。素材库用真实视频首帧展示镜头，打开详情可以播放原片、查看提示词、回到来源素材或下载原文件。

![桌面素材库](docs/images/素材库.png)

## 本地运行

运行环境为 Java 17、Maven 3.9、MySQL 8、Node.js 22.12+ 或 24，以及含 ffprobe 和 ffmpeg 的 FFmpeg 工具集。后端使用 Spring Boot 3、Spring Security、MyBatis，前端使用 Vue 3、Vite、Element Plus。下面使用 PowerShell 命令，起点为仓库根目录。

**1. 准备数据库。** 在本机 MySQL 中用有建库权限的账号执行以下 SQL。请自行设置专用数据库密码。应用启动时会根据 `backend/src/main/resources/schema.sql` 创建表；所有授权仅用于这个课程库。

```sql
CREATE DATABASE frame_library CHARACTER SET utf8mb4;
CREATE USER 'frame'@'127.0.0.1' IDENTIFIED BY '替换为自己的数据库密码';
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, REFERENCES ON frame_library.* TO 'frame'@'127.0.0.1';
```

**2. 启动后端。** 保持终端打开。默认监听本机 8080，视频存放在后端目录下的 `storage/`。演示配置会初始化示范账号，普通配置只开放自行注册。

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

**3. 启动前端。** 在第二个终端执行以下命令，打开 Vite 输出的本机地址（默认 5173）。开发代理将 `/api` 转发到后端，浏览器在同一来源登录、预览和下载。如果改变后端端口，请在启动 Vite 前设置 `VIDEO_API` 为对应的后端地址。

```powershell
cd frontend
npm ci
npm run dev
```

**4. 导入演示镜头。** 在仓库根目录的第三个终端执行下列命令，然后以 **studio_demo / FrameDemo2026** 登录。脚本通过正常的上传接口导入三段本地合成的 H.264 山景，建立项目、标签和来源关系。可以重复执行。独立注册的账号首次进入时素材库为空。

```powershell
node demo/import.mjs
```

## 演示与验证

1. 点击“暮色漫过山脊”，播放并拖动进度条，复制提示词或下载原文件。
2. 搜索“蓝绿色”，打开“蓝调时刻”，点击“打开来源素材”查看原始镜头。
3. 导入 `demo/monitor.mp4` 并归档，再次上传它，检查重复提示。统计页显示当前账号可用素材数量、原视频大小与项目分布。
4. 创建新账号检查用户隔离。桌面与移动端支持同一组功能。
5. 从仓库根目录执行 `node tests/acceptance.mjs` 可运行八组接口验收。请使用测试数据库，脚本会新建两个独立的临时测试账号；正常结束时会清除本轮素材。可设置 `TEST_LARGE=1` 增加 200 MiB 边界外一字节的上传测试，两个脚本均可通过 `API_URL` 指向其他本机后端（包含 `/api`）。
6. 执行 `npm run build` 可生成前端静态产物。在正式环境中将静态文件与 `/api` 反向代理放在同一个站点。

交互式接口文档位于 [Swagger UI](http://127.0.0.1:8080/api/docs)，机器可读定义位于 [OpenAPI](http://127.0.0.1:8080/api/openapi)。接口采用 HttpOnly 会话 Cookie，所有写入请求需要 `X-Frame-Request: 1`。带登录态的调用示例见验收脚本。

## 课程材料

- [需求分析](2024337621128_郑子渲_需求分析.md) 和 [Word 文档](2024337621128_郑子渲_需求分析.docx)
- [课程设计选题设计文档](docs/课程设计选题设计文档.md)
- [验收记录与界面截图](docs/验收记录.md)
- [数据库建表脚本](backend/src/main/resources/schema.sql) 和 [演示数据脚本](backend/src/main/resources/demo-data.sql)

## AI 使用记录

Codex 协助整理需求、实现前后端、制作程序化演示样片并执行联调。项目负责人确认选题已通过审核，指定优先看镜头画面、打开详情后再看提示词。测试使用真实 MySQL、FFmpeg 和 Chrome；样片的“提示词”记载画面设计意图。视频管理功能独立于外部模型服务。
