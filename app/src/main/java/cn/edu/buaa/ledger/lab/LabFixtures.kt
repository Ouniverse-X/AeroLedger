package cn.edu.buaa.ledger.lab

import java.time.*

/** Fictional, isolated story data. Never inserted into the user's transactions table. */
object LabFixtures {
    data class Seed(val entries: List<LabDemoEntry>, val scenarios: List<LabScenario>,
        val memories: List<LabMemory>, val echoes: List<LabEcho>, val wishes: List<LabWish>)
    fun extraMemories(): List<LabMemory> {
        val stories = listOf(
            Triple("社团演出", "排练到很晚，谢幕时却舍不得走。", "entertainment"),
            Triple("北航的第一场雪", "从图书馆走到食堂，一路踩着新雪。", "food"),
            Triple("期末复习", "打印完最后一份笔记，终于敢合上电脑。", "study"),
            Triple("夜里的热豆浆", "降温那天，买了杯热豆浆再回宿舍。", "food"),
            Triple("周末去看展", "把一张展览海报夹在了笔记本里。", "transport"),
            Triple("宿舍小聚", "几个人拼了一桌，聊到食堂快关门。", "food"),
            Triple("给自己的一束花", "路过花店，想给普通的一天拍张照。", "shopping"),
            Triple("旧书摊的下午", "翻到一本写过批注的旧书。", "study"),
            Triple("雨天赶课", "还是在上课铃响之前坐到了教室里。", "transport"),
            Triple("电影散场以后", "从电影院出来，又绕着操场走了一圈。", "entertainment"),
            Triple("第一次小组汇报", "最后一张幻灯片放完，大家一起松了口气。", "study"),
            Triple("晚风里的散步", "从地铁站回来时，校园的灯刚亮。", "transport"),
            Triple("和室友分电费", "第一次一起认真算宿舍的开销。", "bills"),
            Triple("开学补给", "把清单上漏掉的小东西一次买齐了。", "shopping"),
            Triple("迎新晚会", "隔着人群给台上的朋友挥了挥手。", "entertainment"),
            Triple("第一份课后笔记", "在纸上写下这学期想学会的事情。", "study")
        )
        return stories.mapIndexed { index, (title, note, category) ->
            val monthOffset = index * 5 / (stories.size - 1)
            val entry = if (category == "food") "food-${index % 6}" else category
            LabMemory("demo-memory-extra-$index", LAB_DEMO, title, note = note, category = category,
                entryIds = "lab-$monthOffset-$entry")
        }
    }

    fun create(today: LocalDate = LocalDate.now(), now: Long = System.currentTimeMillis()): Seed {
        val month = YearMonth.from(today)
        val entries = mutableListOf<LabDemoEntry>()
        val foodNames = listOf("学一食堂 · 下课后的午餐", "合一楼 · 和室友的晚饭", "图书馆门口的热豆浆", "期末复习 · 夜宵搭子", "周末 · 一起吃顿好的", "社团排练后的加餐")
        for (ago in 5 downTo 0) {
            val m = month.minusMonths(ago.toLong())
            fun date(day: Int) = m.atDay(day.coerceAtMost(if (ago == 0) today.dayOfMonth else m.lengthOfMonth())).toString()
            entries += LabDemoEntry("lab-$ago-income", "income", if (ago == 0) 220000 else 180000, date(1), "allowance", "本月生活费", "09:00")
            for (i in foodNames.indices) entries += LabDemoEntry("lab-$ago-food-$i", "expense", listOf(1250L, 1800, 650, 2200, 4600, 1600)[i] + ago * 30,
                date(2 + i * 4), "food", "${foodNames[i]}", listOf("12:15", "18:30", "08:10", "21:20", "12:45", "19:10")[i])
            entries += LabDemoEntry("lab-$ago-study", "expense", 3600, date(12), "study", "资料打印与学习文具", "16:20")
            entries += LabDemoEntry("lab-$ago-shopping", "expense", if (ago == 0) 29800 else 4500, date(5), "shopping", if (ago == 0) "给第一次远足准备一双鞋" else "宿舍日用品", "17:30")
            entries += LabDemoEntry("lab-$ago-transport", "expense", 1200, date(9), "transport", "城市散步 · 地铁往返", "10:20")
            entries += LabDemoEntry("lab-$ago-entertainment", "expense", 3500, date(16), "entertainment", "周末电影 · 散场后聊了很久", "20:10")
            entries += LabDemoEntry("lab-$ago-bills", "expense", 5000, date(3), "bills", "宿舍电费分摊", "")
        }
        entries += LabDemoEntry("lab-current-work", "income", 60000, today.minusDays(2).toString(), "work", "第一次助教兼职", "15:00")
        val duplicateDate = today.minusDays(if (today.dayOfMonth > 1) 1 else 0).toString()
        entries += LabDemoEntry("lab-duplicate-a", "expense", 600, duplicateDate, "transport", "去看展的地铁", "10:05")
        entries += LabDemoEntry("lab-duplicate-b", "expense", 600, duplicateDate, "transport", "返程还是同样的票价", "18:35")
        val scenario = listOf(
            LabScenario("demo-scenario-tea", LAB_DEMO, "两杯奶茶 换一条散步路线", month.toString(), "food", 2, -1200, 0, 0, 8, "每周两次 每次少花 12 元；另一条航线保持原样\n每周少花 24 元，减支金额以当周基准为上限。"),
            LabScenario("demo-scenario-travel", LAB_DEMO, "给周末留一场城市漫游", month.minusMonths(1).toString(), "transport", 1, 1800, 1, 3600, 6, "比较每周一次地铁出行与更远的目的地 探索预算边界"),
            LabScenario("demo-scenario-study", LAB_DEMO, "打印资料 还是借阅一本书", month.toString(), "study", 1, -1500, 2, -600, 8, "保存的是选择假设 不是收入 也不是已经省下的钱")
        )
        val memories = (0..7).map { i ->
            val ago = (i * 5 / 7).coerceIn(0, 5)
            val ids = when (i) {
                0 -> "lab-current-work|lab-0-food-4"
                1 -> "lab-duplicate-a|lab-duplicate-b|lab-0-entertainment"
                else -> "lab-$ago-food-${i % 6}|lab-$ago-study|lab-$ago-transport"
            }
            LabMemory("demo-memory-$i", LAB_DEMO,
                listOf("第一次兼职 第一次请客", "周末逛北京", "和室友走过的夏天", "图书馆的长长一周", "社团排练的夜晚", "慢慢熟悉这座城", "开学季的小小补给", "写给校园的第一颗星")[i],
                entries.first { it.id == LabRules.ids(ids).first() }.date,
                listOf("原来独立生活 也会有这样明亮的一刻", "在地铁和街角之间 收集一个不赶时间的周末", "数字会忘记 和谁一起吃饭却会记很久", "一页页资料 一点点靠近自己的目标", "把紧张留在排练室 把快乐带回宿舍", "这座城市 正在变成我的生活半径", "把生活的小事安排妥当", "大学生活 从留下第一笔记录开始")[i],
                if (i == 0) "work" else listOf("transport", "food", "study", "entertainment")[i % 4], ids)
        }
        val echoEntries = listOf("lab-0-entertainment", "lab-0-shopping", "lab-0-study", "lab-0-food-4", "lab-1-entertainment", "lab-1-study", "lab-0-food-0", "lab-duplicate-a").map { id -> entries.first { it.id == id } }
        val echoes = echoEntries.mapIndexed { i, e ->
            val rating = when (i) { 0 -> "willing"; 1 -> "unwilling"; 2 -> "neutral"; 4 -> "willing"; else -> "" }
            LabEcho("demo-echo-$i", LAB_DEMO, e.id, e.note, e.amountCents, e.date,
                now - (if (i < 6) 5 else 1) * 86400000L, now + (if (i < 6) -2 else 2) * 86400000L,
                rating, when (i) { 0 -> "和朋友一起的体验 三天后依然想再来"; 1 -> "买的时候很期待 后来发现已有类似物品"; 2 -> "有用 但下次可以先借阅"; 4 -> "一次值得留下的共同回忆"; else -> "" },
                if (rating.isNotEmpty()) now - 86400000L * (if (i == 4) 8 else 1) else 0)
        }
        val wishes = listOf(
            LabWish("demo-wish-book", LAB_DEMO, "想读很久的那本书", 6800, "把手机放下一小时 给自己一段安静的阅读时间", now - 72 * 3600000L, now - 24 * 3600000L),
            LabWish("demo-wish-headphones", LAB_DEMO, "图书馆用的降噪耳机", 24900, "想在自习时专心一点\n两天后再看看是否真的需要", now - 12 * 3600000L, now + 36 * 3600000L),
            LabWish("demo-wish-coffee", LAB_DEMO, "一套手冲咖啡器具", 12900, "愿望改变了：现阶段更喜欢和朋友去咖啡馆聊天", now - 120 * 3600000L, now - 72 * 3600000L, "changed"),
            LabWish("demo-wish-hike", LAB_DEMO, "周末去山里走走", 18000, "看过日历 也和朋友约好了 依然很期待", now - 96 * 3600000L, now - 48 * 3600000L, "kept"),
            LabWish("demo-wish-notebook", LAB_DEMO, "一本新的读书笔记", 3600, "经过等待 还是决定认真写下想法", now - 144 * 3600000L, now - 96 * 3600000L, "purchased", "lab-0-study")
        )
        return Seed(entries, scenario, memories, echoes, wishes)
    }
}
