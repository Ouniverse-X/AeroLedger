package cn.edu.buaa.ledger

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.semantics.SemanticsActions
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LedgerUiTests {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()

    private fun awaitNavigation() {
        compose.waitUntil(30000) {
            compose.onAllNodesWithTag("nav-BILLS")
                .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
        compose.waitUntil(30000) {compose.onAllNodesWithText("正在加载…").fetchSemanticsNodes().isEmpty()}
    }

    @Test fun createsPendingPlanWithIndependentReminderDate() {
        awaitNavigation()
        val app = ApplicationProvider.getApplicationContext<LedgerApp>()
        val name = "测试缴费计划-" + java.util.UUID.randomUUID().toString().take(8)
        val due = java.time.LocalDate.now().plusDays(7)
        val reminder = due.minusDays(2)
        try {
            compose.onNodeWithTag("nav-PLANS").performClick()
            compose.onNodeWithText("添加计划").performClick()
            compose.onNodeWithText("到期日期").performScrollTo()
                .assertTextContains(java.time.LocalDate.now().toString())
            compose.onNodeWithText("缴费计划名称").performTextInput(name)
            compose.onNodeWithText("金额（元）").performTextInput("12.50")
            compose.onNodeWithText("到期日期").performScrollTo().performTextReplacement(due.toString())
            val reminderDate = compose.onNodeWithText("提醒日期")
            reminderDate.performScrollTo().assertTextContains(due.toString())
            val toggle = compose.onNodeWithContentDescription("开启到期提醒")
            toggle.performScrollTo().performClick()
            reminderDate.assertDoesNotExist()
            compose.onNodeWithText("提醒时间 HH:mm").assertDoesNotExist()
            toggle.performClick()
            reminderDate.performScrollTo().performTextReplacement(reminder.toString())
            androidx.test.espresso.Espresso.closeSoftKeyboard()
            compose.onNodeWithText("添加计划").performClick()
            compose.waitUntil(10000) { runBlocking { app.repository.dao.plans().any { it.name == name } } }
            val saved = runBlocking { app.repository.dao.plans().single { it.name == name } }
            org.junit.Assert.assertEquals("pending", saved.status)
            org.junit.Assert.assertEquals(due, saved.dueDate)
            org.junit.Assert.assertEquals(
                reminder.atTime(9, 0),
                java.time.Instant.ofEpochMilli(saved.scheduledReminderAt)
                    .atZone(java.time.ZoneId.of(saved.zoneId)).toLocalDateTime()
            )
            if (!cn.edu.buaa.ledger.reminder.PaymentReminders.allowed(app)) {
                compose.onNodeWithText("开启缴费计划通知").assertIsDisplayed()
                compose.onNodeWithText("您暂未开启对应的通知权限，届时您可能无法正常收到到期提醒")
                    .assertIsDisplayed()
                compose.onNodeWithText("稍后").performClick()
                compose.onNodeWithText("开启缴费计划通知").assertDoesNotExist()
            } else {
                compose.onNodeWithText("开启缴费计划通知").assertDoesNotExist()
            }
            val planCard = hasTestTag("payment-plan-${saved.id}")
            val reminderOnCard = hasText("提醒时间 · $reminder 09:00") and hasAnyAncestor(planCard)
            compose.onNodeWithTag("plans-list").performScrollToNode(reminderOnCard)
            compose.onNode(reminderOnCard).assertIsDisplayed()
            fun openPlanMenu() {
                compose.onNodeWithTag("plans-list").performScrollToNode(planCard)
                compose.onNode(hasContentDescription("计划选项") and hasAnyAncestor(planCard)).performClick()
            }
            openPlanMenu()
            compose.onNodeWithText("查看计划详情").performClick()
            compose.onNodeWithText("计划详情").assertIsDisplayed()
            compose.onNodeWithTag("nav-PLANS").assertDoesNotExist()
            compose.onNodeWithText("待缴").assertDoesNotExist()
            compose.onNodeWithText("金额（元）").performScrollTo().performTextReplacement("15.25")
            androidx.test.espresso.Espresso.closeSoftKeyboard()
            compose.onNodeWithText("保存计划").performClick()
            compose.waitUntil(10000) {
                runBlocking { app.repository.dao.plan(saved.id)?.amountCents == 1525L }
            }
            val updated = runBlocking { app.repository.dao.plan(saved.id)!! }
            org.junit.Assert.assertEquals(saved.dueAt, updated.dueAt)
            org.junit.Assert.assertEquals(saved.scheduledReminderAt, updated.scheduledReminderAt)
            openPlanMenu()
            compose.onNodeWithText("查看计划详情").performClick()
            toggle.performScrollTo().performClick()
            compose.onNodeWithText("已关闭").performScrollTo().assertIsDisplayed()
            org.junit.Assert.assertFalse(runBlocking { app.repository.dao.plan(saved.id)!!.reminderEnabled })
            compose.onNodeWithText("完成计划").assertDoesNotExist()
            compose.onNodeWithText("取消计划").assertDoesNotExist()
            compose.onNodeWithText("删除计划").assertDoesNotExist()
            compose.onNodeWithTag("settings-back").performClick()
            val complete = hasText("完成计划") and hasAnyAncestor(planCard)
            compose.onNodeWithTag("plans-list").performScrollToNode(complete)
            compose.onNode(reminderOnCard).assertDoesNotExist()
            compose.onNode(complete).performClick()
            compose.onNodeWithText("确认已经缴费？").assertIsDisplayed()
            compose.onNode(hasText("完成计划") and hasAnyAncestor(isDialog())).performClick()
            compose.onNodeWithText("展开").performScrollTo().performClick()
            openPlanMenu()
            compose.onNodeWithText("查看计划详情").performClick()
            compose.onNodeWithText("已缴").assertDoesNotExist()
            compose.onNodeWithText("恢复计划").assertDoesNotExist()
            compose.onNodeWithTag("settings-back").performClick()
            openPlanMenu()
            compose.onNodeWithText("恢复计划").performClick()
            compose.onNode(hasText("恢复计划") and hasAnyAncestor(isDialog())).performClick()
            compose.waitUntil(10000) { runBlocking { app.repository.dao.plan(saved.id)?.status == "pending" } }
            val restored = runBlocking { app.repository.dao.plan(saved.id)!! }
            org.junit.Assert.assertEquals(updated.scheduledReminderAt, restored.scheduledReminderAt)
            org.junit.Assert.assertFalse(restored.reminderEnabled)
            openPlanMenu()
            compose.onNodeWithText("恢复计划").assertDoesNotExist()
            compose.onNodeWithText("删除计划").performClick()
            compose.onNode(hasText("删除计划") and hasAnyAncestor(isDialog())).performClick()
            compose.waitUntil(10000) { runBlocking { app.repository.dao.plan(saved.id) == null } }
        } finally {
            runBlocking {
                app.repository.dao.plans().filter { it.name == name }.forEach {
                    cn.edu.buaa.ledger.reminder.PaymentReminders.cancel(app, it.id)
                    app.repository.dao.deletePlan(it.id)
                }
            }
        }
    }

    @Test fun navigationKeepsLabelsAlignedAndRecordRaised() {
        awaitNavigation()
        val tabs=listOf("BILLS","STATISTICS","PLANS","SETTINGS")
        tabs.forEach { compose.onNodeWithTag("nav-$it").assertIsDisplayed() }
        val labels=listOf("账单","统计","记账","计划","设置").map { label ->
            compose.onAllNodesWithText(label,useUnmergedTree=true).fetchSemanticsNodes().last().boundsInRoot
        }
        labels.drop(1).forEach { org.junit.Assert.assertEquals(labels.first().top,it.top,1f) }
        val button=compose.onNodeWithTag("primary-add",useUnmergedTree=true).fetchSemanticsNode().boundsInRoot
        val nav=compose.onNodeWithTag("nav-BILLS").fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue("记账按钮应向上突出导航栏",button.top<nav.top)
        compose.onNodeWithTag("nav-PLANS").performClick()
        compose.onNodeWithText("添加计划").performScrollTo().performClick()
        compose.onNodeWithText("添加缴费计划").assertIsDisplayed()
        compose.onNodeWithTag("nav-PLANS").assertDoesNotExist()
        compose.onNodeWithText("缴费计划名称").assertIsDisplayed()
        compose.onNodeWithText("提醒时间 HH:mm").performScrollTo().assertTextContains("09:00")
        compose.onNodeWithText("待缴").assertDoesNotExist()
        compose.onNodeWithText("已缴").assertDoesNotExist()
        androidx.test.espresso.Espresso.pressBack()
        compose.onNodeWithTag("primary-add",useUnmergedTree=true).performTouchInput { click(androidx.compose.ui.geometry.Offset(center.x, 4f)) }
        compose.onNodeWithText("金额（元）").assertIsDisplayed()
        compose.onNodeWithText("缴费计划名称").assertDoesNotExist()
        androidx.test.espresso.Espresso.pressBack()
        compose.onNodeWithTag("nav-SETTINGS").performClick()
        compose.onNodeWithText("外观").assertIsDisplayed().performClick()
        compose.onNodeWithText("主题色").assertIsDisplayed()
        compose.onNodeWithText("深色").performClick()
        compose.onNodeWithText("浅色").performClick()
        compose.onNodeWithText("跟随系统").performClick()
        compose.onNodeWithTag("appearance-back").performClick()
        compose.onNodeWithText("数据导入与导出").performScrollTo().performClick()
        compose.onNodeWithText("导出账目").assertIsDisplayed()
        compose.onNodeWithTag("nav-BILLS").assertDoesNotExist()
        androidx.test.espresso.Espresso.pressBack()
        compose.onNodeWithTag("nav-STATISTICS").performClick()
        compose.onNodeWithText("支出构成").assertExists()
        compose.onNodeWithTag("nav-BILLS").performClick()
        compose.onNodeWithTag("bills-list").performScrollToNode(hasText("账单明细"))
        compose.onNodeWithText("账单明细").assertIsDisplayed()
        compose.onNodeWithText("查看全部").assertDoesNotExist()
    }

    @Test fun settingsSeparatesPermissionsDataAndAbout() {
        awaitNavigation()
        compose.onNodeWithTag("nav-SETTINGS").performClick()
        compose.onNodeWithText("航小账 1.0").assertDoesNotExist()
        compose.onNodeWithText("载入校园示例数据").assertDoesNotExist()
        compose.onNodeWithText("数据存储").assertDoesNotExist()
        compose.onNodeWithText("示例与开源参考").assertDoesNotExist()
        compose.onNodeWithText("管理权限").performClick()
        compose.onNodeWithText("通知权限").assertIsDisplayed()
        compose.onNodeWithText("用于截屏结果通知和缴费到期提醒。").assertDoesNotExist()
        compose.onNodeWithText("精确提醒").assertDoesNotExist()
        compose.onNodeWithTag("nav-BILLS").assertDoesNotExist()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("精确提醒").assertDoesNotExist()
        compose.onNodeWithTag("settings-back").performClick()
        compose.onNodeWithText("关于").performClick()
        compose.onNodeWithText(BuildConfig.VERSION_NAME).assertDoesNotExist()
        compose.onNodeWithText("数据与隐私").performClick()
        compose.onNodeWithText("月度和年度回顾根据本机账目即时生成。", substring = true).assertIsDisplayed()
        compose.onNodeWithText("请提前导出需要保存的账目，导出内容不包含预算和缴费计划。").assertIsDisplayed()
        compose.onNodeWithText("图片识别在本机完成，相关数据不会上传。").assertDoesNotExist()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("图片识别在本机完成，相关数据不会上传。").assertDoesNotExist()
        androidx.test.espresso.Espresso.pressBack()
        compose.onNodeWithText("数据与隐私").assertIsDisplayed()
        androidx.test.espresso.Espresso.pressBack()
        compose.onNodeWithText("数据导入与导出").performClick()
        compose.onNodeWithText("导出账目").assertIsDisplayed()
        compose.onNodeWithTag("nav-BILLS").assertDoesNotExist()
        compose.onNodeWithText("外观").assertDoesNotExist()
        compose.onNodeWithText("导出账目").performClick()
        compose.onNodeWithText("日期范围").assertIsDisplayed()
        compose.onNodeWithText("CSV 文件格式").assertDoesNotExist()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("日期范围").assertIsDisplayed()
        compose.onNodeWithTag("settings-back").performClick()
        compose.onNodeWithTag("settings-back").performClick()
        compose.onNodeWithTag("nav-SETTINGS").assertIsSelected()
        compose.onNodeWithTag("nav-PLANS").performClick()
        compose.onNodeWithText("创建 1 分钟通知验收计划").assertDoesNotExist()
    }

    @Test fun permissionPageDoesNotWaitForLedgerReload() {
        awaitNavigation()
        compose.onNodeWithTag("nav-SETTINGS").performClick()
        compose.onNodeWithText("管理权限").performClick()
        lateinit var model: cn.edu.buaa.ledger.ui.LedgerViewModel
        compose.activityRule.scenario.onActivity {
            model=androidx.lifecycle.ViewModelProvider(it)[cn.edu.buaa.ledger.ui.LedgerViewModel::class.java]
        }
        val loaded=model.data.value
        try {
            compose.runOnIdle { model.data.value=loaded.copy(ready=false) }
            compose.onNodeWithText("通知权限").assertIsDisplayed()
            compose.onNodeWithText("正在加载…").assertDoesNotExist()
            compose.onNodeWithTag("settings-back").performClick()
            compose.onNodeWithText("管理权限").assertIsDisplayed()
        } finally { compose.runOnIdle { model.data.value=loaded } }
    }

    @Test fun notificationManagementOpensSystemSettingsDirectly() {
        awaitNavigation()
        androidx.test.espresso.intent.Intents.init()
        try {
            val settingsIntent=androidx.test.espresso.intent.matcher.IntentMatchers.hasAction(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            androidx.test.espresso.intent.Intents.intending(settingsIntent)
                .respondWith(android.app.Instrumentation.ActivityResult(android.app.Activity.RESULT_CANCELED,null))
            compose.onNodeWithTag("nav-SETTINGS").performClick()
            compose.onNodeWithText("管理权限").performClick()
            compose.onNodeWithText("通知权限").performClick()
            androidx.test.espresso.intent.Intents.intended(settingsIntent)
        } finally { androidx.test.espresso.intent.Intents.release() }
    }

    @Test fun appearanceSelectionPersistsAcrossRecreation() {
        awaitNavigation()
        val app=ApplicationProvider.getApplicationContext<LedgerApp>()
        val store=cn.edu.buaa.ledger.data.AppearanceStore(app)
        val originalMode=runBlocking { store.theme.first() }
        val originalColor=runBlocking { store.themeColor.first() }
        try {
            compose.onNodeWithTag("nav-SETTINGS").performClick()
            compose.onNodeWithText("外观").performClick()
            compose.onNodeWithTag("nav-BILLS").assertDoesNotExist()
            compose.onNodeWithTag("theme-color-purple").performClick()
            compose.onNodeWithTag("theme-mode-dark").performScrollTo().performClick()
            compose.waitUntil(10000) { runBlocking { store.themeColor.first()=="purple" && store.theme.first()=="dark" } }
            compose.activityRule.scenario.recreate()
            compose.onNodeWithTag("theme-color-purple").performScrollTo().assertIsSelected()
            compose.onNodeWithTag("theme-mode-dark").performScrollTo().assertIsSelected()
            androidx.test.espresso.Espresso.pressBack()
            compose.onNodeWithTag("nav-SETTINGS").assertIsSelected()
            compose.onNodeWithText("外观").performClick()
            compose.onNodeWithTag("theme-color-blue").performClick()
            compose.onNodeWithTag("theme-mode-light").performScrollTo().performClick()
            compose.onNodeWithTag("theme-color-blue").performScrollTo().assertIsSelected()
        } finally { runBlocking { store.setTheme(originalMode);store.setThemeColor(originalColor) } }
    }

    @Test fun textRecordCanReturnToBothDraftsWithoutSaving() {
        awaitNavigation()
        compose.onNodeWithTag("primary-add", useUnmergedTree = true).performClick()
        compose.onNodeWithText("金额（元）").performTextInput("8.50")
        compose.onNodeWithText("文本记账").performClick()
        val raw = "2026-11-04 午餐 12.50 元"
        compose.onNodeWithText("粘贴或输入消费记录").performTextInput(raw)
        compose.onNodeWithText("提取并核对账目").performClick()
        compose.onNodeWithText("核对账目").assertIsDisplayed()
        compose.onNodeWithText("金额（元）").assertTextContains("12.50")
        compose.onNodeWithContentDescription("返回记账").performClick()
        compose.onNodeWithText("粘贴或输入消费记录").assertTextContains(raw)
        compose.onNodeWithText("手动记账").performClick()
        compose.onNodeWithText("金额（元）").assertTextContains("8.50")
    }

    @Test fun incomeCompositionOpensOnlySelectedMonthAndCategory() {
        awaitNavigation()
        val app = ApplicationProvider.getApplicationContext<LedgerApp>()
        val date = java.time.LocalDate.now()
        val id = java.util.UUID.randomUUID().toString()
        val records = listOf(
            cn.edu.buaa.ledger.data.TransactionEntity(
                "$id-in", "income", 1200, date.toEpochDay(), "work", "$id-in"
            ),
            cn.edu.buaa.ledger.data.TransactionEntity(
                "$id-out", "expense", 500, date.toEpochDay(), "food", "$id-out"
            ),
            cn.edu.buaa.ledger.data.TransactionEntity(
                "$id-old", "income", 900, date.minusMonths(1).toEpochDay(), "work", "$id-old"
            )
        )
        try {
            runBlocking { records.forEach { app.repository.saveEntry(it) } }
            compose.onNodeWithTag("nav-STATISTICS").performClick()
            compose.onNodeWithText("支出构成").assertExists()
            compose.onNodeWithContentDescription("筛选").assertDoesNotExist()
            compose.onNodeWithText("收入").performClick()
            compose.onNodeWithText("收入构成").assertExists()
            compose.onNodeWithText("兼职").performScrollTo().performClick()
            compose.onNodeWithText("查看兼职明细").performScrollTo().performClick()
            compose.onNodeWithTag("bill-details-list").performScrollToNode(hasText("$id-in"))
            compose.onNodeWithText("$id-out").assertDoesNotExist()
            compose.onNodeWithText("$id-old").assertDoesNotExist()
            compose.onNodeWithTag("settings-back").performClick()
            compose.onNodeWithText("收入").assertIsSelected()
        } finally {
            runBlocking { records.forEach { app.repository.dao.deleteTransaction(it.id) } }
        }
    }

    @Test fun trendDetailsAllowEditsAndReturnToTrend() {
        awaitNavigation()
        val app = ApplicationProvider.getApplicationContext<LedgerApp>()
        val id = java.util.UUID.randomUUID().toString()
        val note = "趋势明细测试-$id"
        runBlocking {
            app.repository.saveEntry(cn.edu.buaa.ledger.data.TransactionEntity(
                id, "expense", 1275, java.time.LocalDate.now().toEpochDay(), "food", note
            ))
        }
        try {
            compose.onNodeWithTag("nav-STATISTICS").performClick()
            compose.onNodeWithText("趋势").performClick()
            compose.onNodeWithText("查看明细").performClick()
            compose.onNodeWithTag("bill-details-list").assertIsDisplayed()
            compose.onNodeWithText("月度预算").assertDoesNotExist()
            compose.onNodeWithTag("bill-details-list").performScrollToNode(hasText(note))
            compose.onNodeWithText(note).performSemanticsAction(SemanticsActions.OnClick) { it() }
            compose.onNodeWithText("金额（元）").performTextReplacement("8.50")
            compose.onNodeWithText("保存账目").performClick()
            compose.onNodeWithTag("bill-details-list").assertIsDisplayed()
            org.junit.Assert.assertEquals(850L, runBlocking { app.repository.dao.transaction(id)!!.amountCents })
            compose.onNodeWithTag("settings-back").performClick()
            compose.onNodeWithText("月度收支趋势").assertIsDisplayed()
        } finally {
            runBlocking { app.repository.dao.deleteTransaction(id) }
        }
    }

    @Test fun monthPickerAndReviewNavigation() {
        awaitNavigation()
        val month = java.time.YearMonth.now()
        compose.onNodeWithText("${month.year} 年 ${month.monthValue} 月").performClick()
        compose.onNodeWithText("选择月份").assertIsDisplayed()
        compose.onNodeWithText("1月").assertExists()
        compose.onNodeWithText("12月").assertExists()
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithTag("nav-STATISTICS").performClick()
        compose.onNodeWithText("回顾").performClick()
        compose.onNodeWithText("月度回顾").performClick()
        compose.onNodeWithText("选择月份").performClick()
        compose.onNodeWithText("1月").performClick()
        compose.onNodeWithText("确定").performClick()
        compose.onNodeWithText("重新选择").assertIsDisplayed()
        compose.onNodeWithText("开始月度回顾").performClick()
        compose.onNodeWithContentDescription("关闭回顾").assertIsDisplayed()
        compose.onNodeWithText("保存回顾").assertDoesNotExist()
        compose.onNodeWithContentDescription("关闭回顾").performClick()
        compose.onNodeWithText("${month.year} 年 1 月").assertIsDisplayed()
        compose.onNodeWithTag("settings-back").performClick()
        compose.onNodeWithText("年度回顾").performClick()
        compose.onNodeWithText("选择年份").performClick()
        compose.onNodeWithText("${month.year - 1} 年").performClick()
        compose.onNodeWithText("开始年度回顾").performClick()
        compose.onNodeWithText("年度回顾").assertIsDisplayed()
        compose.onNodeWithContentDescription("关闭回顾").performClick()
        compose.onNodeWithText("${month.year - 1} 年").assertIsDisplayed()
        compose.onNodeWithTag("settings-back").performClick()
        compose.onNodeWithText("回顾").assertIsSelected()
        compose.onNodeWithText("趋势").performClick()
        compose.onNodeWithText("月度收支趋势").assertIsDisplayed()
    }

    @Test fun homeShowsFiveRecentBillsAndDetailsKeepFilters() {
        awaitNavigation()
        val app = ApplicationProvider.getApplicationContext<LedgerApp>()
        val prefix = java.util.UUID.randomUUID().toString()
        val date = java.time.LocalDate.now().toEpochDay()
        val records = (1..6).map { index ->
            cn.edu.buaa.ledger.data.TransactionEntity(
                "$prefix-$index", "income", index * 100L, date, "work", "$prefix-$index",
                transactionTime = "23:59", transactionZone = "Asia/Shanghai",
                createdAt = System.currentTimeMillis() + index
            )
        }
        try {
            runBlocking { records.forEach { app.repository.saveEntry(it) } }
            compose.onNodeWithTag("bills-list").performScrollToNode(hasText("账单明细"))
            val title = compose.onNodeWithText("账单明细").fetchSemanticsNode().boundsInRoot
            val filter = compose.onNodeWithContentDescription("筛选")
            org.junit.Assert.assertTrue(filter.fetchSemanticsNode().boundsInRoot.left > title.right)
            filter.performClick()
            compose.onNodeWithText("按日").assertDoesNotExist()
            compose.onNode(hasText("收入") and isSelectable()).performClick()
            compose.onNode(hasText("兼职") and isSelectable()).performClick()
            compose.onNodeWithText("应用").performClick()
            compose.onNodeWithTag("bills-list").performScrollToNode(hasText("查看全部账单"))
            compose.onNodeWithText("$prefix-1").assertDoesNotExist()
            compose.onNodeWithText("查看全部账单").performClick()
            compose.onNodeWithTag("bill-details-list").assertExists()
            compose.onNodeWithText("按日").assertExists()
            compose.onNodeWithTag("bill-details-list").performScrollToNode(hasText("$prefix-1"))
            compose.onNodeWithText("$prefix-1").assertExists()
            compose.onNodeWithTag("settings-back").performClick()
            val list = compose.onNodeWithTag("bills-list")
            list.performScrollToIndex(0)
            compose.onNodeWithText("回到本月").assertDoesNotExist()
            compose.onNodeWithContentDescription("上个月").performClick()
            compose.onNodeWithText("回到本月").assertIsDisplayed().performClick()
            compose.onNodeWithText("回到本月").assertDoesNotExist()
        } finally {
            runBlocking { records.forEach { app.repository.dao.deleteTransaction(it.id) } }
        }
    }

    @Test fun recordEditBudgetAndScreens() {
      val note="界面测试午餐-"+java.util.UUID.randomUUID().toString().take(8)
      try {
        compose.waitUntil(30000) {compose.onAllNodesWithTag("primary-add",useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithTag("primary-add",useUnmergedTree=true).performClick()
        compose.onNodeWithText("金额（元）").performTextInput("0")
        compose.onNodeWithText("保存账目").performClick()
        compose.onNodeWithText("金额需大于 0，上限 999999.99 元").assertExists()
        compose.onNodeWithText("金额（元）").performTextClearance()
        compose.onNodeWithText("金额（元）").performTextInput("12.50")
        compose.onNodeWithText("备注").performScrollTo().performTextInput(note)
        compose.onNodeWithText("保存账目").performClick()
        compose.waitUntil(10000){compose.onAllNodesWithText("金额（元）").fetchSemanticsNodes().isEmpty()}
        compose.onNodeWithTag("nav-BILLS").performClick()
        compose.onNodeWithTag("bills-list").performScrollToNode(hasText(note))
        compose.onNodeWithText(note).assertExists()
        compose.onNodeWithText(note).performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.waitUntil(10000){compose.onAllNodesWithText("编辑账目").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("金额（元）").performTextClearance()
        compose.onNodeWithText("金额（元）").performTextInput("8.50")
        compose.onNodeWithText("保存账目").performClick()
        compose.waitUntil(10000){compose.onAllNodesWithText("编辑账目").fetchSemanticsNodes().isEmpty()}
        compose.onNodeWithTag("nav-STATISTICS").performClick()
        compose.onNodeWithText("支出构成").assertExists()
        compose.onNodeWithTag("nav-PLANS").performClick()
        compose.onNodeWithText("待缴计划 ·",substring=true).assertExists()
        compose.onNodeWithTag("nav-BILLS").performClick()
        compose.onNodeWithTag("bills-list").performScrollToNode(hasText(note))
        compose.onNodeWithText(note).performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.onNodeWithText("删除这笔账目").performScrollTo().performClick()
        compose.onNodeWithText("删除账目").performClick()
        compose.waitUntil(10000){compose.onAllNodesWithText("编辑账目").fetchSemanticsNodes().isEmpty()}
        compose.onAllNodesWithText(note).assertCountEquals(0)
      } finally {
        runBlocking {
            val app=ApplicationProvider.getApplicationContext<LedgerApp>();app.ensureInitialized()
            app.repository.dao.transactions().filter{it.note==note}.forEach{app.repository.dao.deleteTransaction(it.id)}
        }
      }
    }
    @Test fun importOpensPageBeforePickerAndExportPreviewKeepsFilters() {
        awaitNavigation()
        compose.onNodeWithTag("nav-SETTINGS").performClick()
        compose.onNodeWithText("数据导入与导出").performClick()
        compose.onNodeWithText("导入账目").performClick()
        compose.onNodeWithText("选择文件").assertIsDisplayed()
        compose.onNode(hasText("导入账目") and hasClickAction()).assertIsNotEnabled()
        compose.onNodeWithTag("settings-back").performClick()
        lateinit var model: cn.edu.buaa.ledger.ui.LedgerViewModel
        compose.runOnIdle {
            model=androidx.lifecycle.ViewModelProvider(compose.activity)[cn.edu.buaa.ledger.ui.LedgerViewModel::class.java]
            model.exportPreview=listOf(cn.edu.buaa.ledger.data.TransactionEntity("preview","income",20000,
                java.time.LocalDate.now().toEpochDay(),"work","预览测试",transactionTime="09:15",transactionZone="Asia/Shanghai"))
        }
        // A repository row ensures the selection page has something to preview.
        runBlocking { model.repository.saveEntry(model.exportPreview.single()) }
        try {
            compose.onNodeWithText("导出账目").performClick()
            compose.onNodeWithTag("export-type-income").performScrollTo().performClick()
            compose.onNodeWithText("预览账目").performClick()
            compose.onNodeWithText("预览测试").assertIsDisplayed()
            compose.onNodeWithText("09:15",substring=true).assertIsDisplayed()
            compose.onNodeWithTag("settings-back").performClick()
            compose.onNodeWithTag("export-type-income").assertIsSelected()
        } finally { runBlocking { model.repository.dao.deleteTransaction("preview") } }
    }

}
