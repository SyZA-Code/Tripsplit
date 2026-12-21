package com.example.tripsplit.data.local

import androidx.room.TypeConverter
import java.math.BigDecimal

/** Room type converters. Enums are handled by Room natively (stored by name). */
class Converters {

    /** Stored as TEXT so rates keep full precision (REAL/double would lose digits). */
    @TypeConverter
    fun bigDecimalToString(value: BigDecimal?): String? = value?.toPlainString()

    @TypeConverter
    fun stringToBigDecimal(value: String?): BigDecimal? = value?.let(::BigDecimal)

    /** Currency-code sets, stored as "EUR,JPY,USD". Codes never contain commas. */
    @TypeConverter
    fun stringSetToString(value: Set<String>?): String? = value?.sorted()?.joinToString(",")

    @TypeConverter
    fun stringToStringSet(value: String?): Set<String>? =
        value?.split(',')?.filter { it.isNotBlank() }?.toSet()
}
