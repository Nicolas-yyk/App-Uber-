package br.com.rotalucro.copiloto

import java.util.Locale

enum class TripTransition {
    NONE,
    OFFER_EXPIRED,
    RIDE_ACCEPTED,
    RIDE_CANCELED
}

object RideStateDetector {
    private val PT_BR = Locale("pt", "BR")

    private val OFFER_MARKERS = listOf(
        "aceitar por r$",
        "ofereça sua tarifa",
        "ofereca sua tarifa",
        "não afeta a ta",
        "nao afeta a ta",
        "por espera longa incl",
        "tarifa base dinâmica incl",
        "tarifa base dinamica incl"
    )

    private val EXPIRED_MARKERS = listOf(
        "a solicitação de corrida expirou",
        "a solicitacao de corrida expirou",
        "solicitação expirou",
        "solicitacao expirou",
        "oferta expirou",
        "pedido expirou"
    )

    private val CANCELED_MARKERS = listOf(
        "passageiro cancelou",
        "o passageiro cancelou",
        "corrida cancelada",
        "viagem cancelada",
        "pedido cancelado",
        "solicitação cancelada",
        "solicitacao cancelada"
    )

    // Frases fortes que só aparecem após aceitar a corrida (Uber, 99 e inDrive)
    private val ACCEPTED_MARKERS = listOf(
        // 99 Motorista
        "confirmar chegada",
        "cheguei ao local",
        "iniciar corrida",
        "finalizar corrida",
        "aguardando o passageiro",
        "aguardando passageiro",
        "a caminho do passageiro",
        "a caminho do embarque",
        "ir para o embarque",
        "em viagem",
        // Uber Driver
        "indo buscar",
        "dirija-se até",
        "dirija-se ate",
        "buscar passageiro",
        "iniciar viagem",
        "finalizar viagem",
        "concluir viagem",
        "deslize para iniciar",
        "deslize para finalizar",
        "embarque de ",
        // inDrive
        "estou aqui",
        "passageiro a bordo",
        "concluir corrida",
        "cheguei ao embarque"
    )

    fun detect(
        nodeTexts: List<String>,
        hasPendingOffer: Boolean,
        hasRecentAutoLoggedRide: Boolean,
        isCurrentScreenAnOffer: Boolean
    ): TripTransition {
        if (nodeTexts.isEmpty()) return TripTransition.NONE
        val joined = nodeTexts.joinToString(" | ").lowercase(PT_BR)

        // 1. Se a tela atual ainda é um card de oferta, nunca dispara aceite
        if (isCurrentScreenAnOffer || OFFER_MARKERS.any { joined.contains(it) }) {
            return TripTransition.NONE
        }

        // 2. Oferta expirou sem aceitar (ex: "A solicitação de corrida expirou" na 99)
        if (hasPendingOffer && EXPIRED_MARKERS.any { joined.contains(it) }) {
            return TripTransition.OFFER_EXPIRED
        }

        // 3. Passageiro cancelou corrida recém-aceita (remove do Financeiro)
        if (hasRecentAutoLoggedRide && CANCELED_MARKERS.any { joined.contains(it) }) {
            return TripTransition.RIDE_CANCELED
        }

        // 4. Tela de viagem em andamento detectada logo após uma oferta vista
        if (hasPendingOffer && ACCEPTED_MARKERS.any { joined.contains(it) }) {
            return TripTransition.RIDE_ACCEPTED
        }

        return TripTransition.NONE
    }
}
