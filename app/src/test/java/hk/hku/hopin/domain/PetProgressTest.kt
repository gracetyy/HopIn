package hk.hku.hopin.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class PetProgressTest {
    @Test
    fun petDataRestoresAllPersistedProgress() {
        val saved = PetProgress(
            coinExpense = 17,
            normalFeed = 3,
            buffFeed = 2,
            streakWaiver = 1,
            streak = 12,
            doneToday = true,
            ownedPetIds = listOf(0, 2),
            selectedPetIndex = 1,
            pets = listOf(
                PetProgression(state = 1, fed = true, exp = 8, lvl = 3, obtained = true),
                PetProgression(puzzlePiece = 4),
                PetProgression(state = 2, exp = 23, lvl = 10, obtained = true, cosUnlocked = true, cosEnabled = true),
            ),
            shopRemainders = listOf(997, 998, 0, 8, 9, 7, 5, 6),
        )

        val pets = petData(42)
        pets.restore(saved)

        assertEquals(saved, pets.progress())
        assertEquals(42 - saved.coinExpense, pets.c.balance)
    }
}
