package com.jaym.friday.core

enum class FridayState {
    STANDBY,
    LISTENING,
    THINKING,
    SPEAKING
}

enum class FridayVoice(val displayName: String) {
    IRISH_DEFAULT("Irish Default"),
    WARM_BRITISH("Warm British"),
    CRISP_AMERICAN("Crisp American"),
    CALM_ALTO("Calm Alto"),
    ENERGETIC("Energetic")
}

enum class BanterLevel {
    OFF,
    WITTY,
    ROAST
}
