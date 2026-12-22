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
}
