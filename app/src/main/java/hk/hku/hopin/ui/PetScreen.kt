package hk.hku.hopin.ui

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import hk.hku.hopin.R
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape

import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid



import androidx.compose.runtime.remember
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.launch

@Composable
fun PetShopFlowContainer(state: MainState, onSavePetProgress: () -> Unit) {
    val flowNavController = rememberNavController()
    val sharedMainState = state
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { onSavePetProgress() }

    NavHost(
        navController = flowNavController,
        startDestination = "pet_screen" // PetScreen is summoned first
    ) {

        // Pet Screen Destination
        composable("pet_screen") {
            PetScreen(
                state = sharedMainState,
                onNavigateToShop = { flowNavController.navigate("shop_screen") },
                onSavePetProgress = onSavePetProgress,
            )
        }

        // Shop Screen Destination
        composable("shop_screen") {
            ShopScreen(
                state = sharedMainState,
                onNavigateBackToPet = { flowNavController.popBackStack() },
                onSavePetProgress = onSavePetProgress,
                // 💡 popBackStack() destroys the shop screen and safely returns to the existing pet screen
            )
        }
    }
}


@Composable
fun PetScreen(state: MainState, onNavigateToShop: () -> Unit, onSavePetProgress: () -> Unit){
    val balance: Int = state.petData.c.balance
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var currentViewingPetID by remember(state.petData) {
        mutableIntStateOf(state.petData.selectedPetIndex)
    }
    var fedText = remember(state.petData, currentViewingPetID) {
        mutableStateOf(state.petData.currentlyOwnedPets[currentViewingPetID].fed)
    }
    var xp = remember(state.petData, currentViewingPetID) {
        mutableIntStateOf(state.petData.currentlyOwnedPets[currentViewingPetID].exp)
    }
    var level = remember(state.petData, currentViewingPetID) {
        mutableIntStateOf(state.petData.currentlyOwnedPets[currentViewingPetID].lvl)
    }
    var hp = remember(state.petData, currentViewingPetID) {
        mutableIntStateOf(4 - state.petData.currentlyOwnedPets[currentViewingPetID].state)
    }
    var feed = remember{mutableIntStateOf(state.petData.c.normalFeed)}
    var buffedFeed = remember{mutableIntStateOf(state.petData.c.buffFeed)}
    val cosmeticsNotBought: String = stringResource(R.string.cosmeticsNotBought)
    val notEnoughFeed: String = stringResource(R.string.notEnoughFeed)
    val petAlreadyFed: String = stringResource(R.string.petAlreadyFed)



    val totalPets = state.petData.currentlyOwnedPets.size

    DisposableEffect(state.petData) {
        onDispose {
            state.petData.selectedPetIndex = currentViewingPetID
            onSavePetProgress()
        }
    }


    fun petFeed(feedType: Boolean){
        if (!feedType) { //normal
            state.petData.currentlyOwnedPets[currentViewingPetID].feed(true)
            feed.value = state.petData.c.normalFeed

        }
        else {
            state.petData.currentlyOwnedPets[currentViewingPetID].feed(false)
            buffedFeed.value = state.petData.c.buffFeed

        }

        fedText.value = state.petData.currentlyOwnedPets[currentViewingPetID].fed

        xp.value = state.petData.currentlyOwnedPets[currentViewingPetID].exp
        level.value = state.petData.currentlyOwnedPets[currentViewingPetID].lvl
        hp.value = 4 - state.petData.currentlyOwnedPets[currentViewingPetID].state


    }

    fun updatePet(id: Int) {
        state.petData.selectedPetIndex = id
        fedText.value = state.petData.currentlyOwnedPets[currentViewingPetID].fed

        xp.value = state.petData.currentlyOwnedPets[currentViewingPetID].exp
        hp.value = 4 - state.petData.currentlyOwnedPets[currentViewingPetID].state
    }



    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {

            // Top image area with left/right buttons and a small display chip
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {
                    currentViewingPetID--
                    if (currentViewingPetID<0) currentViewingPetID = totalPets-1
                    updatePet(currentViewingPetID)
                    //show pet
                    //update all pet status
                }) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Previous")
                }

                // Middle area: pill above the image
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp)
                ) {
                    // Pill on the top-right OUTSIDE the image
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Color.White,
                            shadowElevation = 2.dp
                        ) {
                            Text(

                                text = stringResource(R.string.Coins) + balance.toString(),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Image box below the pill
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(4f / 3f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFFE0E0E0))
                    )
                }

                IconButton(onClick = {
                    currentViewingPetID++
                    if (currentViewingPetID== totalPets) currentViewingPetID = 0
                    updatePet(currentViewingPetID)

                    //update all pet status
                    //show pet
                }) {
                    Icon(Icons.Default.ArrowForward, contentDescription = "Next")
                }
            }

            // Middle wide text display
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                tonalElevation = 2.dp
            ) {
                Text(

                    text = stringResource(R.string.exp) + xp.value.toString() + stringResource(R.string.level) + level.value.toString()
                )
            }

            // Two smaller text displays side by side
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {

                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(80.dp),
                    shape = RoundedCornerShape(8.dp),
                    tonalElevation = 2.dp
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = when {
                                fedText.value -> stringResource(R.string.fedToday)
                                else -> stringResource(R.string.notFedToday)
                            }
                        )
                    }
                }

                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(80.dp),
                    shape = RoundedCornerShape(8.dp),
                    tonalElevation = 2.dp
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(text = stringResource(R.string.HP) + hp.value.toString())
                    }
                }
            }

            Scaffold(
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
            ) { paddingValues ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(paddingValues)   // <-- apply here
                ) {
                    Row() {
                        Column() {
                            Button(
                                onClick = {
                                    //feed the pet
                                    val checkFeed: Int =
                                        (state.petData.currentlyOwnedPets[currentViewingPetID].feed(
                                            false
                                        ))
                                    if (checkFeed == 0) {
                                        scope.launch {
                                            snackbarHostState.showSnackbar(
                                                message = notEnoughFeed
                                            )
                                        }
                                    } else if (checkFeed == 1) {
                                        scope.launch {
                                            snackbarHostState.showSnackbar(
                                                message = petAlreadyFed
                                            )
                                        }
                                    }
                                    petFeed(false)
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFFFDCA40),      // Active background color
                                    contentColor = Color.Black,              // Active text/icon color
                                    disabledContainerColor = Color.Gray,     // Disabled background color
                                    disabledContentColor = Color.DarkGray    // Disabled text/icon color
                                ),
                                modifier = Modifier
                                    .height(56.dp),
                                shape = RectangleShape,
                            ) {
                                Text(stringResource(R.string.pet_feed))

                            }
                            Text(
                                text = stringResource(R.string.remainTimes) + feed.value.toString()
                            )
                        }


                        Spacer(modifier = Modifier.weight(1f))

                        Column(){
                            Button(
                                onClick = {
                                    //feed the pet
                                    val checkFeed: Int =
                                        (state.petData.currentlyOwnedPets[currentViewingPetID].feed(true))
                                    if (checkFeed == 0) {
                                        scope.launch {
                                            snackbarHostState.showSnackbar(
                                                message = notEnoughFeed
                                            )
                                        }
                                    } else if (checkFeed == 1) {
                                        scope.launch {
                                            snackbarHostState.showSnackbar(
                                                message = petAlreadyFed
                                            )
                                        }

                                    }
                                    petFeed(true)
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFFFDCA40),      // Active background color
                                    contentColor = Color.Black,              // Active text/icon color
                                    disabledContainerColor = Color.Gray,     // Disabled background color
                                    disabledContentColor = Color.DarkGray    // Disabled text/icon color
                                ),
                                modifier = Modifier
                                    .height(56.dp),
                                shape = RectangleShape,
                            ) {
                                Text(stringResource(R.string.pet_feed_super))
                            }
                            Text(
                                text = stringResource(R.string.remainTimes)  + buffedFeed.value.toString()
                            )
                        }


                    }

                    Spacer(modifier = Modifier.weight(1f))

                    Row() {
                        Button(
                            onClick = {
                                if (state.petData.currentlyOwnedPets[currentViewingPetID].cosUnlocked) {
                                    state.petData.currentlyOwnedPets[currentViewingPetID].cosEnabled =
                                        !state.petData.currentlyOwnedPets[currentViewingPetID].cosEnabled
                                    //show or not show
                                } else {
                                    scope.launch {
                                        snackbarHostState.showSnackbar(
                                            message = cosmeticsNotBought
                                        )
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFFFDCA40),      // Active background color
                                contentColor = Color.Black,              // Active text/icon color
                                disabledContainerColor = Color.Gray,     // Disabled background color
                                disabledContentColor = Color.DarkGray    // Disabled text/icon color
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .width(80.dp)
                                .height(36.dp)
                        ) {
                            Text(stringResource(R.string.customize))
                        }

                    }


                    Spacer(modifier = Modifier.weight(1f))

                    Button(
                        onClick = onNavigateToShop,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFFDCA40),      // Active background color
                            contentColor = Color.Black,              // Active text/icon color
                            disabledContainerColor = Color.Gray,     // Disabled background color
                            disabledContentColor = Color.DarkGray    // Disabled text/icon color
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp),
                    ) {
                        Text(stringResource(R.string.goto_shop))
                    }
                }




            }
        }
    }
}


@Composable
fun ShopScreen(state: MainState, onNavigateBackToPet: () -> Unit, onSavePetProgress: () -> Unit) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    DisposableEffect(state.petData) {
        onDispose { onSavePetProgress() }
    }

    val shopItems = intArrayOf(
        R.string.normalFeed,
        R.string.buffedFeed,
        R.string.streakWaiver,
        R.string.catOutfit,
        R.string.dogOutfit,
        R.string.rabbitOutfit,
        R.string.doggo,
        R.string.rabbit
    )

    val remaining = remember{mutableStateListOf(
        state.petData.sh.getRemainder(0),
        state.petData.sh.getRemainder(1),
        state.petData.sh.getRemainder(2),
        state.petData.sh.getRemainder(3),
        state.petData.sh.getRemainder(4),
        state.petData.sh.getRemainder(5),
        state.petData.sh.getRemainder(6),
        state.petData.sh.getRemainder(7),

        )
    }
    var balance by remember { mutableIntStateOf(state.petData.c.balance) }
    val notEnoughMoney: String = stringResource(R.string.notEnoughMoney)
    val overBought: String = stringResource(R.string.overbought)
    val buySuccess: String = stringResource(R.string.buySuccess)

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .padding(paddingValues)
        ) {
            Column(
                modifier = Modifier

                    .padding(horizontal = 8.dp)
            ) {
                // Pill on the top-right OUTSIDE the image
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color.White,
                        shadowElevation = 2.dp
                    ) {
                        Text(

                            text = stringResource(R.string.Coins) + balance.toString(),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Image box below the pill

            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {

                LazyVerticalGrid(

                    columns = GridCells.Fixed(3),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(8) { index ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(80.dp)
                                    .background(
                                        MaterialTheme.colorScheme.primaryContainer,
                                        RoundedCornerShape(8.dp)
                                    )
                            ) {

                                Text(stringResource(shopItems[index]), modifier = Modifier.align(Alignment.TopCenter))

                                Text(stringResource(R.string.remainTimes) + remaining[index], modifier = Modifier.align(Alignment.BottomCenter))

                            }
                            Button(
                                onClick = {
                                    val currentState = state.petData.sh.buy(index)
                                    when (currentState){
                                        0-> {
                                            scope.launch {
                                                snackbarHostState.showSnackbar(
                                                    message = overBought
                                                )
                                            }
                                        }
                                        1-> {
                                            scope.launch {
                                                snackbarHostState.showSnackbar(
                                                    message = notEnoughMoney
                                                )
                                            }
                                        }
                                        2-> {
                                            scope.launch {
                                                snackbarHostState.showSnackbar(
                                                    message = buySuccess
                                                )
                                            }
                                            balance = state.petData.c.balance
                                            remaining[index] = state.petData.sh.getRemainder(index)

                                        }

                                    }

                                },
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .width(80.dp)
                                    .height(36.dp)
                            ) {
                                Text(stringResource(R.string.buy))
                                //Text(index.toString())
                            }
                        }
                    }
                }

                Row() {

                }

                Spacer(modifier = Modifier.height(16.dp))

                // Big bottom button
                Button(
                    onClick = onNavigateBackToPet,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(stringResource(R.string.backPet))
                }
            }
        }

    }
}