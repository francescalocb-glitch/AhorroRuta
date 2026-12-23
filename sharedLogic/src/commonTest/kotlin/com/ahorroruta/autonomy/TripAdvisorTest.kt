package com.ahorroruta.autonomy

import com.ahorroruta.model.*
import kotlin.test.*

class TripAdvisorTest {
    private fun score(id: String, along: Double, price: Double, discount: Double = 0.0, total: Double = 0.5, detour: Double = 0.5) =
        StationScore(
            station = GasStation(id, id, id, id, "a", 0.0, 0.0, mapOf(FuelType.GASOLINE_95 to price)),
            pumpPrice = price, applicableDiscount = discount, effectivePrice = price - discount,
            leg = StationLeg.EN_ROUTE, detourKm = detour, priceScore = 0.5, brandScore = 0.5, detourScore = 0.5,
            totalScore = total, autonomyStatus = AutonomyStatus.REACHABLE, distanceAlongRouteKm = along
        )

    @Test fun suficienteNoProponeNada() {
        val a = TripAdvisor.assess(200.0, 500.0, 600.0, 50.0, listOf(score("a", 50.0, 1.5)))
        assertEquals(ArrivalOutlook.ENOUGH, a.outlook)
        assertNull(a.suggestedStop)
        assertEquals(300.0, a.arrivalRangeKm)
    }

    @Test fun llegaConUnCuartoOMenosProponeRepostar() {
        // 600 km de depósito: un cuarto son 150 km. Se llega con 100.
        val a = TripAdvisor.assess(400.0, 500.0, 600.0, 50.0, listOf(score("a", 100.0, 1.5)))
        assertEquals(ArrivalOutlook.LOW_ON_ARRIVAL, a.outlook)
        assertEquals("a", a.suggestedStop?.station?.id)
    }

    @Test fun justoEnElUmbralCuentaComoJusto() {
        assertEquals(ArrivalOutlook.LOW_ON_ARRIVAL, TripAdvisor.assess(350.0, 500.0, 600.0, 50.0, emptyList()).outlook)
        assertEquals(ArrivalOutlook.ENOUGH, TripAdvisor.assess(349.0, 500.0, 600.0, 50.0, emptyList()).outlook)
    }

    @Test fun noLlegaYPrefiereLaOfertaAunqueSeaMasCara() {
        val barata = score("barata", 200.0, 1.40, total = 0.9)
        val oferta = score("oferta", 250.0, 1.55, discount = 0.05, total = 0.4)
        val a = TripAdvisor.assess(700.0, 400.0, 600.0, 50.0, listOf(barata, oferta))
        assertEquals(ArrivalOutlook.CANNOT_REACH, a.outlook)
        assertEquals("oferta", a.suggestedStop?.station?.id)
        assertTrue(a.stopHasOffer)
    }

    @Test fun noProponeGasolinerasInalcanzables() {
        val lejos = score("lejos", 380.0, 1.4)       // 380+0.5 > 400-50
        val cerca = score("cerca", 300.0, 1.6)
        val a = TripAdvisor.assess(700.0, 400.0, 600.0, 50.0, listOf(lejos, cerca))
        assertEquals("cerca", a.suggestedStop?.station?.id)
    }

    @Test fun prefiereUnaGasolineraQueDejeLlegarConMargenDespuesDeRepostar() {
        // Ruta 700, depósito 600: repostar antes del km 250 deja menos de 1/4 al llegar (600-(700-d) <= 150 si d<=250).
        val temprana = score("temprana", 100.0, 1.4, total = 0.9)
        val util = score("util", 300.0, 1.5, total = 0.3)
        val a = TripAdvisor.assess(700.0, 450.0, 600.0, 50.0, listOf(temprana, util))
        assertEquals("util", a.suggestedStop?.station?.id)
    }

    @Test fun sinGasolinerasAlcanzablesLoDice() {
        val a = TripAdvisor.assess(700.0, 400.0, 600.0, 50.0, emptyList())
        assertNull(a.suggestedStop)
        assertTrue(TripAdvisor.message(a).contains("No hay ninguna gasolinera alcanzable"))
    }

    @Test fun mensajeHabladoSinEmojis() {
        val a = TripAdvisor.assess(400.0, 500.0, 600.0, 50.0, listOf(score("Repsol Centro", 100.0, 1.5, discount = 0.03)))
        val voz = TripAdvisor.message(a, spoken = true)
        assertFalse(voz.contains("⚠") || voz.contains("€"))
        assertTrue(voz.contains("Repsol Centro"))
        assertTrue(TripAdvisor.message(a).startsWith("⚠️"))
    }

    @Test fun elNombreConCarreteraSeLeeCorrectamenteYElPrecioConDecimales() {
        val a = TripAdvisor.assess(400.0, 500.0, 600.0, 50.0, listOf(score("Repsol A-1 km. 187", 100.0, 1.459, discount = 0.05)))
        val voz = TripAdvisor.message(a, spoken = true)
        assertTrue(voz.contains("A-1, kilómetro 187"), voz)
        assertTrue(voz.contains("1,41 euros por litro") || voz.contains("1,40 euros por litro"), voz)
        assertTrue(voz.contains("5 céntimos por litro"), voz)
        assertFalse(voz.contains("1.4"), voz)
    }
}
