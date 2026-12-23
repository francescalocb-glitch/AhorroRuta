package com.ahorroruta.autonomy

import kotlin.math.abs
import kotlin.test.*

class RouteProgressTest {
    // Ruta recta hacia el este a lat 40: ~0.0131° de longitud = 1 km
    private val route = listOf(40.0 to -3.0, 40.0 to -2.9, 40.0 to -2.8)
    private val total = com.ahorroruta.scoring.RoutePolylineEvaluator.routeLengthKm(route)

    @Test fun alInicioFaltaTodaLaRuta() {
        val f = RouteProgress.locate(route, 40.0, -3.0)!!
        assertTrue(abs(f.remainingKm - total) < 0.01)
        assertTrue(f.offRouteKm < 0.01)
    }

    @Test fun amedidaQueAvanzaDisminuyeLaDistanciaAlDestino() {
        val a = RouteProgress.locate(route, 40.0, -2.95)!!
        val b = RouteProgress.locate(route, 40.0, -2.85)!!
        assertTrue(b.remainingKm < a.remainingKm)
        assertTrue(abs(a.alongKm + a.remainingKm - total) < 0.01)
        assertEquals(1, b.segmentIndex)
    }

    @Test fun fueraDeRutaMideLaDistanciaLateral() {
        val f = RouteProgress.locate(route, 40.01, -2.95)!!   // ~1.1 km al norte
        assertTrue(f.offRouteKm in 1.0..1.2)
    }

    @Test fun rutaRestanteEmpiezaEnLaPosicionProyectada() {
        val f = RouteProgress.locate(route, 40.0, -2.85)!!
        val rest = RouteProgress.remainingRoute(route, f)
        assertEquals(2, rest.size)
        assertTrue(abs(com.ahorroruta.scoring.RoutePolylineEvaluator.routeLengthKm(rest) - f.remainingKm) < 0.01)
    }

    @Test fun rutaVaciaNoSePuedeLocalizar() = assertNull(RouteProgress.locate(listOf(40.0 to -3.0), 40.0, -3.0))

    @Test fun odometroIgnoraElRuidoYSumaElMovimiento() {
        val o = DriveOdometer()
        assertEquals(0.0, o.add(40.0, -3.0))
        assertEquals(0.0, o.add(40.00005, -3.0))         // ~5 m: ruido
        assertTrue(o.add(40.0, -2.99) in 0.8..0.9)        // ~0.85 km
    }

    @Test fun recalculaTrasTresPosicionesSeguidasFueraDeRuta() {
        val d = OffRouteDetector()
        assertFalse(d.update(0.5)); assertFalse(d.update(0.5))
        assertTrue(d.update(0.5))
        assertFalse(d.update(0.5))
        assertFalse(d.update(0.01)); assertFalse(d.update(0.5)); assertFalse(d.update(0.5))   // se reinicia al volver a la ruta
    }
}
