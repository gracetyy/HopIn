package hk.hku.hopin.domain

import hk.hku.hopin.R

data class PetProgression(
    val state: Int = 0,
    val fed: Boolean = false,
    val exp: Int = 0,
    val lvl: Int = 0,
    val obtained: Boolean = false,
    val puzzlePiece: Int = 0,
    val cosUnlocked: Boolean = false,
    val cosEnabled: Boolean = false,
)

data class PetProgress(
    val coinExpense: Int = -100,
    val normalFeed: Int = 0,
    val buffFeed: Int = 0,
    val streakWaiver: Int = 0,
    val streak: Int = 0,
    val doneToday: Boolean = false,
    val ownedPetIds: List<Int> = listOf(0),
    val selectedPetIndex: Int = 0,
    val pets: List<PetProgression> = List(3) { PetProgression(obtained = it == 0) },
    val shopRemainders: List<Int> = listOf(999, 999, 1, 9, 9, 9, 9, 9),
)

open class petData(val coinGain: Int){

    val c = Coins(coinGain)

    val s = Streak(c)
    val cat: Pet = Pet(s,c, "Cat", 0)
    val dog: Pet = Pet(s,c, "Dog", 1)
    val rabbit: Pet = Pet(s,c, "Rabbit", 2)
    val petSum = arrayOf<Pet>(cat, dog, rabbit)
    val currentlyOwnedPets = mutableListOf<Pet>(cat)
    val sh = Shop(c, s, petSum)
    var selectedPetIndex: Int = 0

    fun progress(): PetProgress = PetProgress(
        coinExpense = c.expense,
        normalFeed = c.normalFeed,
        buffFeed = c.buffFeed,
        streakWaiver = s.streakWaiver,
        streak = s.num,
        doneToday = s.doneToday,
        ownedPetIds = currentlyOwnedPets.map { it.id },
        selectedPetIndex = selectedPetIndex,
        pets = petSum.map { pet ->
            PetProgression(pet.state, pet.fed, pet.exp, pet.lvl, pet.obtained, pet.puzzlePiece,
                pet.cosUnlocked, pet.cosEnabled)
        },
        shopRemainders = sh.getRemainders(),
    )

    fun restore(progress: PetProgress) {
        c.expense = progress.coinExpense
        c.normalFeed = progress.normalFeed
        c.buffFeed = progress.buffFeed
        s.streakWaiver = progress.streakWaiver
        s.num = progress.streak
        s.doneToday = progress.doneToday
        petSum.forEachIndexed { index, pet ->
            val saved = progress.pets.getOrNull(index) ?: return@forEachIndexed
            pet.state = saved.state
            pet.fed = saved.fed
            pet.exp = saved.exp
            pet.lvl = saved.lvl
            pet.obtained = saved.obtained
            pet.puzzlePiece = saved.puzzlePiece
            pet.cosUnlocked = saved.cosUnlocked
            pet.cosEnabled = saved.cosEnabled
        }
        val ownedIds = progress.ownedPetIds.filter { it in petSum.indices }.distinct().ifEmpty { listOf(0) }
        currentlyOwnedPets.clear()
        currentlyOwnedPets.addAll(ownedIds.map { petSum[it] })
        selectedPetIndex = progress.selectedPetIndex.coerceIn(0, currentlyOwnedPets.lastIndex)
        sh.restoreRemainders(progress.shopRemainders)
    }

    fun addPet(id: Int) {
        if (id == 1) currentlyOwnedPets.add(dog)
        else currentlyOwnedPets.add(rabbit)
    }


}

open class Streak(val c: Coins){
    var doneToday: Boolean = false
    var streakWaiver: Int = 0

    var num: Int = 0
    public fun streakCheck(){
        if (!doneToday && streakWaiver == 0) {
            num = 0
        }
        doneToday = false

    }

    public fun allDone(){
        num++
        doneToday = true
        //c.changeCoinSum(3)
        //subject to change
    }

    public fun getStreak(): Int{
        return num;
    }
}

open class Coins(var coinGain: Int){
    var expense: Int = -100
    val balance: Int get() {
        return coinGain - expense
    }
    var normalFeed = 0
    var buffFeed = 0

    public fun getCoinSum(): Int {
        return balance
    }

    public fun deductCoinSum(add: Int) {
        expense += add
    }

    public fun changeFeed(amount: Int){
        normalFeed += amount
    }

    public fun changeBuffedFeed(amount: Int){
        buffFeed += amount
    }

}


open class Pet(val s: Streak, val c: Coins, var name: String, var id: Int) {


    val xplist = arrayOf<Int>(1,2,4,6,8 ,11,14,17,20,23 ,28,33,38,43,48 ,55,62,69,76,83 ,93,103,113,123,133 ,148,163,178,193,208, 223,238,253,268,283 ,298,313,328,343,358)
    var state: Int = 0  //how many days hasn't it been fed
    var fed: Boolean = false
    var exp: Int = 0
    var lvl: Int = 0
    var obtained: Boolean = (id == 0)
    var puzzlePiece: Int = 0
    var cosUnlocked: Boolean = false
    var cosEnabled: Boolean = false




    public fun getPuzzle(){
        puzzlePiece += 1
        if (puzzlePiece >= 9) obtained = true
    }


    public fun feed(type: Boolean): Int {
        state = 0
        if (!type) if (c.normalFeed == 0) return 0;
        if (type) if (c.buffFeed == 0) return 0;
        if (this.fed) return 1;

        fed = true
        if (!type) {    //normal
            c.changeFeed(-1)
            expIncrease(2)
        } else {        //buffed feed
            c.changeBuffedFeed(-1)
            val streakCheck: Int = s.getStreak()
            if (streakCheck in 1..7) expIncrease(2)
            else if (streakCheck in 8..14) expIncrease(6)
            else if (streakCheck in 15..21) expIncrease(10)
            else if (streakCheck > 21) expIncrease(15)
            //No streak no xp increase
        }
        return 2;       //dummy

    }

    public fun hungerCheck(){
        if (obtained) {
            if (!fed) state++
            if (state == 3) {
                state = 0
                exp = 0
                lvl = 0
                //sendMessage()
            }
            fed = false
        }
    }


    public fun expIncrease(xp: Int) {
        exp += xp
        levelCheck()
    }
    public fun levelCheck(){
        val dummy: Int = 0;
        //array not large enough for binary search
        for (dummy in 0..xplist.size) {
            if (xplist[dummy] > exp) {
                break
            }
        }
        if (lvl != dummy) {
            //displayMessage()
            lvl = dummy
        }
    }
}

open class Shop(val c: Coins, val s: Streak, val petSum: Array<Pet>){

    private val itemList = mutableListOf<item>()
    inner class item(val itemID: Int, val price: Int, var limit: Int) {
        //var petID: Int = 0
        var curLimit: Int = limit

        fun checkPurchase(): Int{
            if (curLimit <= 0) return 0
            if (c.getCoinSum() < price) return 1
            return 2
        }
        fun purchase(id: Int){
            curLimit -= 1
            c.deductCoinSum(price)
            if (id == 0) c.changeFeed(1) //feed
            else if (id == 1) c.changeBuffedFeed(1) //buffed feed
            else if (id == 2) s.streakWaiver++ //streak waiver
            else if (id in 3..<6) {   //cosmetics
                when (itemID-3) {
                    0 -> petSum[0].cosUnlocked = true
                    1 -> petSum[1].cosUnlocked = true
                    2 -> petSum[2].cosUnlocked = true
                }
            }
            else {
                petSum[itemID-6].getPuzzle()
            }
        }


    }

    fun getRemainder(id: Int): Int{

        return itemList[id].curLimit
    }

    fun getRemainders(): List<Int> = itemList.map { it.curLimit }

    fun restoreRemainders(remainders: List<Int>) {
        require(remainders.size == itemList.size && remainders.all { it >= 0 }) {
            "Invalid shop inventory"
        }
        itemList.forEachIndexed { index, item -> item.curLimit = remainders[index] }
    }

    fun buy(id: Int): Int{
        val currentState = itemList[id].checkPurchase()
        when (currentState){
            2-> {
                itemList[id]?.purchase(id)
                return 2
            }
            1-> return 1
            0-> return 0
            else -> return -1
        }


    }

    fun addItem(itemID: Int, price: Int, limit: Int){
        itemList.add(item(itemID, price, limit))
    }

    init{
        this.addItem(0, 1, 999)
        this.addItem(1,3,999)
        this.addItem(2,5,1)
        this.addItem(3, 10, 9)
        this.addItem(4,10,9)
        this.addItem(5,10,9)
        this.addItem(6, 10, 9)
        this.addItem(7, 10, 9)
    }

}