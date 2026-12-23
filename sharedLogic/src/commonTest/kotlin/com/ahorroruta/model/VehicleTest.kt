package com.ahorroruta.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Caso de uso: primer arranque. Mientras el vehículo sea el de por defecto, la app avisa de que se configure en Garaje. */
class VehicleTest {

    @Test
    fun testNewVehicleIsTheDefaultOneUntilItGetsItsOwnId() {
        assertTrue(Vehicle().isDefault)
        assertTrue(Vehicle(name = "Mi coche", fuel = FuelType.DIESEL).isDefault) // editar sin cambiar id sigue siendo "por defecto"
        assertFalse(Vehicle().copy(id = "veh_1a2b3c4d").isDefault)
    }

    @Test
    fun testDefaultIdIsKeptForDataAlreadySavedOnDevices() {
        assertEquals("veh_default", DEFAULT_VEHICLE_ID)
        assertEquals(DEFAULT_VEHICLE_ID, Vehicle().id)
    }

    @Test
    fun testOfferBrandSlugsNormalizeFilterByFuelAndLimitToThree() {
        val v = Vehicle(
            fuel = FuelType.GASOLINE_95,
            loyaltyDiscounts = listOf(
                LoyaltyDiscount("Repsol", emptyList(), 0.05),
                LoyaltyDiscount("el corte ingles", emptyList(), 0.03),
                LoyaltyDiscount("shell", listOf(FuelType.DIESEL), 0.04),   // otro combustible: no cuenta
                LoyaltyDiscount("cepsa", listOf(FuelType.GASOLINE_95), 0.02),
                LoyaltyDiscount("bp", emptyList(), 0.01),
                LoyaltyDiscount("repsol", emptyList(), 0.06)                // duplicada
            )
        )
        assertEquals(listOf("repsol", "el-corte-ingles", "cepsa"), v.offerBrandSlugs())
        assertEquals(0.05, v.getApplicableDiscount("REPSOL", FuelType.GASOLINE_95), 1e-9)
        assertEquals(0.03, v.getApplicableDiscount("el_corte_ingles", FuelType.GASOLINE_95), 1e-9)
    }
}
