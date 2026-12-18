# Windows 专注管控与 Cold Turkey 联动 — P0-WIN

## 2026-12-18 睡眠与晨间网页限制

用户授权 Windows 的同一 LifeOS 网站组在普通专注、夜间和晨间自动执行。夜间周一/周三 23:15、其它当晚 24:00 起，次晨 06:00 结束。晨间自 06:00 持续到当天第一条有效日程开始，包括明确的自由安排，当天无安排才在 12:00 结束。跨 06:00 正在进行的任务直接按安排处理。有效假期取消所有限制，有期通宵例外豁免默认睡眠和晨间，普通专注仍优先；夜间普通 free 不等于通宵。已授权的独立本地睡眠规则在无有效日程时仍按默认时间执行。没有有效快照时不执行旧计划或旧例外。普通网站限制继续按当前缓存有效期判定，30 分钟原生片段及校时保护照常生效。

通过私有本机配置 `sleep_supervision_enabled` 启用。复用原有网站组，由本人在 Cold Turkey 官方界面维护网站列表。手机的使用预算、通行与暂停额度不自动传给 Windows。本节更新下文 W01、W04 中关于 Windows 仅普通专注的范围及本地独立规则的有效期。

日期：2026-12-07。用户授权新增 Windows 网页专注管控及开发任务。独立于 Android P0；现有手机任务、未提交工作、验收状态均保留。本文件为新增 Windows 范围的规范，不代表已实现或实测。

## 1. 目标与范围
- 同一 LifeOS 发布计划驱动手机与 Windows。电脑到点自动限制指定非必要网站，Chrome、Edge 均有效；用户无需打开软件或手动开始。默认仅用户确认的网站黑名单（例如 weibo.com、weibo.cn 及其子域）；不封整个互联网，不限制学习、认证、系统控制、紧急服务。
- 优先复用用户本机合法安装的 Cold Turkey Blocker，LifeOS 管日程、适配器管拦截。优先 Free，无购买、无试用自动开启、无付费功能绕过。独立 Windows 工程建议 windows-agent/，不改变 Android lab/online、手机睡眠、暂停额度、权限或原 P0。
- 不以浏览器插件作为第一阶段的强制保障；如官方 CLI 无法可靠工作，再进入自研 Manifest V3 插件候选（Chrome/Edge declarativeNetRequest、必要域名权限、动态规则、本地失效时间、可卸载可撤权）。另行评估官方企业管理策略，不默认接管浏览器、禁止卸载或修改注册表安全策略。

## 2. 官方能力边界（2026-12-07 核对）
官方文档：
- https://getcoldturkey.com/support/user-guide/#command-line-parameters （若锚点变化，从 Command Line Parameters 进入）
- https://getcoldturkey.com/features/
- https://getcoldturkey.com/pricing/
- https://getcoldturkey.com/news/
- https://getcoldturkey.com/terms/

Free 包含网站、例外、定时拦截、统计；内置周期日程、应用拦截、完整锁定类型、休息额度等属 Pro。CLI 文档仅明确 password 命令为 Pro，不能据此保证其他 CLI 在当前 Free 安装版均可用。官方更新页列出 4.9(2)，实际安装版本必须本机确认。Windows 安装需管理员权限，正常 agent 优先普通用户运行。
CLI 语义（按官方参数，以本机配置的可执行路径和已存在的独立 block 名称调用）：
- start: -start "LifeOS"；定时锁：-start "LifeOS" -lock X，X 为分钟，已有 timed lock 时只能维持或延长剩余时间。
- stop: -stop "LifeOS"，仅未锁定时可停用；timer 到期后需验证是否仍拦截，必要时显式 stop。
- add: -add "LifeOS" -web "DOMAIN"（block 必须已存在）；exception 仅未锁定时可加。首次由用户在 GUI 审核创建 continuous/no breaks 的 LifeOS 专用组，禁止修改其他组；不使用 toggle（不可幂等）。
- password 启停是 Pro 专属，当前不采用；随机字符、密码、Restart 等不作为到点调度机制。
- Windows 文档要求关闭窗口并从托盘 Exit 再运行 CLI；实测 GUI 打开/托盘运行/退出、重复启动、stop 以及后台拦截是否持续。仅允许用户正常退出 UI，禁止强杀服务或绕过保护；如需保持 UI 不启动，按官方设置经用户确认操作。
- 公开命令表没有状态查询、统计查询、创建组、缩短 timer 的命令。不得编造参数，退出码/进程存在不代表拦截成功，不能把目标状态当实测状态。统计本地 GUI 可查看/导出，未承诺自动 API；不读私有数据库、不逆向、不重分发厂商软件或许可证。
- 锁定会限制正常取消、扩展禁用及卸载；缺扩展可能使整个浏览器被拦，存在误伤风险。先确认两个浏览器扩展及隐身/全站权限、普通/隐身窗口、配置无例外冲突。保持系统安全操作与合法恢复路径；不主动封锁任务管理器、设置、管理员工具或官方恢复文档。只在明确同意后设置有限 timer，首次测试 1–2 分钟，测试期间保留其他必要访问方式。

## 3. 跨端新规（Windows）
W01 以 docs/FOCUS_EXCHANGE_PROTOCOL.md 的 Schedule!A2 完整快照为权威；复用 schema_version=1、revision、state、valid_until、tasks、focus_mode、Focus Modes 现有语义。按绝对时间 start<=now<end，禁止已结束任务回放。free/空档不启动普通网页拦截；未知模式/无有效快照/过期/解析失败依原协议安全处理。显式假期与通宵、睡眠监督字段遵守现有协议的含义；Windows MVP 仅普通任务专注，不擅自把手机独立睡眠/晨间限制或本地补充段镜像至电脑。遇有效假期不新启动 Windows 限制。
W02 本机用户确认模式到网页策略的映射（例如 study -> 指定非必要网站，free -> 不启动），不可直接将 Android allow_packages 转成网页白名单。有效计划到点自动执行，不提供一键普通取消；调整计划通过现有 ChatGPT 入口及授权发布者完成。Windows 端不自行修改云计划、不自行消耗或新增手机暂停/每月退出额度。跨端暂停与提前结束属于后续协议确认项。
W03 分离 desired/enforcement：desired=focus/free/invalid；observed=verified_active/verified_free/unknown/degraded，另记 lock_until_estimated、last_command、last_verified_at、revision。CLI 成功只标 command_accepted；无独立验证标 unknown，不宣称拦截已生效。实际网页验证需用户确认或经授权的隔离测试，不抓浏览内容。
W04 锁定时间与日程变更：只锁到当前有效专注段结束且不得跨 valid_until 或已安排 free；向下取整剩余分钟（不足1分钟不发锁定，标记尾段保护缺口；可在可控短测中验证其它合法精度方案）。按实际调用时间重新计算、禁止盲目重复续锁、记录估计截止时间和边界误差；同一 revision 重复轮询不延长。MVP 单次正式锁定暂定最多30分钟，长段使用有限锁定片段，到期再依据当前计划计算；先在模拟和短测确认续锁竞态与休息边界，未验收不得启用正式锁。该上限是安全设计默认值，后续经用户确认可调整。
W05 若高 revision 提前结束、缩短、取消或加入假期，立即更新 desired，不再续锁；若旧 timer 仍有效，显示“变更已收到，电脑旧锁预计 HH:mm 解除”，到期后停止仅 LifeOS 组并验证。不得尝试绕过 timer；若用户必须立即恢复，遵循官方恢复及系统安全路径，明确无法保证即时解除。延长计划只在有效新边界内追加；计划过期/撤权/故障不新建或续锁。现有原生 timer 无法强制撤销的剩余时间明确告知，不虚称 fail-open 已完成。
W06 开机、登录、唤醒、解锁、网络重连、时间变化、进程重启均重新计算；不重播历史，任务串行、单实例、持久化最近已发命令/版本；使用绝对时钟和单调时钟检测漂移。错误指数退避、有上限；不得循环启动或锁过期，错误明确可见。系统任务计划程序仅经用户同意创建当前用户登录/恢复触发，具备停用/卸载说明；不隐藏进程、不防系统强停、不额外申请系统权限。
W07 断网使用原子保存且未过期的完整快照，不因旧缓存锁超时；认证失效提示。无有效缓存不发新锁。日程与实际设备执行情况分开，不能把拦截时间等同学习。
W08 隐私：仓库公开，仅代码、模拟数据、脱敏报告。日程/表 ID/OAuth token/真实网站清单/浏览历史/个人日志均不进入 Git；实际配置在本机用户私有目录。禁止读取网页正文、窗口标题、URL 路径/参数、输入、聊天、截图、Cookie、浏览器凭据。可选统计仅必要域名类别/计数和覆盖范围，默认关闭、可预览/删除/授权；未知留空，不伪造零值。禁止遥测。仅个人合法安装，不复制或分发 Cold Turkey 软件，不访问非公开接口。

## 4. 实施顺序与验收
P0-WIN-A：先读 AGENTS、最新 ACTIVE、PRIVACY、FOCUS_EXCHANGE_PROTOCOL、bridge 与 tools；检查本机工作区，不覆盖原 Android 工作。以现有 Windows 工具链选择小型实现（PowerShell/Python/.NET 均可，先记录选择及依赖）；从此任务提交建立独立分支 codex/windows-focus-agent。完成离线 doctor + dry-run + ColdTurkeyAdapter mock，列出版本、路径、配置状态、CLI 参数、诊断，不读取私人信息。真实机器仅执行短测的 LifeOS 专用组，先给用户核对域名和 1–2 分钟到期；测试 GUI/托盘兼容、Free/Pro 状态、start lock、重复命令、锁内 stop 的预期失败、锁到期 stop、Chrome/Edge 普通和隐身、已打开网页及必要网页正常。禁止为了测试延长实际锁或改变现有组。
P0-WIN-B：实现纯调度器、模拟时钟、缓存、版本校验、冲突/过期、跨日与 free、日志、单实例、命令超时；测试迟到、重复/乱序 revision、改期/取消、休息、假期、30分钟分段、计时取整、重启、睡眠跨界、时钟改变、CLI 失败/未知状态。测试不接触真实日程。
P0-WIN-C：对接私有 Google Focus Exchange。优先已有 bridge/协议可安全复用部分；检查实际实现及访问范围，禁止假设 Android OAuth 凭证可复用。Windows 采用独立桌面用户 OAuth、文件级授权或用户明确授权的本地桥，系统凭证存储，默认只读 Schedule/Focus Modes（权限实际边界如实记录）。先模拟/独立测试表，用户确认后读取实际私有表；不修改 A2/表头/自动化/云端模式、不发真实统计。调度开启前预览有效段及最大锁长。真实设备执行、开机自启均在用户确认短测通过后开启。
P1：跨设备状态回传与使用统计另作协议增量。现有 v1 明确单手机/单发布者，不能直接让 Windows 同写手机 Focus Modes、Usage Daily、Sync State 或 Change Requests；先设计独立 Windows 匿名 device_alias、写入归属/串行规则、冲突与去重、质量/未知字段；获授权并升级相关消费者后才写真实表。禁止手机电脑时长直接相加或把计划时长当有效学习。
P2：如 Free CLI 或托盘限制导致不能稳定自动化，报告失败证据，优先实现可撤销的自研浏览器插件 fallback（不购买 Pro、不擅自部署）。隔离模拟与真实网络；需单独验证扩展重启、休眠、过期、自身停用状态、无痕授权及两个浏览器。普通扩展可卸载，不宣称防绕过绝对可靠。

## 5. 交付
- windows-agent/ 源码、锁定依赖、安装/运行/停止/卸载说明、模拟计划及配置模板、doctor/dry-run、单元测试。
- tests/WINDOWS_FOCUS_VERIFICATION.md：分别列 unit/mock/真实 Windows/Chrome/Edge 的 PASS/FAIL/NOT RUN，版本与 Free/Pro、实际 CLI 行为、计时误差、误拦及恢复验证。真实统计不提交。
- 更新 ACTIVE/handoff（追加，不覆盖）；先独立分支提交，不自动合并 main。必须明确未验证项目，不能把构建成功、exit code 或 GUI 截图等同实际拦截成功。
