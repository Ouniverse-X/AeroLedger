# 航小账 · AeroLedger

面向北航校园生活的离线 Android 记账本。记录日常收支，查看预算、统计与学期回顾，管理缴费计划。支持手动、文本和图片记账，数据保存在手机上，无需注册。

**[下载 AeroLedger v1.1.2 APK](https://github.com/Ouniverse-X/AeroLedger/raw/refs/heads/main/releases/AeroLedger-v1.1.2.apk)** · **Android 8.0 及以上** · [历史安装包](releases/) · [SHA-256 校验值](releases/SHA256SUMS)

## 大作业信息

| 项目 | 内容 |
| --- | --- |
| 组号 | 10组 |
| 题目号 / 题目 | 9 / 北航校园生活记账本 |
| 组长 | 贾鑫洋，24373313 |
| 提交压缩包 | `10组-贾鑫洋-24373313-9.zip` |

| 成员 | 学号 |
| --- | --- |
| 贾鑫洋 | 24373313 |
| 欧阳晨 | 24373470 |
| 邓宇翔 | 24373294 |
| 林之吟 | 24373035 |
| 俞博文 | 23373081 |

课程验收与展示材料保留在仓库中，记录课程提交时的功能和验证结果。[功能验收指南](FEATURE_GUIDE.md) · [视频展示指南](VIDEO_GUIDE.md) · [交付检查](DELIVERY_CHECK.md)

## 视频演示

这段约 37 秒的录屏展示从文本提取账目、保存后查看收支变化，以及修改月度预算。录屏使用示例账目，界面来自早期版本。

[![点击观看记账与预算演示](assets/demo/entry-and-budget.jpg)](https://github.com/Ouniverse-X/AeroLedger/raw/refs/heads/main/assets/demo/entry-and-budget.mp4)

[打开 MP4 视频](https://github.com/Ouniverse-X/AeroLedger/raw/refs/heads/main/assets/demo/entry-and-budget.mp4)

## 安装与使用

下载 APK 后，在安卓手机上打开并按系统提示安装。v1.1.2 新增演示数据重置，改进了桌面组件添加反馈和账单 OCR 解析。

当前下载包内含 1,338 笔预置微信账单，原始 CSV 可从 APK 中提取。首次初始化空账本时自动导入，学期展示结束后进入最近有记录的月份。应用在桌面显示为「航小账」，使用独立应用标识，可与普通构建同时安装。从源码默认构建时，账本从空白开始。

| 入口 | 功能 |
| --- | --- |
| **首页** | 查看当月收支、预算和最近账单，进入校园实验室。 |
| **账单** | 按月份、日期、收支类型或类别查看明细，支持备注搜索和分批加载。 |
| **记账** | 手动填写、粘贴消费文本或从相册识别单笔账单。手动录入支持常用模板和草稿，可填写交易时间和自定义「其他」类别名称。 |
| **统计** | 查看收支构成和区间趋势。月度与年度回顾按所选期间的账目生成，支持翻页和保存回顾手记。 |
| **计划** | 分别设置缴费到期日和提醒时间。完成缴费计划后，可以另行记录实际支出。 |
| **我的** | 切换主题、添加桌面快捷记账、管理自动记账权限，以及导入和导出 CSV。 |

在当月预算详情可查看未来最多七天的参考额度。桌面快捷组件提供通用、餐饮、交通和学习入口。已有草稿时优先恢复草稿，保存后才入账。

## 图片与支付页面识别

**图片记账**从相册选取一张单笔账单图片，离线提取金额、日期等字段。保存前可查看原图并修正。多笔账单建议先裁剪为单笔。

**自动记账**在「我的 → 自动记账」中开启，并主动授予支付页面识别的无障碍权限。支持读取所选微信、支付宝和云闪付的已完成交易页面。单击悬浮快捷图标读取当前页，双击切换页面识别。Android 11 及以上可在单击时使用本机 OCR 补充识别。识别结果需确认才入账，缺失字段、退款、转账和疑似重复记录需要人工核对。页面截图不落盘、不上传。

## 校园实验室

从「首页 → 校园实验室」进入，可在「校园故事」与「我的账本」之间切换。两个账本分别保存。校园故事中的示例记录不计入个人汇总、预算或 CSV 导出。

| 功能 | 用途 |
| --- | --- |
| **平行宇宙账本** | 对比两种消费方案未来 1～8 周的预计支出。 |
| **校园记忆星图** | 把账单与校园事件关联，浏览星图并导出 PNG。 |
| **消费回声** | 选一笔支出，三天后回访自己的消费感受。 |
| **未来快递柜** | 给愿望留出 48 小时考虑时间，决定购买后可打开记账表。 |
| **账单侦探** | 核对同日同额账单或分类支出变化，标记处理结果。 |
| **小航搭子** | 查看整理进度和航线，可添加桌面快照或开启每周来信。 |

缴费提醒与每周来信使用系统通知，实际送达时间受设备后台策略影响。每周来信默认关闭。

## 账本数据与 CSV

账目、预算和计划保存在本机。应用无需联网完成 OCR 与统计。通过「我的 → 数据导入与导出」可预览后导入、按条件导出。重复 ID 会跳过，导出范围只包含账目。换机或卸载前可先导出账目，另行记录预算与计划。

文件请保存为 **UTF-8 CSV**。Excel 或 WPS 中请选择「另存为 → CSV UTF-8（逗号分隔）」。当前导出九列，也兼容旧六列和七列文件：

```csv
id,type,amount,date,category,note,customCategory,transactionTime,transactionZone
```

金额以元填写，须为正数且最多两位小数。日期使用 `YYYY-MM-DD`，可选交易时间 `HH:mm` 需与时区一同填写。每个文件最多 2 MB、10,000 笔。建议先从应用导出一份 CSV 作为模板。

「重置演示数据」会清空个人账目、预算、缴费计划、草稿、回顾及个人实验室记录，再导入选中的 CSV。此操作无法撤销，校园故事会保留。

## 从源码构建

项目使用 Kotlin、Jetpack Compose 和 Room。准备 JDK 17、Android SDK Platform 35 和 Build Tools 35.0.0，用 Android Studio 打开项目根目录，或配置 `ANDROID_HOME` 后运行：

```bash
git clone https://github.com/Ouniverse-X/AeroLedger.git
cd AeroLedger
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

Windows 可使用 `gradlew.bat`。Debug APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。应用源码在 `app/src/main/`，数据库结构快照在 `app/schemas/`，测试位于 `app/src/test/` 与 `app/src/androidTest/`。

<details>
<summary>配置本地账本预置</summary>

在仓库外创建只含 `private-startup-ledger.csv` 的专用目录，然后构建：

```bash
./gradlew :app:assembleRelease -PaeroledgerPrivateAssets=/path/to/ledger-assets
```

启用预置时使用独立应用标识 `cn.edu.buaa.ledger.privateledger`。首次初始化空账本时导入一次，之后删除记录也不会触发重新导入。生成的 APK 内含原始 CSV。

</details>

## 项目参考

本项目独立实现，参考了 MoneyBook 的离线记账结构和 AutoAccounting 的账单处理思路。[MoneyBook](https://github.com/AndersOnLin4/moneybook) · [AutoAccounting](https://github.com/AutoAccountingOrg/AutoAccounting)

功能、使用入口或兼容性调整时，同步更新 README。发布新版时，更新下载链接与安装说明。
