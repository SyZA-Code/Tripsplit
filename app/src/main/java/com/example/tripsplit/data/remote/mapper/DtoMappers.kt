package com.example.tripsplit.data.remote.mapper

import com.example.tripsplit.data.local.entity.ExpenseEntity
import com.example.tripsplit.data.local.entity.ExpenseShareEntity
import com.example.tripsplit.data.local.entity.ExpenseWithShares
import com.example.tripsplit.data.local.entity.MemberEntity
import com.example.tripsplit.data.local.entity.SettlementEntity
import com.example.tripsplit.data.local.entity.SplitType
import com.example.tripsplit.data.local.entity.SyncStatus
import com.example.tripsplit.data.local.entity.TripEntity
import com.example.tripsplit.data.local.mapper.toDomain
import com.example.tripsplit.domain.model.Expense
import com.example.tripsplit.domain.model.Member
import com.example.tripsplit.domain.model.Settlement
import com.example.tripsplit.domain.model.Trip
import com.example.tripsplit.sync.ExpenseDto
import com.example.tripsplit.sync.MemberDto
import com.example.tripsplit.sync.SettlementDto
import com.example.tripsplit.sync.ShareDto
import com.example.tripsplit.sync.TripDto
import java.math.BigDecimal

/*
 * Wire format <-> Room rows.
 *
 * Sync goes entity <-> DTO (not through the domain model) because the domain model has no
 * sync metadata (updatedAt, tombstones, createdAt) and those fields are exactly what the
 * protocol is about. Rows coming *from* the server are marked SYNCED: they already match it.
 * DTO -> domain is provided for convenience and simply goes through the entity mappers, so
 * there is one source of truth for how a row becomes a domain object.
 */

// ---- Entity -> DTO (push) ----

fun TripEntity.toDto() = TripDto(
    id = id,
    name = name,
    baseCurrency = baseCurrency,
    plannedCurrencies = plannedCurrencies.sorted(),
    createdAt = createdAt,
    updatedAt = updatedAt,
    isDeleted = isDeleted,
)

fun MemberEntity.toDto() = MemberDto(
    id = id,
    tripId = tripId,
    name = name,
    homeCurrency = homeCurrency,
    updatedAt = updatedAt,
    isDeleted = isDeleted,
)

fun ExpenseWithShares.toDto() = ExpenseDto(
    id = expense.id,
    tripId = expense.tripId,
    description = expense.description,
    amountMinor = expense.amountMinor,
    currency = expense.currency,
    paidByMemberId = expense.paidByMemberId,
    splitType = expense.splitType.name,
    shares = shares.sortedBy { it.memberId }.map { ShareDto(it.memberId, it.value) },
    lockedRate = expense.lockedRate.toPlainString(),
    lockedRateTo = expense.lockedRateTo,
    lockedRateAsOf = expense.lockedRateAsOf,
    occurredAt = expense.occurredAt,
    createdAt = expense.createdAt,
    updatedAt = expense.updatedAt,
    isDeleted = expense.isDeleted,
)

fun SettlementEntity.toDto() = SettlementDto(
    id = id,
    tripId = tripId,
    fromMemberId = fromMemberId,
    toMemberId = toMemberId,
    amountMinor = amountMinor,
    currency = currency,
    settledAt = settledAt,
    updatedAt = updatedAt,
    isDeleted = isDeleted,
)

// ---- DTO -> Entity (pull) ----

fun TripDto.toEntity() = TripEntity(
    id = id,
    name = name,
    baseCurrency = baseCurrency,
    plannedCurrencies = plannedCurrencies.toSet(),
    createdAt = createdAt,
    updatedAt = updatedAt,
    isDeleted = isDeleted,
    syncStatus = SyncStatus.SYNCED,
)

fun MemberDto.toEntity() = MemberEntity(
    id = id,
    tripId = tripId,
    name = name,
    homeCurrency = homeCurrency,
    updatedAt = updatedAt,
    isDeleted = isDeleted,
    syncStatus = SyncStatus.SYNCED,
)

/** @throws IllegalArgumentException for an unknown split type or malformed rate. */
fun ExpenseDto.toEntities(): ExpenseWithShares = ExpenseWithShares(
    expense = ExpenseEntity(
        id = id,
        tripId = tripId,
        description = description,
        amountMinor = amountMinor,
        currency = currency,
        paidByMemberId = paidByMemberId,
        splitType = SplitType.valueOf(splitType),
        lockedRate = BigDecimal(lockedRate),
        lockedRateTo = lockedRateTo,
        lockedRateAsOf = lockedRateAsOf,
        occurredAt = occurredAt,
        createdAt = createdAt,
        updatedAt = updatedAt,
        isDeleted = isDeleted,
        syncStatus = SyncStatus.SYNCED,
    ),
    shares = shares.map { ExpenseShareEntity(expenseId = id, memberId = it.memberId, value = it.value) },
)

fun SettlementDto.toEntity() = SettlementEntity(
    id = id,
    tripId = tripId,
    fromMemberId = fromMemberId,
    toMemberId = toMemberId,
    amountMinor = amountMinor,
    currency = currency,
    settledAt = settledAt,
    updatedAt = updatedAt,
    isDeleted = isDeleted,
    syncStatus = SyncStatus.SYNCED,
)

// ---- DTO -> Domain ----

fun TripDto.toDomain(): Trip = toEntity().toDomain()
fun MemberDto.toDomain(): Member = toEntity().toDomain()
fun ExpenseDto.toDomain(): Expense = toEntities().toDomain()
fun SettlementDto.toDomain(): Settlement = toEntity().toDomain()
