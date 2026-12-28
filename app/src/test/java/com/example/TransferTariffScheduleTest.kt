package com.example

import com.example.data.local.AccountEntity
import com.example.domain.DefaultTransferTariffs
import com.example.domain.TransferRail
import com.example.domain.TransferTariffMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferTariffScheduleTest {

    private val schedules = DefaultTransferTariffs.allSchedules()

    private fun scheduleFor(rail: TransferRail) =
        schedules.first { it.rail == rail }

    private fun account(
        id: Long,
        name: String,
        group: String,
        type: String
    ) = AccountEntity(
        id = id,
        name = name,
        group = group,
        type = type,
        initialBalance = 0.0,
        currentBalance = 0.0,
        currency = "TZS"
    )

    @Test
    fun vodacomMpesaSameNetworkMatchesOfficialPdfTiers() {
        val sched = scheduleFor(TransferRail.VODACOM_SAME_NETWORK)
        assertEquals(15.0, TransferTariffMatcher.matchSchedule(sched, 300.0)!!.totalFee, 0.01)
        assertEquals(380.0, TransferTariffMatcher.matchSchedule(sched, 25_000.0)!!.totalFee, 0.01)
        assertEquals(3_300.0, TransferTariffMatcher.matchSchedule(sched, 650_000.0)!!.totalFee, 0.01)
        assertEquals(5_000.0, TransferTariffMatcher.matchSchedule(sched, 3_500_000.0)!!.totalFee, 0.01)
    }

    @Test
    fun vodacomMpesaToBankAndCashMatchOfficialPdfTiers() {
        val toBank = scheduleFor(TransferRail.VODACOM_TO_BANK)
        assertEquals(100.0, TransferTariffMatcher.matchSchedule(toBank, 1_500.0)!!.totalFee, 0.01)
        assertEquals(1_800.0, TransferTariffMatcher.matchSchedule(toBank, 25_000.0)!!.totalFee, 0.01)
        assertEquals(11_100.0, TransferTariffMatcher.matchSchedule(toBank, 3_500_000.0)!!.totalFee, 0.01)

        val toCash = scheduleFor(TransferRail.VODACOM_TO_CASH)
        val cash25k = TransferTariffMatcher.matchSchedule(toCash, 25_000.0)
        assertNotNull(cash25k)
        assertEquals(1_850.0, cash25k!!.baseFee, 0.01)
        assertEquals(306.0, cash25k.levy, 0.01)
        assertEquals(2_156.0, cash25k.totalFee, 0.01)

        val cashAbove3M = TransferTariffMatcher.matchSchedule(toCash, 4_000_000.0)
        assertNotNull(cashAbove3M)
        assertEquals(10_000.0, cashAbove3M!!.baseFee, 0.01)
        assertEquals(2_000.0, cashAbove3M.levy, 0.01)
        assertEquals(12_000.0, cashAbove3M.totalFee, 0.01)
    }

    @Test
    fun crdbBankTransfersAndWithdrawalsMatchOfficialPdfTiers() {
        val crdbInternal = scheduleFor(TransferRail.CRDB_TO_CRDB)
        assertEquals(0.0, TransferTariffMatcher.matchSchedule(crdbInternal, 5_000_000.0)!!.totalFee, 0.01)

        val otherBank = scheduleFor(TransferRail.CRDB_TO_OTHER_BANK)
        assertEquals(2_360.0, TransferTariffMatcher.matchSchedule(otherBank, 5_000_000.0)!!.totalFee, 0.01)
        assertEquals(5_900.0, TransferTariffMatcher.matchSchedule(otherBank, 15_000_000.0)!!.totalFee, 0.01)
        assertEquals(11_800.0, TransferTariffMatcher.matchSchedule(otherBank, 60_000_000.0)!!.totalFee, 0.01)

        val toMobile = scheduleFor(TransferRail.CRDB_TO_MOBILE)
        assertEquals(10.0, TransferTariffMatcher.matchSchedule(toMobile, 500.0)!!.totalFee, 0.01)
        assertEquals(2_500.0, TransferTariffMatcher.matchSchedule(toMobile, 50_000.0)!!.totalFee, 0.01)
        assertEquals(5_000.0, TransferTariffMatcher.matchSchedule(toMobile, 750_000.0)!!.totalFee, 0.01)

        val atm = scheduleFor(TransferRail.CRDB_TO_CASH_ATM)
        assertEquals(1_200.0, TransferTariffMatcher.matchSchedule(atm, 10_000.0)!!.totalFee, 0.01)
        assertEquals(1_700.0, TransferTariffMatcher.matchSchedule(atm, 250_000.0)!!.totalFee, 0.01)
        assertEquals(4_000.0, TransferTariffMatcher.matchSchedule(atm, 1_000_000.0)!!.totalFee, 0.01)

        val otcSavings = scheduleFor(TransferRail.CRDB_TO_CASH_OTC_SAVINGS)
        assertEquals(36_000.0, TransferTariffMatcher.matchSchedule(otcSavings, 30_000_000.0)!!.totalFee, 0.01)

        val otcCurrent = scheduleFor(TransferRail.CRDB_TO_CASH_OTC_CURRENT)
        assertEquals(177_000.0, TransferTariffMatcher.matchSchedule(otcCurrent, 200_000_000.0)!!.totalFee, 0.01)
    }

    @Test
    fun routeDetectionPrioritizesMatchingRails() {
        val mpesa = account(1, "Vodacom M-Pesa", "Mobile Networks", "MOBILE")
        val cash = account(2, "Physical Cash", "Cash", "CASH")
        val crdb = account(3, "CRDB Savings", "Banks", "CHECKING")
        val nmb = account(4, "NMB Bank", "Banks", "CHECKING")

        val mpesaToCash = TransferTariffMatcher.suggestForTransfer(schedules, mpesa, cash, 25_000.0)
        assertTrue(mpesaToCash.first().isRecommendedRoute)
        assertEquals(TransferRail.VODACOM_TO_CASH, mpesaToCash.first().schedule.rail)
        assertEquals(2_156.0, mpesaToCash.first().totalFee, 0.01)

        val mpesaToBank = TransferTariffMatcher.suggestForTransfer(schedules, mpesa, crdb, 25_000.0)
        assertEquals(TransferRail.VODACOM_TO_BANK, mpesaToBank.first().schedule.rail)
        assertEquals(1_800.0, mpesaToBank.first().totalFee, 0.01)

        val crdbToNmb = TransferTariffMatcher.suggestForTransfer(schedules, crdb, nmb, 5_000_000.0)
        assertEquals(TransferRail.CRDB_TO_OTHER_BANK, crdbToNmb.first().schedule.rail)
        assertEquals(2_360.0, crdbToNmb.first().totalFee, 0.01)

        val crdbToMpesa = TransferTariffMatcher.suggestForTransfer(schedules, crdb, mpesa, 50_000.0)
        assertEquals(TransferRail.CRDB_TO_MOBILE, crdbToMpesa.first().schedule.rail)
        assertEquals(2_500.0, crdbToMpesa.first().totalFee, 0.01)
    }
}
