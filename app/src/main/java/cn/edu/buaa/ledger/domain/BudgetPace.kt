package cn.edu.buaa.ledger.domain

import java.time.LocalDate
import java.time.YearMonth

data class BudgetPace(val remainingCents:Long,val remainingDays:Int,val horizonDays:Int,val horizonCents:Long)

/** Calendar allocation, not a prediction. Includes today, floors fractional cents. */
fun budgetPace(month:YearMonth,budget:Long,expense:Long,today:LocalDate=LocalDate.now()):BudgetPace? {
    if(month!=YearMonth.from(today) || budget<=0) return null
    val remaining=(budget-expense).coerceAtLeast(0)
    val days=month.lengthOfMonth()-today.dayOfMonth+1
    val horizon=minOf(7,days)
    // Split quotient/remainder so multiplying by seven never overflows.
    val allowance=(remaining/days)*horizon+(remaining%days)*horizon/days
    return BudgetPace(remaining,days,horizon,allowance)
}

object QuickEntry {
    const val EXTRA="quick_entry"
    val categories=setOf("new","food","transport","study")
    fun normalize(value:String?):String?=value?.takeIf{it in categories}
}
