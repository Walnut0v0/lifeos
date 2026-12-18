# Windows 专注代理（P0-WIN 候选）

## 后台子命令无窗口修复（2026-12-10）

pythonw不显示主控制台，但其启动的console工具仍可能创建独立黑框。后台的tasklist、wevtutil、schtasks、whoami及native CLI派发统一设置Windows CREATE_NO_WINDOW；输出仍通过管道读取，不显示控制台。该标志只针对console子进程，不隐藏系统任务/进程或厂商GUI安全提示，也不改变CT撤权/系统最终控制。依据[Microsoft进程创建标志](https://learn.microsoft.com/en-us/windows/win32/procthread/process-creation-flags)。

已更新当前后台进程，保留原native租约和命令意图，无重复start。36项本机测试通过，其中真实启动的console测试进程GetConsoleWindow返回空句柄，另外检查native/进程检测/启动事件查询均携带该标志；不是通过读取屏幕或其它窗口做验证。桌面/托盘界面继续按用户操作显示，后台不依赖可见控制台。

## 2026-12-09 桌面界面、托盘与后台运行

用户确认此前误关控制台，并授权改为关闭界面仍运行的程序。现分成后台调度和独立界面，桌面LifeOS快捷方式使用绿色圆环图标；关闭窗口或“收起到托盘”只收起界面，点击托盘或再开桌面快捷方式会恢复同一界面。“退出界面（后台继续）”仅关闭界面/托盘，不取消专注或停止后台。

后台由当前用户计划任务`LifeOS Windows Focus Agent`启动，登录、解锁、系统恢复事件触发检查；任务设置Hidden=false、LeastPrivilege、InteractiveToken、IgnoreNew，不需要管理员、不隐藏系统进程、不无限重启，不绕过用户在Task Scheduler停用/删除的控制。使用pythonw仅为去掉控制台依赖，任务和进程仍可正常查看及停止；当前用户登录会话外不运行。旧Startup目录的控制台入口已核对并移除。

管理登录启动：

```powershell
python -m lifeos_win.task_startup status
python -m lifeos_win.task_startup install
python -m lifeos_win.task_startup remove
```

也可在Windows任务计划程序中停用/删除上述名称的自身任务。移除自启不会停止现有进程，也不能撤销已生效native timer；卸载前确认计时到期后正常停用LifeOS组。旧startup模块命令兼容查询和管理新入口。桌面快捷方式指向`pythonw -m lifeos_win.ui`，工作目录为此目录，图标为assets/green-ring.ico；后台任务指向`pythonw -m lifeos_win.background`。实际配置/凭证/状态都在AppData，切勿进Git。

关闭UI、托盘恢复、桌面再开、后台单实例及租约不重复已通过本机受限测试；真正自然重启/唤醒触发仍待后续实际使用验证。lifecycle.json只记后台入口/退出/异常类型固定字段，不记异常正文或栈；退出原因不会再只留在消失的控制台。没有浏览内容、标题、Cookie、其它应用状态采集。

以下为此前迭代记录，当前桌面/启动方式以上述说明为准。

Python 3.10+，仅标准库，无第三方运行依赖。使用本机合法Cold Turkey；不下载或分发厂商程序，不购买/启动Pro试用。实际短测和已知缺口见[验证报告](../tests/WINDOWS_FOCUS_VERIFICATION.md)。这是默认不启用的候选；2026-12-08已完成独立Windows授权及原交换表只读联调，读取时计划已过期，正确放行，全天后台验收仍待完成。

### 晨间与夜间网站限制

经用户授权后，在本机私有配置中设置 `"sleep_supervision_enabled": true`。同一个 LifeOS 拦截组也在周一、周三当晚 23:15 起、其他晚间 24:00 起至 06:00 生效。晨间从 06:00 到当天第一条有效日程开始（自由安排也算），无有效日程采用 12:00 结束的默认窗口。有效有期假期和通宵例外按协议处理。快照过期时，普通专注与旧例外失效，已授权的本地默认窗口仍执行。手机暂停、配额和本机补充专注未接入此电脑功能。

新增网站由用户打开 Cold Turkey 的 Blocks → LifeOS → Websites，输入域名并点 Add，然后保存和正常退出托盘界面。[官方用户指南](https://getcoldturkey.com/support/user-guide/)说明了编辑列表与 CLI 的使用方式。正式代理仍仅调用现有组的启动、停止与有限时长计时命令。

解压便携包后可双击`doctor.cmd`查看本机诊断，或`preview-demo.cmd`查看虚构专注/休息结果；这两个入口均不会锁定。正式运行须按下方步骤准备独立授权并完成验收。

## 先查看和模拟

在本目录打开终端：

```powershell
python -m lifeos_win doctor
python -m unittest discover -s tests -v
python -m lifeos_win dry-run --home examples --plan examples/plan.json --at 2026-12-07T09:05:00+08:00
python -m lifeos_win dry-run --home examples --plan examples/plan.json --at 2026-12-07T10:05:00+08:00
```

doctor只读取指定程序存在性及文件版本；Free/Pro、组内容、扩展及托盘状态需人工核对，不能伪装自动检测。模拟计划全部虚构，不写真实表、不调用Cold Turkey。`--at`只用于模拟，不改系统时钟。时区限制为现有协议使用的UTC+8区域，不擅自解释其它时区。

## 实际准备与短测

1. 用户在CT的Blocks新建独立`LifeOS`组，Continuous、无Breaks、只加自己确认的非必要域名，不改其它组。保持组关闭；不加`*.*`、系统应用或管理工具。
2. Chrome/Edge官方扩展均需启用、On all sites、Incognito/InPrivate权限；缺扩展可能误关整个浏览器。正常学习网站要同时验证。此前要求不使用computer-use，界面步骤由用户本人完成。
3. 用户正常关闭CT窗口，再从托盘Exit。适配器发现界面/托盘进程时拒绝派发，不强杀任何CT进程。系统服务继续由厂商管理。
4. 仅经同意做1分钟锁定。官方命令为`"C:\Program Files\Cold Turkey\Cold Turkey Blocker.exe" -start "LifeOS" -lock 1`。锁内`-stop "LifeOS"`应无法解除，但退出码无法验证这个行为。到期后显式stop并观察恢复；不重复start测试，以免重设timer导致续锁。

本次短测已经结束并发出清理命令，不需要用户再执行上述命令。Windows文件版本4.9.0.0；Free由用户确认。至少一个窗口拦截→恢复已由用户确认，其余窗口及锁内stop没有逐项确认。因此正式执行仍关闭。

## 接入Google（独立Windows授权）

默认私有目录为`%LOCALAPPDATA%\LifeOSWindows`；可用`--home`指定其它用户私有目录。不要把配置、缓存、日志、token放进Git。

1. 把`config.example.json`复制到私有目录并命名`config.json`；填写用户指定表ID，逐项审阅`mapping`。映射是模式→LifeOS网页组，不能用Android应用白名单代替。两个执行开关先保持false。
2. 在用户自己的Google项目中创建**独立Desktop app OAuth client**，启用Sheets API，将下载的客户端文件存为私有目录的`desktop-client.json`。不需要复用Android client、手机token、服务账号或付费试用。客户端文件含配置，不能进仓库。
3. `python -m lifeos_win login`会先解释并要求输入READONLY，再打开系统浏览器，由用户本人授权。请求的`spreadsheets.readonly`可读取该账号有权访问的所有Sheets，**不是单文件权限**；程序仅GET指定表的Schedule A2及Focus Modes A2。如果不接受该范围，先停止，后续另做Picker/文件级授权；输入ID本身不会授予drive.file文件权限。
4. OAuth采用loopback回调、state、PKCE；刷新凭证使用当前Windows用户DPAPI加密。不存在Android凭证复用；无需电脑代理读取浏览内容。授权错误仅报固定状态，不打印响应或token。
5. 先用模拟数据/独立测试表验证，再执行`python -m lifeos_win sync`及`python -m lifeos_win dry-run`。sync只有GET，绝不写A2、表头、模式、统计或手机Sync State。真实私有表需用户确认后再配置读取；用户提供Desktop客户端并本人授权后的实际只读联调结果见下段。

后续联调补充（2026-12-08）：用户已提供独立Desktop客户端并本人授权，已读取原交换表两格；当时缓存计划已过期，正确放行。真实内容仅存用户私有目录，不进入仓库。若本机代理绕过规则导致Sheets直连超时，可在私有config.json增加`"proxy_url":"http://127.0.0.1:端口"`，使用用户已有本地HTTP代理的HTTPS CONNECT；不改全局代理，不接受外部代理或带账号密码URL，不跳过TLS校验。

如果界面显示 Google 授权已失效，在 Windows 代理目录运行 `python -m lifeos_win login --url`，输入 `READONLY`，并在常用浏览器打开打印的链接。用有权访问交换表的账号同意只读授权。后台会检测到新凭证并立即同步。授权失效期间，只执行仍有效的现有缓存。Google Cloud 中外部应用处于 [Testing 状态](https://developers.google.com/identity/protocols/oauth2#expiration)时，Sheets 刷新凭证通常七天到期。若确实处于 Testing，核对发布设置前由用户决定是否调整。

现有bridge只有phone/planner两个具有额外读写能力的角色，不能当作最小权限Windows只读凭证直接复用。本轮实现独立Sheets只读源，不改bridge或真实自动化。

## 正式执行、停止和卸载

仅在短测完整验收、真实计划预览及用户同意后，才由用户把私有配置中的`short_test_passed`、`execution_approved`设为true，并运行：

```powershell
python -m lifeos_win run --execute
```

默认配置不启用；本机后续状态见下一段。CLI无状态查询，程序始终把native成功记作`command_accepted`，observed仍unknown；不能把它等同于拦截生效。终端显示状态变化，私有state保存最近128条固定命令事件，不含域名、标题或浏览记录。没有后台隐藏服务、浏览抓取、遥测或自启任务。

2026-12-08用户在真实自动调度短测后明确要求开启，已启用当前会话持续运行。记录`short_test_accepted=true`表示用户接受本次短测并要求执行；完整矩阵未逐项验收时`short_test_passed`仍保持false。运行需要`--execute`及`execution_approved=true`，并要求两个短测标记之一明确为true，不能仅启动程序就绕过许可。登录自启需另行授权，当前未配置。CT的Settings→Preferences→Open on startup仅控制界面/托盘；建议关闭以满足CLI条件，不禁用厂商后台服务。正常打开CT改设置后需关闭窗口并从托盘Exit；原生timer不因界面退出而取消。

- 最大原生锁片段30分钟，剩余时间向下取整并预留10秒命令调度余量；尾段不足70秒不新锁，明确标记保护缺口。先存命令意图再派发；锁未到期绝不轮询续锁。超时不杀厂商程序，可能已生效的命令保守等待其截止时间。
- 更高版本取消/缩短/假期立即更新desired，不再续锁；旧timer不能缩短，显示lock_until_estimated，不能承诺即时放行。只stop LifeOS组，不绕过保护。
- 单实例、原子缓存、串行命令和指数退避。重启恢复不重发pending start；检测到时钟漂移超过5秒时暂缓派发。稳定至少10秒后，必须重新成功读取并接受有效日程，且本机时间与该次 Google Sheets HTTPS 响应时间相差不超过5秒，才会自动复核当下时段。网络、时间或日程仍异常时继续等待。已有计时同时检查原单调时钟截止和估计的日历截止，均到期才清理，不提前重发。睡眠/解锁由每秒重算当前时间补判定，不回放历史；实际Windows挂起/恢复未验收。
- Ctrl+C停止代理，不再续锁。若native timer仍在，等待原定到期并使用官方界面正常停用组；退出代理不等于解除原生锁。
- 没有创建Task Scheduler任务。若已启用下述登录启动，先移除本程序启动入口；然后停止代理、确认原生timer已结束、正常停用LifeOS组，删除代理目录和用户私有目录即可；Google账号可撤销该Desktop授权。不要自动卸载CT或删除其它组。

## 已授权的登录自启动（2026-12-08）

用户随后明确要求设置自启，已在Windows当前用户Startup文件夹安装`LifeOS Windows Focus.cmd`。不需要管理员，不创建系统服务或Task Scheduler任务，不修改CT或浏览器设置。登录后使用现有Python和此工作区运行程序，当前路径不要移动；控制台可最小化。仅对当前账号生效，Windows登录启动机制及用户主动禁用可能影响执行，不承诺强停后自动复活。

在本目录可运行：

```powershell
python -m lifeos_win.startup status
python -m lifeos_win.startup install
python -m lifeos_win.startup remove
```

install需要现有执行许可，且不会覆盖同名但内容不同的启动项；remove只删除与本程序匹配的自身条目，不停用正在运行的代理或原生锁。也可Win+R输入`shell:startup`，删除本程序启动文件来撤销自启。不要删除其它程序的条目。

登录前后会读取单条Windows内核启动事件的记录编号/创建时间作为boot标识，私有boot.json保存该标识，不读取应用日志或私人内容。只有确认系统确实重启时才重建单调计时基准，保留未到期的原生租约并等待，不重发start；同次启动校时按上述流程复核。启动事件不可用时保守保留原保护，不伪造重启检测。当前机器内核元数据可读，单元模拟覆盖重启/旧锁/时钟异常；没有为验证而重启用户电脑。

## 参考依据

- [Cold Turkey CLI与托盘要求](https://getcoldturkey.com/support/user-guide/#command-line-parameters)
- [Free/Pro功能](https://getcoldturkey.com/pricing/)、[版本更新](https://getcoldturkey.com/news/)、[使用条款](https://getcoldturkey.com/terms/)
- [Google Desktop OAuth](https://developers.google.com/identity/protocols/oauth2/native-app)
- [Sheets batchGet及作用域](https://developers.google.com/workspace/sheets/api/reference/rest/v4/spreadsheets.values/batchGet)
