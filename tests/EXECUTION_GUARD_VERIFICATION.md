# v0.4.14 系统托管检查与设置首页退出

## 针对两条已证实的失败链
44号已保存的双线程长间断与SystemUI撤层后设置可用分别保留，见AFTERNOON_EXECUTION_GAP.md。本轮不等待唯一厂商根因才补充独立系统投递路径，也不把当前可用解释成已完成后台验收。

## 实施
- online有效白名单专注内，AlarmManager保存一次性显式、不可变、非导出的检查广播，30秒或会话剩余时间二者较小者；已排定的截止点不因每250ms协调而后移。使用ELAPSED_REALTIME，不使用WAKEUP/allowWhileIdle/AlarmClock，不点亮屏幕、不保持CPU唤醒；睡眠/Doze/厂商限制可能推迟，非30秒硬保证。
- 广播再次校验原会话token、实际有效期、白名单会话、识别连接与Usage权限，再执行原绝对计划/抑制/暂停协调。停止、撤权、会话过期取消；旧token不触发新会话，系统强停不绕过。调度失败同一签名最多两次，间隔退避；故障放行。Lab没有该组件/行为。
- 仅已确证普通设置首页改用GLOBAL_ACTION_HOME离开页面，避免安全让出覆盖层后仍把设置留在下面。设置控制/授权/撤权/应用详情/卸载和未知页不发HOME；其它普通目标仍使用原覆盖层。系统返回接受日志与真实页面退出分别验证，不把返回值当视觉通过。

## 证据及限制
后续追加构建/权限/签名、真机首页退出/控制页放行和无调试刺激的短时后台检查。30分钟/长锁屏/真实系统冻结后的恢复仍需要实测，不把一次闹钟投递当永久保活。没有改真实云端计划、消费暂停/理由配额、引入新权限或读屏。

参考：Android AlarmManager非唤醒类型与精确权限； https://developer.android.com/reference/android/app/AlarmManager ; https://developer.android.com/develop/background-work/services/alarms

同时把解锁/系统事件路径中的SyncWork安排移至已有后台执行器，减少主线程等待Keystore/WorkManager初始化的机会；网络工作仍由原Worker负责，不改上传许可。这不能解释或保证消除双线程整体停顿。

## 最终构建与真机结果
两变体各78项单测通过，0失败/错误；Lint0错误（Lab73/online122警告），源码/merged Manifest/APK权限、release调试隔离和v2签名通过。另查两变体debug/release，检查receiver仅online存在且exported=false；无新权限。
- lifeos-lab-v0.4.14.apk SHA256: 6884521736f066113e6417ff2cb2983d413cbaa7f2f475ebbf5a07197ca1806e
- lifeos-online-v0.4.14.apk SHA256: d36ee8e25832d947f55e91b37e10fe2a61f5e1d8d87376b74861618592e04fad

45号安装Success，用户确认安装；原有效专注ACTIVE、原授权/管理集合保持，暂停/理由配额未用。当前系统检查已排定，调度失败0。

普通设置首页：通过公开Intent自动打开，用户确认立即退回桌面而无法留在首页，一次真机通过。不是覆盖层附着充当实际成功。

应用控制页：公开本应用详情Intent只读打开，当前设置Activity为应用详情、settings_root_blocked=false、overlay_attached=false；未执行撤权/强停/卸载。核对后返回自身主页，控制页面路径保持放行，不将此记为实际卸载/撤权按钮操作测试。

USB连接、桌面亮屏后台空档：至少126秒不发应用调试广播或启动Activity，读取落盘诊断得到6次系统GUARD_ALARM_RECEIVED，首末跨150137ms、延迟14/13/17/21/17/20ms，无新增主/观察线程间断。读取在空档结束后进行，不能将持续ADB刺激后的10秒样本替代本检查。这证明系统托管路径已真机执行，不等于人为复现并解除厂商冻结。

30分钟/2小时锁屏、未插USB/充电、实际厂商冻结后的恢复、20次完整场景仍NOT RUN；系统仍可推迟非唤醒闹钟。历史44号失败不删除，P0不标全场景通过。此次交付是可用加强措施，不承诺永久保活。
