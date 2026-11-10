package hk.hku.hopin.domain

import java.time.LocalDate

enum class PetSpecies(val title: String, val price: Int) {
    CAT("Cat", 5), DOG("Dog", 5), RABBIT("Rabbit", 5)
}

enum class PetFood(val title: String, val price: Int, val hunger: Int, val xp: Int) {
    MEAL("Meal", 1, 25, 4), FEAST("Feast", 2, 50, 10),
    POTION("XP potion", 1, 0, 10)
}

data class OwnedPet(
    val id: String,
    val species: PetSpecies,
    val hunger: Int = 100,
    val experience: Int = 0,
    val level: Int = 1,
    val lastDecayDate: LocalDate,
    val alive: Boolean = true,
    val name: String = species.title,
) {
    val evolution: Int get() = when {
        level >= 10 -> 3
        level >= 5 -> 2
        else -> 1
    }
    val xpForNextLevel: Int get() = 8 + 4 * (level - 1)
}

data class PetState(
    val pets: List<OwnedPet> = emptyList(),
    val meals: Int = 0,
    val feasts: Int = 0,
    val spentCoins: Int = 0,
    val starterClaimed: Boolean = false,
    /** False only when the cloud pet RPC could not provide a current account view. */
    val serviceReady: Boolean = true,
    val potions: Int = 0,
)

/** The backend applies these same rules inside a locked, authenticated transaction. */
object PetRules {
    const val DAILY_HUNGER_LOSS = 20
    const val MAX_NAME_LENGTH = 24

    fun validName(value: String): String {
        val name = value.trim()
        require(name.isNotEmpty() && name.codePointCount(0, name.length) <= MAX_NAME_LENGTH && name.none(Character::isISOControl)) {
            "Pet name must be 1–24 characters without line breaks"
        }
        return name
    }

    fun age(pet: OwnedPet, today: LocalDate): OwnedPet {
        val days = maxOf(0L, java.time.temporal.ChronoUnit.DAYS.between(pet.lastDecayDate, today)).coerceAtMost(36500L).toInt()
        if (days == 0 || !pet.alive) return pet
        val hunger = (pet.hunger - days * DAILY_HUNGER_LOSS).coerceAtLeast(0)
        return pet.copy(hunger = hunger, alive = hunger > 0, lastDecayDate = today)
    }

    fun feed(pet: OwnedPet, food: PetFood, today: LocalDate): OwnedPet {
        val current = age(pet, today)
        require(current.alive) { "This pet has died" }
        var level = current.level
        var xp = current.experience + food.xp
        while (xp >= 8 + 4 * (level - 1)) {
            xp -= 8 + 4 * (level - 1)
            level++
        }
        return current.copy(hunger = (current.hunger + food.hunger).coerceAtMost(100), experience = xp, level = level)
    }
}
