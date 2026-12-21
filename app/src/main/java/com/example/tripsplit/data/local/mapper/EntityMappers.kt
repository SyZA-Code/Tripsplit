package com.example.tripsplit.data.local.mapper

import com.example.tripsplit.data.local.entity.ExchangeRateEntity
import com.example.tripsplit.data.local.entity.ExpenseEntity
import com.example.tripsplit.data.local.entity.ExpenseShareEntity
import com.example.tripsplit.data.local.entity.ExpenseWithShares
import com.example.tripsplit.data.local.entity.MemberEntity
import com.example.tripsplit.data.local.entity.SettlementEntity
import com.example.tripsplit.data.local.entity.SplitType
import com.example.tripsplit.data.local.entity.SyncStatus
import com.example.tripsplit.data.local.entity.TripEntity
import com.example.tripsplit.domain.currency.RateTable
import com.example.tripsplit.domain.model.CurrencyCode
import com.example.tripsplit.domain.model.ExchangeRate
import com.example.tripsplit.domain.model.Expense
import com.example.tripsplit.domain.model.Member
import com.example.tripsplit.domain.model.Money
import com.example.tripsplit.domain.model.Settlement
import com.example.tripsplit.domain.model.SplitMethod
import com.example.tripsplit.domain.model.Trip

// Conversions between Room rows and pure domain models. Entities -> domain is used when
// reading; domain -> entity marks the row PENDING so the sync layer will push it.

fun TripEntity.toDomain() = Trip(
    id = id,
    name = name,
    baseCurrency = CurrencyCode(baseCurrency),
    plannedCurrencies = plannedCurrencies.map(::CurrencyCode).toSet(),
    createdAtEpochMillis = createdAt,
)

fun Trip.toEntity(now: Long) = TripEntity(
    id = id,
    name = name,
    baseCurrency = baseCurrency.value,
    plannedCurrencies = plannedCurrencies.map { it.value }.toSet(),
    createdAt = createdAtEpochMillis,
    updatedAt = now,
    syncStatus = SyncStatus.PENDING,
)

fun MemberEntity.toDomain() = Member(
    id = id,
    tripId = tripId,
    name = name,
    homeCurrency = CurrencyCode(homeCurrency),
)

fun Member.toEntity(now: Long) = MemberEntity(
    id = id,
    tripId = tripId,
    name = name,
    homeCurrency = homeCurrency.value,
    updatedAt = now,
    syncStatus = SyncStatus.PENDING,
)

fun ExpenseWithShares.toDomain(): Expense {
    val currency = CurrencyCode(expense.currency)
    val split = when (expense.splitType) {
        SplitType.EQUAL -> SplitMethod.Equal(shares.map { it.memberId }.toSet())
        SplitType.EXACT -> SplitMethod.Exact(shares.associate { it.memberId to it.value })
        SplitType.PERCENTAGE -> SplitMethod.Percentage(shares.associate { it.memberId to it.value.toInt() })
        SplitType.SHARES -> SplitMethod.Shares(shares.associate { it.memberId to it.value.toInt() })
    }
    return Expense(
        id = expense.id,
        tripId = expense.tripId,
        description = expense.description,
        amount = Money(expense.amountMinor, currency),
        paidByMemberId = expense.paidByMemberId,
        split = split,
        lockedRate = ExchangeRate(
            from = currency,
            to = CurrencyCode(expense.lockedRateTo),
            rate = expense.lockedRate,
            asOfEpochMillis = expense.lockedRateAsOf,
        ),
        occurredAtEpochMillis = expense.occurredAt,
    )
}

/** Returns the expense row plus its split rows, ready for [com.example.tripsplit.data.local.dao.ExpenseDao.saveExpense]. */
fun Expense.toEntities(createdAt: Long, now: Long): Pair<ExpenseEntity, List<ExpenseShareEntity>> {
    val (type, values) = when (val s = split) {
        is SplitMethod.Equal -> SplitType.EQUAL to s.participantIds.associateWith { 1L }
        is SplitMethod.Exact -> SplitType.EXACT to s.amounts
        is SplitMethod.Percentage -> SplitType.PERCENTAGE to s.basisPoints.mapValues { it.value.toLong() }
        is SplitMethod.Shares -> SplitType.SHARES to s.shares.mapValues { it.value.toLong() }
    }
    val entity = ExpenseEntity(
        id = id,
        tripId = tripId,
        description = description,
        amountMinor = amount.minorUnits,
        currency = amount.currency.value,
        paidByMemberId = paidByMemberId,
        splitType = type,
        lockedRate = lockedRate.rate,
        lockedRateTo = lockedRate.to.value,
        lockedRateAsOf = lockedRate.asOfEpochMillis,
        occurredAt = occurredAtEpochMillis,
        createdAt = createdAt,
        updatedAt = now,
        syncStatus = SyncStatus.PENDING,
    )
    val shares = values.map { (memberId, value) -> ExpenseShareEntity(id, memberId, value) }
    return entity to shares
}

fun SettlementEntity.toDomain() = Settlement(
    id = id,
    tripId = tripId,
    fromMemberId = fromMemberId,
    toMemberId = toMemberId,
    amount = Money(amountMinor, CurrencyCode(currency)),
    settledAtEpochMillis = settledAt,
)

fun Settlement.toEntity(now: Long) = SettlementEntity(
    id = id,
    tripId = tripId,
    fromMemberId = fromMemberId,
    toMemberId = toMemberId,
    amountMinor = amount.minorUnits,
    currency = amount.currency.value,
    settledAt = settledAtEpochMillis,
    updatedAt = now,
    syncStatus = SyncStatus.PENDING,
)

/** Builds a [RateTable] from cached rows, or null if nothing has been downloaded yet. */
fun List<ExchangeRateEntity>.toRateTable(): RateTable? {
    if (isEmpty()) return null
    return RateTable(
        quoteBase = CurrencyCode(first().quoteBase),
        rates = associate { CurrencyCode(it.currency) to it.rate },
        fetchedAtEpochMillis = maxOf { it.fetchedAt },
    )
}

fun RateTable.toEntities(): List<ExchangeRateEntity> = rates.map { (currency, rate) ->
    ExchangeRateEntity(
        quoteBase = quoteBase.value,
        currency = currency.value,
        rate = rate,
        fetchedAt = fetchedAtEpochMillis,
    )
}
