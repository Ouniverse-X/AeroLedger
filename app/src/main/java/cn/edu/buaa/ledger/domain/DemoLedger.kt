package cn.edu.buaa.ledger.domain

import cn.edu.buaa.ledger.data.*
import java.time.LocalDate
import java.time.YearMonth

/** Fictional, in-memory only. Never passed to Room or the alarm scheduler. */
object DemoLedger {
    fun create(today: LocalDate = LocalDate.now()): LedgerData {
        val month=YearMonth.from(today)
        val samples=listOf(
            Triple("allowance",200000L,"家人转入生活费"), Triple("food",1250L,"学一食堂午餐"),
            Triple("food",1800L,"合一楼晚餐"), Triple("study",3600L,"课程资料打印"),
            Triple("transport",600L,"地铁出行"), Triple("shopping",5990L,"宿舍日用品"),
            Triple("bills",5000L,"宿舍电费分摊"), Triple("work",50000L,"助教劳务"),
            Triple("food",1500L,"沙河校区午餐"), Triple("other",800L,"校园明信片"))
        val entries=samples.mapIndexed { i,(code,cents,note) ->
            TransactionEntity("sample-$i",campusCategories.first{it.code==code}.type,cents,
                month.atDay(minOf(today.dayOfMonth,i+1)).toEpochDay(),code,"$note（示例）","demo",createdAt=i.toLong(),updatedAt=0)
        }.toMutableList()
        listOf(3200L,18600L,24500L,12800L,32800L).forEachIndexed { i,expense ->
            val m=month.minusMonths(i+1L)
            entries+=TransactionEntity("sample-expense-$i","expense",expense,m.atDay(15).toEpochDay(),"food","历史食堂消费（示例）","demo",createdAt=0,updatedAt=0)
            entries+=TransactionEntity("sample-income-$i","income",180000,m.atDay(1).toEpochDay(),"allowance","历史生活费（示例）","demo",createdAt=0,updatedAt=0)
        }
        return LedgerData(entries.sortedWith(compareByDescending<TransactionEntity>{it.dateEpochDay}.thenByDescending{it.createdAt}),
            budgets=listOf(BudgetEntity(month.toString(),150000)),ready=true)
    }
}
