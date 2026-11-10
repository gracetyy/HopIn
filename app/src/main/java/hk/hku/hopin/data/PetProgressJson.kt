package hk.hku.hopin.data

import hk.hku.hopin.domain.PetProgress
import hk.hku.hopin.domain.PetProgression
import org.json.JSONArray
import org.json.JSONObject

object PetProgressJson {
    fun encode(progress: PetProgress): JSONObject = JSONObject()
        .put("version", 1)
        .put("coinExpense", progress.coinExpense)
        .put("normalFeed", progress.normalFeed)
        .put("buffFeed", progress.buffFeed)
        .put("streakWaiver", progress.streakWaiver)
        .put("streak", progress.streak)
        .put("doneToday", progress.doneToday)
        .put("ownedPetIds", JSONArray(progress.ownedPetIds))
        .put("selectedPetIndex", progress.selectedPetIndex)
        .put("pets", JSONArray(progress.pets.map { pet ->
            JSONObject().put("state", pet.state).put("fed", pet.fed).put("exp", pet.exp)
                .put("lvl", pet.lvl).put("obtained", pet.obtained).put("puzzlePiece", pet.puzzlePiece)
                .put("cosUnlocked", pet.cosUnlocked).put("cosEnabled", pet.cosEnabled)
        }))
        .put("shopRemainders", JSONArray(progress.shopRemainders))

    fun decode(json: JSONObject): PetProgress {
        require(json.getInt("version") == 1) { "Unsupported pet data version" }
        val progress = PetProgress(
            coinExpense = json.getInt("coinExpense"),
            normalFeed = json.getInt("normalFeed"),
            buffFeed = json.getInt("buffFeed"),
            streakWaiver = json.getInt("streakWaiver"),
            streak = json.getInt("streak"),
            doneToday = json.getBoolean("doneToday"),
            ownedPetIds = json.getJSONArray("ownedPetIds").intValues(),
            selectedPetIndex = json.getInt("selectedPetIndex"),
            pets = json.getJSONArray("pets").let { values ->
                (0 until values.length()).map { index ->
                    val pet = values.getJSONObject(index)
                    PetProgression(
                        state = pet.getInt("state"),
                        fed = pet.getBoolean("fed"),
                        exp = pet.getInt("exp"),
                        lvl = pet.getInt("lvl"),
                        obtained = pet.getBoolean("obtained"),
                        puzzlePiece = pet.getInt("puzzlePiece"),
                        cosUnlocked = pet.getBoolean("cosUnlocked"),
                        cosEnabled = pet.getBoolean("cosEnabled"),
                    )
                }
            },
            shopRemainders = json.getJSONArray("shopRemainders").intValues(),
        )
        require(
            progress.normalFeed >= 0 && progress.buffFeed >= 0 && progress.streakWaiver >= 0 &&
                progress.streak >= 0 && progress.selectedPetIndex >= 0 &&
                progress.ownedPetIds.all { it in 0..2 } &&
                progress.pets.size == 3 && progress.pets.all {
                    it.state >= 0 && it.exp >= 0 && it.lvl >= 0 && it.puzzlePiece >= 0
                } &&
                progress.shopRemainders.size == 8 && progress.shopRemainders.all { it >= 0 }
        ) { "Invalid pet data" }
        return progress
    }

    private fun JSONArray.intValues(): List<Int> = (0 until length()).map { getInt(it) }
}
