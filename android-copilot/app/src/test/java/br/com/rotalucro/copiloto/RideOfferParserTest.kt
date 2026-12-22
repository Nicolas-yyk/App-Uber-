package br.com.rotalucro.copiloto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class RideOfferParserTest {
    private val defaultPrefs = CopilotPrefs(
        greenMinPerKm = 2.0,
        yellowMinPerKm = 1.5,
        greenMinPerHour = 45.0,
        yellowMinPerHour = 32.0,
        costPerKm = 0.78,
        minRating = 4.65
    )

    @Test
    fun parseInDriveScreenshotFull() {
        val nodes = listOf(
            "Pedido de viagem", "940 m", "2 min", "574 m", "R$ 6,7/km", "~940 m",
            "R$ 10", "Preço justo", "4,34 (414)",
            "Rua Catanduva, 977 (Coronel Antonino, Campo Grande - MS)",
            "Aceitar por R$ 10", "Ofereça sua tarifa", "R$ 11", "R$ 12", "R$ 13"
        )
        val res = RideOfferParser.parse(nodes, "sinet.startup.inDriver", defaultPrefs)
        assertNotNull(res)
        res!!
        assertEquals("inDrive", res.platform)
        assertEquals(10.0, res.fare, 0.01)
        assertEquals(1.514, res.totalKm, 0.02)
        assertEquals(4.34, res.passengerRating, 0.01)
        assertEquals(RatingColor.RED, res.ratingColor)
    }

    @Test
    fun parseInDriveWithoutMapPinUsesRateFallback() {
        val nodes = listOf(
            "Pedido de viagem", "R$ 6,7/km", "~940 m", "R$ 10", "4,34 (414)",
            "Aceitar por R$ 10", "Ofereça sua tarifa", "R$ 11", "R$ 12", "R$ 13"
        )
        val res = RideOfferParser.parse(nodes, "sinet.startup.inDriver", defaultPrefs)
        assertNotNull(res)
        res!!
        assertEquals(10.0, res.fare, 0.01)
        assertEquals(1.49, res.totalKm, 0.05)
        assertEquals(4.34, res.passengerRating, 0.01)
    }

    @Test
    fun parse99VideoOffer1WithMeters() {
        val nodes = listOf(
            "Dinheiro", "3", "R$8,30", "1,2x", "R$4,94/km",
            "R$3,05 por espera longa incl.", "4,92 · 210 corridas",
            "Perfil Premium", "3 min (427 m)", "Supermercados Mister Júnior",
            "3 min (1,2 km)", "Condominio Castelo di borguese"
        )
        val res = RideOfferParser.parse(nodes, "com.app99.driver", defaultPrefs)
        assertNotNull(res)
        res!!
        assertEquals("99", res.platform)
        assertEquals(8.30, res.fare, 0.01)
        assertEquals(1.627, res.totalKm, 0.01)
        assertEquals(6, res.totalMinutes)
        assertEquals(4.92, res.passengerRating, 0.01)
        assertEquals(RatingColor.GREEN, res.overallRating)
    }

    @Test
    fun parse99VideoOffer2WithMeters() {
        val nodes = listOf(
            "Pgto. no app", "R$10,80", "1,1x", "R$2,37/km",
            "R$1,52 Tarifa base dinâmica incl.", "4,83 · +999 corridas",
            "4 min (998 m)", "8 min (3,6 km)"
        )
        val res = RideOfferParser.parse(nodes, "com.app99.driver", defaultPrefs)
        assertNotNull(res)
        res!!
        assertEquals("99", res.platform)
        assertEquals(10.80, res.fare, 0.01)
        assertEquals(4.598, res.totalKm, 0.01)
        assertEquals(12, res.totalMinutes)
        assertEquals(4.83, res.passengerRating, 0.01)
    }

    @Test
    fun parse99PhotoSample() {
        val nodes = listOf(
            "Dinheiro", "R$23,40", "1,1x", "R$1,65/km",
            "R$4,06 por espera longa incl.", "5,00 · 44 corridas",
            "7 min (2,2 km)", "25 min (12 km)"
        )
        val res = RideOfferParser.parse(nodes, "com.app99.driver", defaultPrefs)
        assertNotNull(res)
        res!!
        assertEquals(23.40, res.fare, 0.01)
        assertEquals(14.2, res.totalKm, 0.01)
        assertEquals(32, res.totalMinutes)
        assertEquals(5.00, res.passengerRating, 0.01)
        assertEquals(1.65, res.pricePerKm, 0.02)
        assertEquals(43.88, res.pricePerHour, 0.05)
    }

    @Test
    fun parseUberXRydexSample() {
        val nodes = listOf(
            "UberX", "R$ 18,50", "R$1,36/km aprox.", "4,95 (161)", "Verificado",
            "5 min (2,1 km)", "R. Djalma Vilar", "30 minutos (11,5 km)", "Av. Pres Epitácio Pessoa"
        )
        val res = RideOfferParser.parse(nodes, "com.ubercab.driver", defaultPrefs)
        assertNotNull(res)
        res!!
        assertEquals("Uber", res.platform)
        assertEquals(18.50, res.fare, 0.01)
        assertEquals(13.6, res.totalKm, 0.01)
        assertEquals(35, res.totalMinutes)
        assertEquals(4.95, res.passengerRating, 0.01)
        assertEquals(1.36, res.pricePerKm, 0.02)
        assertEquals(RatingColor.RED, res.kmColor)
    }

    @Test
    fun ignores99HomeScreenAds() {
        val nodes = listOf("Solicitações (3)", "99 Abastece", "Auto Posto Vilaca 2", "R$3,86", "R$4,09", "Buscando")
        assertNull(RideOfferParser.parse(nodes, "com.app99.driver", defaultPrefs))
    }

    @Test
    fun financeCalculatorAutoCostAndSummary() {
        val today = FinanceCalculator.todayIso()
        val rides = listOf(
            RideEntry("r1", today, "Uber", 50.0, 20.0, 60, "completed"),
            RideEntry("r2", today, "99", 10.0, 5.0, 15, "rejected")
        )
        val exps = listOf(ExpenseEntry("e1", today, "Combustível", 20.0, "Gasolina"))
        val shifts = listOf(ShiftEntry("s1", today, "Uber / 99", 25.0, 60))
        val autoPrefs = defaultPrefs.copy(costMode = "auto", dailyGoal = 100.0)

        val summary = FinanceCalculator.summarize(PeriodFilter.TODAY, autoPrefs, rides, exps, shifts)
        assertEquals(50.0, summary.revenue, 0.01)
        assertEquals(20.0, summary.expenses, 0.01)
        assertEquals(30.0, summary.netProfit, 0.01)
        assertEquals(25.0, summary.totalKm, 0.01)
        assertEquals(1, summary.completedRides)
        assertEquals(1, summary.rejectedRides)
        assertEquals(0.80, summary.effectiveCostPerKm, 0.01)
        assertEquals(30, summary.goalProgressPercent)
    }

    @Test
    fun detectAccepted99Offer() {
        val nodes = listOf("Confirmar chegada", "A caminho do passageiro", "R. das Flores, 120")
        val res = RideStateDetector.detect(nodes, hasPendingOffer = true, hasRecentAutoLoggedRide = false, isCurrentScreenAnOffer = false)
        assertEquals(TripTransition.RIDE_ACCEPTED, res)
    }

    @Test
    fun detectExpired99Offer() {
        val nodes = listOf("A solicitação de corrida expirou", "Buscando")
        val res = RideStateDetector.detect(nodes, hasPendingOffer = true, hasRecentAutoLoggedRide = false, isCurrentScreenAnOffer = false)
        assertEquals(TripTransition.OFFER_EXPIRED, res)
    }

    @Test
    fun detectAcceptedUberOffer() {
        val nodes = listOf("Indo buscar", "Iniciar viagem", "3 min")
        val res = RideStateDetector.detect(nodes, hasPendingOffer = true, hasRecentAutoLoggedRide = false, isCurrentScreenAnOffer = false)
        assertEquals(TripTransition.RIDE_ACCEPTED, res)
    }

    @Test
    fun detectAcceptedInDriveOffer() {
        val nodes = listOf("Estou aqui", "Passageiro a bordo", "Rua Catanduva, 977")
        val res = RideStateDetector.detect(nodes, hasPendingOffer = true, hasRecentAutoLoggedRide = false, isCurrentScreenAnOffer = false)
        assertEquals(TripTransition.RIDE_ACCEPTED, res)
    }

    @Test
    fun doesNotAcceptWhileStillShowingInDriveOfferCard() {
        val nodes = listOf("Pedido de viagem", "Aceitar por R$ 10", "Ofereça sua tarifa", "Estou aqui")
        val res = RideStateDetector.detect(nodes, hasPendingOffer = true, hasRecentAutoLoggedRide = false, isCurrentScreenAnOffer = false)
        assertEquals(TripTransition.NONE, res)
    }

    @Test
    fun detectCanceledRecentAutoLoggedRide() {
        val nodes = listOf("O passageiro cancelou", "Buscando")
        val res = RideStateDetector.detect(nodes, hasPendingOffer = false, hasRecentAutoLoggedRide = true, isCurrentScreenAnOffer = false)
        assertEquals(TripTransition.RIDE_CANCELED, res)
    }

    @Test
    fun ignores99IdleHomeScreen() {
        val nodes = listOf("Solicitações (3)", "99 Abastece", "Buscando")
        val res = RideStateDetector.detect(nodes, hasPendingOffer = true, hasRecentAutoLoggedRide = false, isCurrentScreenAnOffer = false)
        assertEquals(TripTransition.NONE, res)
    }

    @Test
    fun parse99ScreenshotPrioritario2420() {
        val nodes = listOf(
            "Não afeta a TA", "Dinheiro", "Prioritário", "R$24,20", "1,9x", "R$3,15/km",
            "Recompensa combinada: R$3,05 na...", "R$4,32 Tarifa base dinâmica incl.",
            "4,63 · 40 corridas", "CPF verif.",
            "10 min (3,4 km)", "Rua Isaque Pereira da Silva, 365, Mata do Segredo",
            "9 min (4,3 km)", "Rua Albertina Pimentel, 1310, Nova Lima"
        )
        val res = RideOfferParser.parse(nodes, "com.app99.driver", defaultPrefs)
        assertNotNull(res)
        res!!
        assertEquals("99", res.platform)
        assertEquals(24.20, res.fare, 0.01)
        assertEquals(7.7, res.totalKm, 0.01)
        assertEquals(19, res.totalMinutes)
        assertEquals(4.63, res.passengerRating, 0.01)
        assertEquals(3.14, res.pricePerKm, 0.02)
    }

    @Test
    fun parse99SplitNodes() {
        val nodes = listOf(
            "Dinheiro", "R$", "24", ",20", "R$3,15/km",
            "Recompensa combinada: R$3,05",
            "4,63 · 40 corridas",
            "10 min", "(3,4 km)",
            "9 min", "(", "4,3 km", ")"
        )
        val res = RideOfferParser.parse(nodes, "com.app99.driver", defaultPrefs)
        assertNotNull(res)
        res!!
        assertEquals("99", res.platform)
        assertEquals(24.20, res.fare, 0.01)
        assertEquals(7.7, res.totalKm, 0.01)
        assertEquals(19, res.totalMinutes)
        assertEquals(4.63, res.passengerRating, 0.01)
    }

    @Test
    fun parseCombinedSingleNodeUberDescription() {
        val nodes = listOf(
            "UberX, R$ 18,50, R$1,36/km aprox., 4,95 (161), 5 min (2,1 km), 30 minutos (11,5 km)"
        )
        val res = RideOfferParser.parse(nodes, "com.ubercab.driver", defaultPrefs)
        assertNotNull(res)
        res!!
        assertEquals("Uber", res.platform)
        assertEquals(18.50, res.fare, 0.01)
        assertEquals(13.6, res.totalKm, 0.01)
        assertEquals(35, res.totalMinutes)
        assertEquals(4.95, res.passengerRating, 0.01)
    }

    @Test
    fun parseCombinedSingleNode99DescriptionWithBonusAndRate() {
        val nodes = listOf(
            "Dinheiro, R$24,20, 1,9x, R$3,15/km, R$4,32 Tarifa base dinâmica incl., 4,63 · 40 corridas, 10 min (3,4 km), 9 min (4,3 km)"
        )
        val res = RideOfferParser.parse(nodes, "com.app99.driver", defaultPrefs)
        assertNotNull(res)
        res!!
        assertEquals("99", res.platform)
        assertEquals(24.20, res.fare, 0.01)
        assertEquals(7.7, res.totalKm, 0.01)
        assertEquals(19, res.totalMinutes)
        assertEquals(4.63, res.passengerRating, 0.01)
    }

    @Test
    fun parseCombinedNodeWithPorKmAndBonusSmallValue() {
        val nodes = listOf("R$ 15,00 · R$ 2,50 por km · R$ 3,05 por espera longa incl. · 5 min (2 km)")
        val res = RideOfferParser.parse(nodes, "com.ubercab.driver", defaultPrefs)
        assertNotNull(res)
        res!!
        assertEquals("Uber", res.platform)
        assertEquals(15.00, res.fare, 0.01)
        assertEquals(2.0, res.totalKm, 0.01)
        assertEquals(5, res.totalMinutes)
    }

    @Test
    fun parseUberLongTripPreservesHours() {
        val nodes = listOf("UberX", "R$ 95,00", "5 min (2,0 km)", "1 h 05 min (38,0 km)", "4,90 (80)")
        val res = RideOfferParser.parse(nodes, "com.ubercab.driver", defaultPrefs)
        assertNotNull(res)
        res!!
        assertEquals(95.00, res.fare, 0.01)
        assertEquals(40.0, res.totalKm, 0.01)
        assertEquals(70, res.totalMinutes)
    }

    @Test
    fun parse99VideoFramePrioritario910() {
        val nodes = listOf(
            "Pgto. no app", "Prioritário", "3", "R$9,10", "R$1,91/km",
            "R$3,70 Tarifa base dinâmica incl.", "4,94 · 519 corridas",
            "Perfil Premium", "5 min (1,4 km)", "Rua Veridiana, 470, Conjunto Res. Estrela do Sul",
            "8 min (3,4 km)", "Havaianas Hiper Center Comper Ypê"
        )
        val res = RideOfferParser.parse(nodes, "com.app99.driver", defaultPrefs)
        assertNotNull(res)
        res!!
        assertEquals("99", res.platform)
        assertEquals(9.10, res.fare, 0.01)
        assertEquals(4.8, res.totalKm, 0.01)
        assertEquals(13, res.totalMinutes)
        assertEquals(4.94, res.passengerRating, 0.01)
    }

    @Test
    fun parseUberVideoFrameComfort1610() {
        val nodes = listOf(
            "Comfort", "R$ 16,10", "Est. de R$1,19/km",
            "21 min • 9.0 km", "Av. Brasil Central, Santo Antônio, Campo Grande",
            "4,96 (320)", "9 minutos • 4.5 km", "Av. Tiradentes, 888", "Tenho interesse"
        )
        val res = RideOfferParser.parse(nodes, "com.ubercab.driver", defaultPrefs)
        assertNotNull(res)
        res!!
        assertEquals("Uber", res.platform)
        assertEquals(16.10, res.fare, 0.01)
        assertEquals(13.5, res.totalKm, 0.01)
        assertEquals(30, res.totalMinutes)
        assertEquals(4.96, res.passengerRating, 0.01)
        assertEquals(1.19, res.pricePerKm, 0.02)
    }

    @Test
    fun parseOcrQuirksRsAndSpaces() {
        val nodes = listOf(
            "Comfort", "RS 16 ,10", "Est. de R$1,19/km",
            "21 min * 9 .0 km", "4,96 (320)", "9 minutos * 4.5 km"
        )
        val res = RideOfferParser.parse(nodes, "com.ubercab.driver", defaultPrefs)
        assertNotNull(res)
        res!!
        assertEquals(16.10, res.fare, 0.01)
        assertEquals(13.5, res.totalKm, 0.01)
        assertEquals(30, res.totalMinutes)
        assertEquals(4.96, res.passengerRating, 0.01)
    }

    @Test
    fun ignores99PayPromoAndUberHeatmapAndMission() {
        val promo99 = listOf(
            "Até R$567 OFF de desconto pra você!",
            "Parcele seu Boleto na 99Pay com qualquer cartão de crédito e ganhe até R$567 OFF",
            "99 Motorista"
        )
        assertNull(RideOfferParser.parse(promo99, "com.app99.driver", defaultPrefs))

        val uberMission = listOf(
            "Página inicial", "0", "6", "Missão",
            "R$ 18 adicionais ao concluir 6 viagens", "1-4 min", "1-2 min", "Você está online"
        )
        assertNull(RideOfferParser.parse(uberMission, "com.ubercab.driver", defaultPrefs))
    }

    @Test
    fun ignoresOwnFloatingOverlayLines() {
        val overlayOnly = listOf(
            "R$/Km", "1,74", "R$/Hora", "41,25", "Nota", "4,88", "R$/Min", "0,69",
            "inDrive", "R$ 16,50 · 9,5km · 24m", "Líq. 9,09"
        )
        assertNull(RideOfferParser.parse(overlayOnly, "com.ubercab.driver", defaultPrefs))
    }

    @Test
    fun parse99VideoFrame1170() {
        val nodes = listOf(
            "Dinheiro", "Prioritário", "R$11,70", "R$1,84/km",
            "R$5,28 por embarque distante incl.",
            "4,91 · +999 corridas", "Perfil Essencial",
            "6 min (1,6 km)", "Rua Patativa, 82, Monte Castelo",
            "10 min (4,8 km)", "Rua Cesário Alvin, 282, Vila Nasser"
        )
        val res = RideOfferParser.parse(nodes, "com.app99.driver", defaultPrefs, isOcr = true)
        assertNotNull(res)
        res!!
        assertEquals("99", res.platform)
        assertEquals(11.70, res.fare, 0.01)
        assertEquals(6.4, res.totalKm, 0.01)
        assertEquals(16, res.totalMinutes)
        assertEquals(4.91, res.passengerRating, 0.01)
        assertEquals(2, res.legsDetected)
        assertEquals(true, res.rateVerified)
    }

    @Test
    fun parseUberComfortDroppedDecimal70Km() {
        // Reproduz o vídeo real onde ML Kit leu "7.0 km" como "70 km" (antes dava 76,0 km!)
        val nodes = listOf(
            "Comfort", "Exclusivo", "R$ 15,45", "Est. de R$1,19/km",
            "14 min • 6.0 km", "Av. Gualter Barbosa, Jardim Campo Belo, Campo Grande",
            "4,94 (179)", "Verificado",
            "12 minutos • 70 km", "Tv. Júlio Dornelles, 9, Jardim Veraneio, Campo Grande",
            "Aceitar"
        )
        val res = RideOfferParser.parse(nodes, "com.ubercab.driver", defaultPrefs, isOcr = true)
        assertNotNull(res)
        res!!
        assertEquals("Uber", res.platform)
        assertEquals(15.45, res.fare, 0.01)
        assertEquals(13.0, res.totalKm, 0.01)
        assertEquals(26, res.totalMinutes)
        assertEquals(4.94, res.passengerRating, 0.01)
        assertEquals(1.19, res.pricePerKm, 0.02)
        assertEquals(true, res.rateVerified)
    }

    @Test
    fun parseUberXDroppedBulletAndOcrTypos() {
        // Reproduz o vídeo real onde ML Kit omitiu ou trocou o ponto '•' em "5 min • 1.2 km" e "16 minutos • 7.2 km"
        val nodes = listOf(
            "UberX", "Exclusivo", "R$ 14,07", "Est. de R$1,68/km",
            "5 min 1.2 km", "Rua São José, Monte Castelo, Campo Grande",
            "4,97 (178)", "Verificado",
            "16 mlnutos . 7.2 km", "Shopping Norte Sul Plaza, Saída C",
            "Aceitar"
        )
        val res = RideOfferParser.parse(nodes, "com.ubercab.driver", defaultPrefs, isOcr = true)
        assertNotNull(res)
        res!!
        assertEquals(14.07, res.fare, 0.01)
        assertEquals(8.4, res.totalKm, 0.01)
        assertEquals(21, res.totalMinutes)
        assertEquals(4.97, res.passengerRating, 0.01)
        assertEquals(2, res.legsDetected)
        assertEquals(true, res.rateVerified)
    }

    @Test
    fun rejectsGarbledFadeOutOcrFrames() {
        // Frame borrado com 2 distâncias (8.4 km) mas apenas 5 min (100.8 km/h -> impossível)
        val missingTripMin = listOf(
            "UberX", "R$ 14,07", "Est. de R$1,68/km",
            "5 min", "1.2 km", "4,97 (178)", "7.2 km"
        )
        assertNull(RideOfferParser.parse(missingTripMin, "com.ubercab.driver", defaultPrefs, isOcr = true))

        // Frame de fade-out que leu R$ 19,00 em vez de R$ 14,07 mas manteve Est. de R$1,68/km e 8.4 km
        val garbledFare = listOf(
            "UberX", "R$ 19,00", "Est. de R$1,68/km",
            "5 min • 1.2 km", "4,97 (178)", "16 minutos • 7.2 km"
        )
        assertNull(RideOfferParser.parse(garbledFare, "com.ubercab.driver", defaultPrefs, isOcr = true))
    }

    @Test
    fun sameRideLockInAllowsUpgradeAndBlocksDowngrade() {
        val partial = RideOfferParser.evaluate(
            platform = "Uber",
            fare = 14.07,
            totalKm = 7.2,
            totalMinutes = 16,
            passengerRating = 4.97,
            prefs = defaultPrefs,
            legsDetected = 1,
            rateVerified = false
        )
        val full = RideOfferParser.evaluate(
            platform = "Uber",
            fare = 14.07,
            totalKm = 8.4,
            totalMinutes = 21,
            passengerRating = 4.97,
            prefs = defaultPrefs,
            legsDetected = 2,
            rateVerified = true
        )
        val noisy = RideOfferParser.evaluate(
            platform = "Uber",
            fare = 14.07,
            totalKm = 8.4,
            totalMinutes = 5,
            passengerRating = 4.97,
            prefs = defaultPrefs,
            legsDetected = 1,
            rateVerified = true
        )

        assertEquals(true, full.isSameRideAs(partial))
        assertEquals(true, full.shouldUpgradeOver(partial))
        assertEquals(false, partial.shouldUpgradeOver(full))
        assertEquals(false, noisy.shouldUpgradeOver(full))
        assertEquals(false, full.shouldUpgradeOver(full))
    }

    @Test
    fun updateCheckerVersionComparison() {
        assertEquals(true, UpdateChecker.isNewerVersion("v2.2.0", "2.1.1"))
        assertEquals(true, UpdateChecker.isNewerVersion("2.10.0", "2.2.0"))
        assertEquals(true, UpdateChecker.isNewerVersion("v2.2.1-beta", "2.2.0"))
        assertEquals(false, UpdateChecker.isNewerVersion("v2.2.0", "2.2.0"))
        assertEquals(false, UpdateChecker.isNewerVersion("v2.1.0", "2.2.0"))
        assertEquals(false, UpdateChecker.isNewerVersion("invalid", "2.2.0"))
    }
}
