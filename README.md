# LifeOS Focus

个人 Android 专注管理应用，与 LifeOS 日程规划联动，根据任务自动开始/结束专注，按模式限制应用，并提供可审查的执行记录。

当前开发分支 **v0.4.11-alpha**：保留计时主页、分类及白名单；新增独立online变体、受认证HTTPS同步、完整计划缓存与绝对时间调度、可选全天统计及ChatGPT计划调整入口。lab变体保持无INTERNET。

项目已迁到 `D:/document/10.others/lifeos`，包括Git历史、工具链、缓存和交付物。[项目布局](docs/PROJECT_LAYOUT.md)、[在线版操作及接入](docs/ONLINE_SETUP.md)、[本轮验证](tests/ONLINE_VERIFICATION.md)。Google drive.file授权与私有交换表已完成真机联通：模式/同步状态写入读回、两段20秒计划自动执行与空计划取消通过。仍需锁屏/断网/后台和统计验收；main不自动合并。[Google接入说明](docs/GOOGLE_CONNECTION.md)。

## 文档导航
- [完整需求](docs/REQUIREMENTS.md)
- [架构与技术方案](docs/ARCHITECTURE.md)
- [隐私与安全规范](docs/PRIVACY.md)
- [开发路线](docs/ROADMAP.md)
- [第一阶段测试方案](tests/PHASE01_TEST_PLAN.md)
- [第一阶段报告模板](tests/PHASE01_REPORT.md)
- [当前开发任务](tasks/ACTIVE.md)
- [开发代理规范](AGENTS.md)
- [交接记录](handoff.md)

第一阶段扩展测试：[完整授权与系统能力矩阵](tests/PHASE01_CAPABILITY_MATRIX.md)。

已实现 `android/` Kotlin/Compose 测试工程、Gradle wrapper、核心单元测试、权限审计脚本和 GitHub Actions。在 `phase01-poc` 分支交付离线测试 APK。操作见 [安装与 T01–T12 指南](docs/INSTALL_AND_TEST.md)，本地验证见 [构建验证记录](tests/BUILD_VERIFICATION.md)。已有USB短测，完整MagicOS验收尚未完成，不合并main。

允许用户授权后向受控私有目的地共享应用名称/包名清单、分类及详细使用记录；这些元数据可能暴露生活习惯，须可预览、可选择、可撤销同步。禁止读取或存储消息、屏幕文字、输入、通知正文等个人内容。公开仓库仅保存代码、通用文档、模拟数据和审查通过的脱敏报告。Phase 01 APK 完全离线。

## Focus Exchange v1.0 接口已建立
以 [正式接口规范](docs/FOCUS_EXCHANGE_PROTOCOL.md) 为准：私有工作簿已创建和验证，Schedule!A2 为唯一版本化日程源，手机拥有模式配置及使用记录。用户私下选择/配置真实表，不在仓库提交表 ID。优先完成 Android OAuth + 读取未发布快照 + 上传模式 + 两段测试日程的端到端联调，再做真实复盘；原拟议结构如有差异以正式协议为准。

## v0.4.2 A自然简约界面
用户在独立三套Compose原型后选择A，正式版增加今日时间轴、起止时段圆环、可搜索全屏白名单、常用应用优先与拼音排序、前台权限说明和连接状态区分。保持深浅色、系统安全和应急解除；修复自动计划在短暂重连时被误记为用户解除的问题。详见[设计与资源核对](docs/UI_REDESIGN.md)、[最终验证与边界](tests/UI_BACKGROUND_VERIFICATION.md)。Google/计划/统计协议不变，Lab仍离线；Stage3独立页面迁移及长待机验收继续记录，不自动合并main。

## v0.4.6–0.4.7 最新改动
正式专注改为每段累计3分钟暂停（本段顺延、下一段到点优先），以及GPT新计划同步或每月3次、超过100非空白字符理由结束；理由正文不保存。新增每任务一次到点主页请求、锁屏解锁补判定、原生桌面时段/圆环/白名单小组件。系统最终控制与故障放行不变，Lab仍无网络。
[暂停与退出规则/已安装37号验证](tests/FOCUS_BUDGET_VERIFICATION.md)、[到点与小组件验证](tests/ARRIVAL_WIDGET_VERIFICATION.md)、[番茄ToDo加强措施及取舍](docs/BACKGROUND_REINFORCEMENT.md)。动态壁纸目前仅调研，未接入；不承诺全局禁止多任务或永久后台。

## v0.4.9 执行连续性修复
修复SystemUI过渡造成最后窗口与实际受限前台冲突后不恢复的路径；在线识别服务在有效专注中执行真实foreground工作，增加旧事件门槛与独立限量故障记录。上传提示明确本机详细与云端日汇总，Google详细上传仍未接通。[证据、失败复测与最终结果](tests/CONTINUITY_VERIFICATION.md)。40号已安装，一次用户确认恢复通过，长期待机和20次全场景仍未验收。

## v0.4.10 普通设置入口
已确证设置首页加入正式专注入口限制，授权/撤权/应用详情等系统控制页面与未知页面继续保护；不全包禁用设置，也不扩大其它系统软件范围。[构建与实机对照](tests/SETTINGS_ENTRY_VERIFICATION.md)。

## v0.4.11 普通预装应用的逐项许可
正式白名单可管理用户已明确选择并核实非关键的预装应用，默认空，核心系统保护与独立Lab不变；分类页区分保护和纳管状态。私有清单不入仓库。[选择验证与未完成实机范围](tests/SELECTED_SYSTEM_APPS_VERIFICATION.md)。
