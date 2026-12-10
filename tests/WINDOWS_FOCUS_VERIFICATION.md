# P0-WIN 验证记录（2026-12-07）

## 2026-12-10 后台黑色窗口闪现修复

用户报告后台频繁闪出黑色窗口。源码确认console子进程此前未设置无窗口标志；pythonw自身无控制台不能避免其子命令创建新console。这与报告机制一致，但没有读取其它窗口标题/屏幕来断言所有外部弹窗的来源。

统一为tasklist、wevtutil、schtasks、whoami和native CLI派发加入CREATE_NO_WINDOW，不使用shell或隐藏厂商GUI提示，不修改系统任务可见性/权限、浏览器、CT组或日程。真实console子进程API测试确认GetConsoleWindow为空，相关调用参数回归通过，本机合计36项测试通过。没有为复现故意再启动闪窗对照组，未做屏幕抓取。

仅受控重启经目标路径/命令行校验的自身后台pythonw进程，保留已保存原生租约。新版由原当前用户任务运行，心跳和单实例确认；更新前后命令事件序列与lock_until_estimated完全一致，无续锁或CT进程停止。真实用户日程、原生状态和PID只保存在私有诊断。此前状态存在outcome_unknown/degraded，未借本修复宣称真实网页拦截已验证或其它CT问题已解决。

便携候选v0.2.1的SHA256为`18af7792da1dad4a595d6d72d5e1e7b5819205613a50f599c5c79a3b5d9ab5b4`；当前机器已更新源码运行版本，无需再次下载安装。

## 2026-12-09 未运行现场与后台/托盘改进

现场：执行许可仍开启，但正式进程mutex未持有、心跳停在前日晚间、缓存已过期。用户随后明确说明因不知道窗口属于LifeOS而手动关闭；不归因CT网页失效，也不据此推断其它历史故障原因。已先保存私有状态/boot/cache，再只读同步有效新计划并恢复既有授权执行。真实计划/版本/起止、用户SID/路径、事件日志均仅私有目录，不进Git。

随后按用户要求改为独立后台及GUI/托盘，桌面绿色圆环图标为代码生成，未使用外部资产。当前用户计划任务注册成功并XML读回，登录、SessionUnlock、Power-Troubleshooter恢复事件；LeastPrivilege/InteractiveToken、Hidden=false、IgnoreNew、无重试循环。系统Task Scheduler与任务进程可正常停止/停用，未限制系统控制，不需要提权。旧自身Startup入口仅内容匹配后备份移除；未触及CT服务/其它组或其它启动项。

受控交接仅停止经命令行/路径核对的自身控制台进程，未结束CT进程或绕过timer；新后台从原持久租约继续。前后命令事件序列完全一致，无新增start或续锁。当前正式mutex与持续更新状态确认后台运行。首次任务演练在旧实例仍在时按单实例退出；随后正式任务运行。旧界面重启更新图标只影响自身GUI，后台租约不变。

GUI实际元数据验证：Shell_NotifyIcon接受图标、独立UI mutex持有；对自身窗口发送关闭消息后ui-status=IN_TRAY，后台mutex仍持有、命令序列不变；再次启动UI入口通过自身事件唤回同一界面，ui-status=OPEN，未重复启动后台。桌面lnk目标、参数和圆环图标位置已读回。没有读取屏幕、浏览器UI或其它窗口内容；视觉美观及用户实际点击体验仍可由用户反馈，不能把API接受当成截图验收。

新增后台异常固定诊断、退出界面不退出worker、任务权限/触发/schema、图标格式测试，本机合计34项通过。自然登录/解锁/唤醒、长期后台、四种浏览器窗口逐项验证仍未补齐，继续保留NOT RUN；本次当前命令command_accepted也不当作独立网页验证。没有修改真实云端计划、统计或手机工作区。

便携源码候选v0.2.0含独立界面和绿色圆环资产，不含真实配置/凭证；SHA256 `b7dd7422cf79fbc3b6b58ce4629405105abf62b95ddda85db107d34372ffa5f1`。当前桌面与后台使用现有工作区，无需重复安装此包。

## 2026-12-08 当前用户登录启动

用户明确要求设置LifeOS自启并人工确认已关闭CT界面自启动。采用当前用户Windows Startup文件夹，不需要管理员、不创建系统服务或Task Scheduler任务、不改其它启动项/CT/浏览器设置。已安装本程序自身命名的cmd入口，内容指向既有Python与当前工作区。读取当前用户标准Startup路径而不枚举其它启动应用；同名但内容不匹配时不覆盖。移除入口只影响后续登录启动，不绕过native锁。

本机验证：入口文件创建和status读回PASS；从安装的确切cmd入口做一次启动演练，已运行实例的mutex拒绝重复进入，原代理持续运行、没有新增native命令。未重启或注销用户，真正登录启动及重启后实际网页行为NOT RUN。当前用户Kernel-General单条启动事件元数据可读，私有boot基线保存成功；没有把实际启动编号、时间或路径写入公开报告。

增加重启时单调时钟重建：仅确认boot标识改变才使用当前绝对时间恢复旧租约的估计剩余时间，保留pending、不重发start；同一次启动内的时钟漂移/未知启动继续保守hold。新增5项模拟/安装测试，本机合计29项通过。单实例测试改用独立随机测试mutex，以免与真实运行实例互相影响；原正式mutex名称和语义不变。当前代理未因安装而停止或重启。不能用这些测试声称自然重启/后台或浏览器矩阵已验收。

## 2026-12-08 独立授权与实际只读联调

### 后续未启动反馈与调度短测

用户反馈有效新计划中未开启网页拦截。只读检查证实：新计划有效且desired=focus，但正式执行和短测许可仍false、代理mutex未占用，CT界面进程仍在运行。原因是尚未启用正式代理并存在CLI托盘前置条件，不是本次日程发布/同步失败。实际计划起止、版本等只保留私有诊断。

用户确认正常退出CT托盘并明确授权新的1分钟自动调度验证。使用独立合成快照：3秒后开始75秒focus，随后free，不改云端或实际缓存。真实Engine发送一次start/lock1，第20秒尝试锁内stop，随后在估计租约结束时自动stop，进入尾段缺口再进入free；start_count=1、pending=false，无重复续锁。原正式许可保持关闭。命令返回0不是浏览器验证，用户回复“可以”尚不足以逐项记录四窗口、锁内stop和恢复通过；已请求确认测试结果及是否启用当前会话持续执行，未擅自添加自启任务。

用户随后明确要求“开启”。按最新指示启动当前会话的持续调度，execution_approved=true、short_test_accepted=true；short_test_passed仍false，不把未逐项验证的矩阵写成PASS。增加独立许可语义及回归测试，本机24项测试通过。启动后检查本程序单实例mutex已持有、当前desired=focus、真实start命令command_accepted；observed仍unknown，不能宣称真实网页已独立验证。原生锁片段最大30分钟，仍不修改云端日程。用户询问自启含义，本轮没有安装登录自启任务；当前进程的窗口关闭或重启后不会自动重新运行。

用户提供Desktop客户端并在本人选择的Chrome完成Google只读授权，回调成功，凭证由当前用户DPAPI加密保存到AppData私有目录；未复用Android凭证。下载客户端在所有本机worktree共享的私有exclude中忽略，公开.gitignore另补通用client_secret_*.json规则，真实文件不入Git。

授权刷新成功，原交换表Schedule/Focus Modes两格读取成功；正式CLI sync成功，dry-run正确显示缓存过期、desired=invalid，不派发锁定。真实revision、行数、时间和内容仅保留私有目录，不写本报告。无任何Google写操作或真实日程/上传开关修改，两个正式执行开关仍false，无自启任务。

定位到本机代理绕过规则使Sheets直连超时。新增用户显式本地HTTP代理配置，单个Request经HTTPS CONNECT访问固定Google端点、保留目标Host/TLS校验；不更改系统代理/绕过列表，不全局monkeypatch。初始代理Host错误导致HTTP404已修正，并由真实sync验证。代理只接受loopback及显式端口，不接受带用户名密码、路径或外部主机的URL。

新增代理安全回归，当前本机23项测试全部通过。原d697517的22项远端CI成功记录仍保留，新的CI结果另行核对。后续仍需有效新日程、Chrome/Edge四窗口及正式调度/后台实测，不以只读同步成功替代实际拦截验收。

更新便携候选v0.1.1，SHA256 `06eb9ce26da5def39afa278b1d3ddf824767334906309071608998564b16374a`；不包含真实配置/客户端/凭证/缓存。使用旧v0.1.0包不会获得本轮代理修复，应使用新版或当前源码。

以下为2026-12-07初始交付记录；当时尚未授权的历史状态由上述补充取代。

基线afb1193，独立`codex/windows-focus-agent`、`work/windows-focus-agent`工作区。保留root/ui-redesign及sleep-supervision工作区与Android全部未完成任务，不合并main。

交付便携候选包`lifeos-windows-agent-v0.1.0.zip`（本机outputs，不提交二进制），SHA256 `ccf415ae2dde1ecae10464e6b4c3b107ccd0ccb5d8d24fcea991f77bd0487484`；双击doctor.cmd和preview-demo.cmd仅诊断/模拟，不锁定。不是已安装自启的正式服务。

## 环境及依据

本机Python 3.10.9，选择标准库实现以避免新增依赖与管理员安装；依赖声明在windows-agent/requirements.txt。Cold Turkey安装文件版本4.9.0.0，用户确认Free；官方新闻页标示4.9(2)，不把文件版本号推定为某一更新子版本。没有购买Pro、开通试用、安装或重分发CT。官网CLI、定价、条款及Google OAuth/Sheets资料链接见windows-agent/README.md。

既有bridge具有phone/planner写入能力，不直接复用作Windows最小权限只读源。Windows使用独立Desktop OAuth和DPAPI；当前未配置真实桌面client、未借用Android凭证。Google作用域spreadsheets.readonly可读账号全部有权Sheets，不是单文件；代码固定只GET指定文件两格，需要用户明确接受该范围。

## P0-A：实际Windows短测

用户先确认Free；随后由用户自行建立/核对LifeOS专用组，选定两个非必要域名，无Breaks、Continuous。具体真实域名/本机路径/时间日志保存在被忽略的私有work，不入公开报告。用户确认Chrome/Edge官方扩展、全站权限及隐身权限，并正常从托盘Exit。没有computer-use、读屏、浏览正文、历史、标题、路径参数或CT私有数据库读取。

|项目|类型|实际结论|
|---|---|---|
|本机exe及版本|本地元数据|PASS，4.9.0.0|
|Free与组、双浏览器权限|用户人工确认|已确认，非API自动检测|
|界面/托盘原在运行→用户正常Exit|本地进程元数据+用户|已确认，短测后界面进程仍未运行|
|`-start LifeOS -lock 1`|真实CLI|返回0，仅command返回，不单独证明锁定|
|第20秒`-stop LifeOS`|真实CLI|返回0；锁内是否确实拒绝解除未取得独立确认，UNKNOWN|
|第70秒`-stop LifeOS`|真实CLI|返回0；用户确认当前已恢复访问|
|至少一个窗口看到CT拦截页→恢复|用户观察|PASS，用户明确确认；窗口类型未指定|
|Chrome普通、隐身逐项|真实浏览器|NOT RUN/未逐项确认，不以历史CT经验替代|
|Edge普通、InPrivate逐项|真实浏览器|NOT RUN/未逐项确认|
|必要学习网站及已打开页面|真实浏览器|未获得单独确认|
|GUI打开/托盘运行时实际拦截命令|真实CLI|NOT RUN，按官方要求避开，适配器拒绝派发的逻辑用mock验证|
|重复start|真实CLI|NOT RUN，避免重设timer延长实际锁；mock验证不重复|
|timer精确截止/锁内stop拒绝/释放误差|真实观察|未量化；没有公开查询API，不逆向，不伪造|

只发生一次用户明确同意的1分钟短测，没有续锁、杀进程或修改其它组。用户后续表示此前用过CT、应该都行，记为经验信息，未因此触发第二次锁定或把双浏览器各窗口记PASS。A为PARTIAL，正式锁定许可保持关闭。

## P0-B：调度器候选

本机`python -m unittest discover -s tests -v`：22项全部通过（unit/mock及下述受限本机API测试），不是22项真实网页拦截。覆盖绝对起止/到期、free/空档/未知、跨午夜、版本乱序/冲突/取消、假期截断和通宵不取消显式任务、30分钟分片、重复轮询不续锁、取整与尾段、迟到/睡眠跨过边界、持久意图重启、时钟漂移、CLI失败、磁盘失败不派发、native成功仍unknown。

原子缓存、Windows单实例mutex、DPAPI假凭证加解密在本机运行通过；没有读取用户真实凭证。模拟时钟及适配器不调用CT。doctor在本机正确识别安装及文件版本，不能自动确认Free/组/扩展。两个dry-run分别在虚构09:05返回focus、10:05返回free，observed均unknown。正式run默认拒绝启用，未创建当前用户登录/恢复任务。

调度候选采用每秒当前时间重算、原生单次最多30分钟、向下取整且预留10秒派发余量，剩余不足70秒标记尾段缺口。不发布过期/撤权后的新锁；已经发出的native timer无法保证立即解除。时钟漂移/重启时钟不一致进入hold，不自动猜测或续锁。真实Windows挂起恢复、重启、长段续锁竞态、长期后台与自启动均NOT RUN。

源码d697517的[GitHub Windows CI](https://github.com/Walnut0v0/lifeos/actions/runs/47839342275)已核对unit job及测试/模拟步骤全部success；这是远端模拟与Windows API测试通过，不代表真实浏览器或Google联调通过。

## P0-C：Google只读源候选

mock验证GET batchGet仅Schedule!A2与Focus Modes!A2，未调用写端点；桌面OAuth PKCE/state/loopback流程通过本机回环模拟、DPAPI加密refresh假token通过。请求及回调均用假数据，不连接Google或真实表。刷新失败仅保留未过期缓存，解析/版本冲突拒绝新快照。异常消息不打印服务器响应、表ID、标题或token。

真实Desktop OAuth注册/授权、独立测试表读回、用户同意后的真实表只读接入、真实任务预览与正式调度均NOT RUN。缺独立桌面client和本人授权，不能用Android的OAuth替代。此为实现候选而非已连通Google，更未开启正式执行；不改A2/表头/自动化/模式/统计/手机状态表。

## 保留问题及下一步

1. 先补齐双浏览器四种窗口、必要网站与锁内stop实测，再决定是否正式启用。未验证时配置两个开关均false。
2. 由用户建立独立Desktop OAuth，接受实际只读范围后，先测试表再真实表。若要求文件级授权，需要后续Picker流程，不能宣称输入ID即授权。
3. CT没有公开状态查询，observed保持unknown，last_verified_at为空；没有自动验证“健康拦截”。尾段缺口和不可即时撤销的旧锁是明确限制。
4. 当前保守clock_hold需人工核对后恢复；无自启安装器，不暗中注册任务。正式启用之前还需完成上述自然场景实测。插件fallback不部署；现有短测尚不能认定Free CLI失败，暂不推进P2。
5. Android旧P0、睡眠/晨间、离线补充计划验收全部保留，未在本轮测试或宣告修复。
