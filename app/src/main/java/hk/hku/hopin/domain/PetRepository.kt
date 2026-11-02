package hk.hku.hopin.domain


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
        c.changeCoinSum(3)
        //subject to change
    }

    public fun getStreak(): Int{
        return num;
    }
}

open class Cosmetics(){
    var hat = 0
    var shirt = 0
    var shoes = 0
}

open class Coins(){
    var balance = 0
    var normalFeed = 0
    var buffFeed = 0

    public fun getCoinSum(): Int {
        return balance
    }

    public fun changeCoinSum(add: Int) {
        balance += add
    }

    public fun changeFeed(amount: Int){
        normalFeed += amount
    }

    public fun changeBuffedFeed(amount: Int){
        buffFeed += amount
    }

}


open class Pet(val s: Streak, val c: Coins, val cos: Cosmetics, var name: String, var id: Int) {


    val xplist = arrayOf<Int>(1,2,4,6,8 ,11,14,17,20,23 ,28,33,38,43,48 ,55,62,69,76,83 ,93,103,113,123,133 ,148,163,178,193,208, 223,238,253,268,283 ,298,313,328,343,358)
    var state: Int = 0  //how many days hasn't it been fed
    var fed: Boolean = false
    var exp: Int = 0
    var lvl: Int = 0
    var obtained: Boolean = false
    var puzzlePiece: Int = 0
    var hatOn: Boolean = false
    var shirtOn: Boolean = false
    var shoesOn: Boolean = false



    public fun getPuzzle(){
        puzzlePiece += 1
        if (puzzlePiece >= 9) obtained = true
    }


    public fun feed(type: Boolean) {
        state = 0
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

open class Shop(val c: Coins, val s: Streak, val petSum: Array<Pet>, val cos: Cosmetics){

    private val itemList = mutableListOf<item>()
    inner class item(val itemID: Int, val price: Int, var limit: Int) {
        var petID: Int = 0

        fun checkPurchase(): Boolean{
            if (limit <= 0) return false
            if (c.getCoinSum() < price) return false
            return true
        }
        fun purchase(id: Int){
            limit -= 1
            c.changeCoinSum(-price)
            if (id == 0) c.changeFeed(1) //feed
            else if (id == 1) c.changeBuffedFeed(1) //buffed feed
            else if (id == 2) s.streakWaiver++ //streak waiver
            else if (id >= 3 && id < 6) {   //cosmetics
                when (itemID-3) {
                    0 -> cos.hat++
                    1 -> cos.shirt++
                    2 -> cos.shoes++
                }
            }
            else {
                petSum[itemID-6].getPuzzle()
            }
        }
    }

    fun buy(id: Int){
        if (itemList[id].checkPurchase()) itemList[id]?.purchase(id)
    }

    fun addItem(itemID: Int, price: Int, limit: Int){
        itemList.add(item(itemID, price, limit))
    }

    fun shopInit(){
        addItem(0, 1, 999)
        addItem(1,3,999)
        addItem(2,5,1)
        addItem(3, 10, 9)
        addItem(4,10,9)
        addItem(5,10,9)
        addItem(6, 10, 9)
        addItem(7, 10, 9)
    }

}