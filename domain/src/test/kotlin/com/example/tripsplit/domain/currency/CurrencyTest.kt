package com.example.tripsplit.domain.currency

import com.example.tripsplit.domain.model.CurrencyCode
import com.example.tripsplit.domain.model.ExchangeRate
import com.example.tripsplit.domain.model.Money
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test
import java.math.BigDecimal

class CurrencyTest {

    private val usd = CurrencyCode("USD")
    private val eur = CurrencyCode("EUR")
    private val jpy = CurrencyCode("JPY")
    private val mxn = CurrencyCode("MXN")
    private val bhd = CurrencyCode("BHD")

    @Test
    fun `fraction digits follow ISO 4217`() {
        assertThat(eur.fractionDigits).isEqualTo(2)
        assertThat(jpy.fractionDigits).isEqualTo(0)
        assertThat(bhd.fractionDigits).isEqualTo(3)
    }

    @Test
    fun `invalid currency codes are rejected`() {
        assertThrows(IllegalArgumentException::class.java) { CurrencyCode("eur") }
        assertThrows(IllegalArgumentException::class.java) { CurrencyCode("EURO") }
    }

    @Test
    fun `money from major units rounds half even`() {
        assertThat(Money.ofMajor("12.345", eur).minorUnits).isEqualTo(1234)
        assertThat(Money.ofMajor("12.355", eur).minorUnits).isEqualTo(1236)
        assertThat(Money.ofMajor("1500", jpy).minorUnits).isEqualTo(1500)
        assertThat(Money(1234, eur).toString()).isEqualTo("12.34 EUR")
    }

    @Test
    fun `adding different currencies is an error`() {
        assertThrows(IllegalArgumentException::class.java) { Money(1, eur) + Money(1, usd) }
    }

    @Test
    fun `exchange rate converts between precisions`() {
        val eurToUsd = ExchangeRate(eur, usd, BigDecimal("1.0832"), 0)
        assertThat(eurToUsd.convert(Money(1234, eur))).isEqualTo(Money(1337, usd)) // 13.366688

        val jpyToUsd = ExchangeRate(jpy, usd, BigDecimal("0.0067"), 0)
        assertThat(jpyToUsd.convert(Money(1500, jpy))).isEqualTo(Money(1005, usd)) // 10.05

        val usdToJpy = ExchangeRate(usd, jpy, BigDecimal("149.37"), 0)
        assertThat(usdToJpy.convert(Money(1000, usd))).isEqualTo(Money(1494, jpy)) // 1493.7
    }

    @Test
    fun `rate table computes cross rates through its quote base`() {
        val table = RateTable(
            quoteBase = usd,
            rates = mapOf(eur to BigDecimal("0.92"), jpy to BigDecimal("150"), mxn to BigDecimal("17.25")),
            fetchedAtEpochMillis = 1_000,
        )
        val eurToJpy = table.rate(eur, jpy)!!
        assertThat(eurToJpy.rate.toDouble()).isWithin(1e-9).of(150 / 0.92)
        assertThat(eurToJpy.asOfEpochMillis).isEqualTo(1_000)

        assertThat(table.convert(Money(10_000, usd), mxn)).isEqualTo(Money(172_500, mxn))
        assertThat(table.rate(usd, usd)!!.rate).isEqualTo(BigDecimal.ONE)
        assertThat(table.rate(eur, CurrencyCode("THB"))).isNull()
    }
}
