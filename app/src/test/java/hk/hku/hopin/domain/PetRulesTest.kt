package hk.hku.hopin.domain

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class PetRulesTest {
    private val day = LocalDate.of(2026, 11, 1)
    private fun pet() = OwnedPet("pet-1", PetSpecies.CAT, lastDecayDate = day)

    @Test fun allPetsCostFiveCoins() {
        assertEquals(setOf(5), PetSpecies.entries.map { it.price }.toSet())
    }

    @Test fun potionAddsTenXpWithoutRestoringHunger() {
        assertEquals(2, PetFood.FEAST.price)
        assertEquals(1, PetFood.POTION.price)
        val pet = pet().copy(hunger = 40)
        val after = PetRules.feed(pet, PetFood.POTION, day)
        assertEquals(40, after.hunger)
        assertEquals(2, after.level)
        assertEquals(2, after.experience)
    }

    @Test fun hungerFallsOncePerElapsedDayAndDeathIsPermanent() {
        val twoDays = PetRules.age(pet(), day.plusDays(2))
        assertEquals(60, twoDays.hunger)
        assertEquals(twoDays, PetRules.age(twoDays, day.plusDays(2)))
        val dead = PetRules.age(twoDays, day.plusDays(5))
        assertEquals(0, dead.hunger)
        assertFalse(dead.alive)
        try { PetRules.feed(dead, PetFood.FEAST, day.plusDays(5)); fail("Dead pet was fed") }
        catch (_: IllegalArgumentException) { }
    }

    @Test fun foodCapsHungerAndCarriesXpAcrossIncreasingLevels() {
        val hungry = pet().copy(hunger = 80)
        val fed = PetRules.feed(hungry, PetFood.FEAST, day)
        assertEquals(100, fed.hunger)
        assertEquals(2, fed.level)
        assertEquals(2, fed.experience)
        assertEquals(12, fed.xpForNextLevel)
        val next = PetRules.feed(fed, PetFood.FEAST, day)
        assertEquals(3, next.level)
        assertEquals(0, next.experience)
    }

    @Test fun evolutionFollowsLevelThresholds() {
        assertEquals(1, pet().evolution)
        assertEquals(2, pet().copy(level = 5).evolution)
        assertEquals(3, pet().copy(level = 10).evolution)
    }

    @Test fun petNamesAreTrimmedAndLimited() {
        assertEquals("Mochi", PetRules.validName("  Mochi  "))
        assertEquals("小白", pet().copy(name = PetRules.validName("小白")).name)
        try { PetRules.validName(" "); fail("Blank name accepted") }
        catch (_: IllegalArgumentException) { }
        try { PetRules.validName("x".repeat(25)); fail("Long name accepted") }
        catch (_: IllegalArgumentException) { }
        try { PetRules.validName("bad\nname"); fail("Control character accepted") }
        catch (_: IllegalArgumentException) { }
    }
}
