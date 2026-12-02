# AeroLedger

**航小账 · 北航校园生活记账本**。基于 Kotlin、Jetpack Compose Material 3、Room 与 MVVM 的原生 Android 应用，支持离线使用。

本仓库同时提供**可以直接安装的 APK**和**完整可构建的应用源码**，便于团队成员体验与二次开发。所有上传文件与目录均使用英文名称。

## Download

[Download AeroLedger-v1.0.1.apk](https://github.com/Ouniverse-X/AeroLedger/raw/refs/heads/main/releases/AeroLedger-v1.0.1.apk)

最低支持 **Android 8.0 / API 26**。成员把 APK 传到手机安装即可使用，无需 Android Studio、开发环境或账号。安装时按系统提示允许当前来源安装应用；缴费提醒需在各自手机允许系统通知。

每个人的数据保存在自己的手机，当前不提供跨设备同步或共享账本。安装包为课程演示使用的 debug 签名 release 构建，校验值见 [SHA256SUMS](releases/SHA256SUMS)。

## Features

| Module | Features |
| --- | --- |
| 收支记录 | 支出与收入增删改，金额校验、日期、类别、备注、连续记账 |
| 月度预算 | 独立月份预算、支出与剩余、用完与超支状态，账目变化自动重算 |
| 历史汇总 | 按日 / 月查看，收支类型与类别筛选，合计与原始账目一致 |
| 数据可视化 | 交互式分类环形图、金额与占比、近六个月收支趋势与明细联动 |
| 缴费计划 | 新建待缴计划、管理缴费状态、单独设置到期日期与提醒时间、系统通知与恢复 |
| CSV | 文件预览、有效与错误行、确定与疑似重复、确认导入、全部或筛选导出 |
| 消费回顾 | 基于本地真实统计生成、查看依据、编辑保存、统计变化提示与重新生成 |
| 文本辅助录入 | 金额和日期提取、校园关键词分类、原文与规则依据、人工核对后入账 |
| 图片记账 | 相册选图、离线中文 OCR、单笔预填和人工核对 |
| 界面与适配 | 浅色 / 深色 / 系统主题、底部快捷入口、横屏侧边导航与双栏总览 |

金额以整数分保存，单笔与预算范围为 0.01～999999.99 元。收入不抵扣预算支出。**缴费计划不自动生成账目**，实际支出需要确认保存。

## 图片记账

点击底部「记账」，切换到「图片记账」，再点击「从相册选图」。请选择只包含一笔交易的图片。识别完成后会直接打开记账表单，预填可识别的字段，并提示缺失或不明确的内容。可查看原图并修改字段，点击「保存账目」后才会入账。

如果无法从图片确定唯一账单，页面会提示「您选择的图片可能包含多笔账单，请裁剪或重选」。图片识别在本机完成，原图副本只用于当前草稿核对。识别能力和开发接口见 [图片识别文档](IMAGE_RECOGNITION.md)。

## Quick Start

```bash
git clone https://github.com/Ouniverse-X/AeroLedger.git
cd AeroLedger
```

用 Android Studio 打开项目根目录，选择 JDK 17，安装 SDK Platform 35 与 Build Tools 35.0.0，等待 Gradle Sync 完成后运行 `app`。

命令行也可构建：

```bash
# Configure sdk.dir in local.properties, or set ANDROID_HOME.
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease
```

Windows 使用 `gradlew.bat`。生成的安装包位于 `app/build/outputs/apk/`。详细环境、测试与修改方式见 [DEVELOPMENT.md](DEVELOPMENT.md)。

## Development

- [DEVELOPMENT.md](DEVELOPMENT.md)：开发环境、运行、打包、签名与测试。
- [ARCHITECTURE.md](ARCHITECTURE.md)：模块职责、数据模型、统计与提醒流程。
- [REFERENCES.md](REFERENCES.md)：参考项目、固定提交与许可证说明。

```text
app/src/main/          Application source and Android resources
app/src/androidTest/  Room, notification and UI tests
app/schemas/          Versioned Room database schema
scripts/              Build and test entry points
tests/                JVM business-rule tests
gradle/wrapper/       Gradle Wrapper and distribution checksum
releases/             Installable APK and SHA-256 checksum
```

测试分为核心规则、场景单元测试、API35设备回归及可选私有截图回归。设备测试使用虚构数据，并覆盖相册选图结果、单笔核对保存和多笔提示。真实截图只作为本地开发集，不据此承诺泛化准确率。无GMS手机、API26/33及其他厂商设备仍需补测；模拟器耗时不能代替手机性能。

## Demo Data and Privacy

正式界面不提供载入示例数据或创建通知验收计划的入口。测试使用虚构数据，展示时可通过外部脚本准备数据；示例不代表校园真实价格或实时支付记录。

应用不申请网络权限，不读取银行、支付账户、短信或其他应用通知。文本提取与消费回顾使用本地规则，图片文字提取使用打包的端侧 ML Kit 中文模型，不调用云端模型。CSV 使用系统文件选择器授权，仅包含账目；预算、缴费计划和回顾保存在本机，卸载前请妥善导出需要保留的账目。

## Current development branch

分类固定为八类支出（餐饮、购物、交通、学习、生活、医疗、娱乐、其他）及五类收入（生活费、奖助学金、兼职、红包、其他）。收入按列表顺序由橙红渐变至浅金，支出由蓝渐变至浅青；“其他”为各自色阶的浅色末端；“其他”可以填写最多20字的具体名称，明细保留名称，统计仍归入其他。旧类别代码保持稳定，旧CSV中的生活缴费、其他支出和其他收入仍可导入。新版CSV增加customCategory列，兼容旧六列文件。Room通过1→2→3→4逐步迁移，不清除原账目。新版CSV继续增加transactionTime（可选HH:mm）和transactionZone（发生时的时区），兼容旧六列及七列文件。交易日期与可选时间保持发生时的当地值，不随查看设备时区自动改写；无具体时间的旧账目保持未知。

日期默认跟随手机系统时间和时区。当月新账目默认当天，历史月补账沿用所选日或月初。首页只可查看到当月，应用回到前台或系统日期、时间、时区变化时会刷新日期基准。记账编辑器使用“这笔账发生在”，通过“添加具体时间（可选）”填写实际交易时间，或选择“仅记录日期”。
