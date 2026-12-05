# 航小账 · AeroLedger

面向校园生活的离线 Android 记账本。记下日常收支，查看每月预算和消费趋势，也可以用账单图片辅助录入。账本保存在手机上，无需注册。

**[下载 v1.0.3 APK](https://github.com/Ouniverse-X/AeroLedger/releases/download/v1.0.3/AeroLedger-v1.0.3.apk)** · [发布记录](https://github.com/Ouniverse-X/AeroLedger/releases)

支持 **Android 8.0 及以上**。将 APK 下载到手机后打开，按系统提示完成安装。v1.0.3 沿用 v1.0.2 课程包的签名，可以覆盖升级。换机或改装其他签名的版本前，请先导出账目。曾安装本地 v1.2.7 的用户应保留原应用，避免因降级而卸载。

## 日常使用

| 入口 | 可以做什么 |
| --- | --- |
| **账单** | 查看当月收支、预算和最近记录，按月份、收支类型或类别筛选明细，支持备注搜索和分页。 |
| **统计** | 查看收支构成与区间趋势，翻阅基于本机账目即时生成的月度和年度回顾。 |
| **记账** | 手动填写、粘贴消费文本或从相册选图。手动记账支持常用模板与草稿，可选填交易时间，“其他”类别可自填名称。 |
| **计划** | 管理待缴项目，分别设置到期日与提醒时间。完成计划后，实际支出可另行记账。 |
| **设置** | 选择六种主题色和浅深模式，添加桌面快捷记账组件、查看使用帮助与只读校园示例、管理通知权限，预览并导入或导出 CSV。 |

当前月设置预算后，在预算详情可查看未来最多七天的参考额度。打开「设置 → 添加桌面快捷记账」，或长按手机桌面空白处，在小组件列表找到「航小账 · 快捷记账」。组件提供通用、餐饮、交通和学习入口，确认保存后才入账。已有手动草稿时优先恢复草稿。

图片记账适合一张图只包含一笔交易。识别后可以查看原图，核对金额、日期和分类，再保存。遇到多笔账单请先裁剪或重选。识别在本机完成。

**数据保存在手机上。** CSV 可用于转移账目，支持旧六列、七列和当前九列格式。导出的文件只包含账目，预算和缴费计划需另行记录。卸载应用或清除数据会移除本机账本。

## 从源码构建

项目使用 **Kotlin、Jetpack Compose 和 Room**。准备 JDK 17、Android SDK Platform 35 与 Build Tools 35.0.0。Android Studio 可直接打开项目根目录，命令行可配置 `ANDROID_HOME` 或在 `local.properties` 中填写 `sdk.dir`。

```bash
git clone https://github.com/Ouniverse-X/AeroLedger.git
cd AeroLedger
./gradlew :app:assembleDebug
```

Windows 使用 `gradlew.bat :app:assembleDebug`。产物位于 `app/build/outputs/apk/debug/app-debug.apk`。本地构建使用本机开发签名，团队分发请使用上面的发布包。

- `app/src/main/` 包含界面、记账规则、离线识图、通知调度与 Android 资源。
- `app/schemas/` 保存 Room 数据库的版本快照，供账本迁移使用。
- `releases/` 保存已发布的课程安装包。

项目独立实现，参考了 MoneyBook 的离线记账结构和 AutoAccounting 的账单处理思路。[MoneyBook](https://github.com/AndersOnLin4/moneybook) · [AutoAccounting](https://github.com/AutoAccountingOrg/AutoAccounting)

维护约定：功能、使用入口或兼容性变更时，同一提交同步更新 README。发布新版本时，同时更新下载链接与安装说明。
